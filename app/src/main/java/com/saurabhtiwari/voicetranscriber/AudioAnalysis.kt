package com.saurabhtiwari.voicetranscriber

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A half-open time range in milliseconds: [startMs, endMs). */
data class TimeRangeMs(val startMs: Int, val endMs: Int) {
    init {
        require(startMs >= 0 && endMs >= startMs) { "Invalid time range." }
    }

    val durationMs: Int get() = endMs - startMs
    operator fun contains(positionMs: Int): Boolean = positionMs >= startMs && positionMs < endMs
}

/** Result of analysing a recording once: waveform peaks (0..1) and true silences (P2-04, P2-05). */
data class AudioAnalysis(
    val peaks: List<Float>,
    val silences: List<TimeRangeMs>,
    val durationMs: Int,
    val quality: AudioQualityReport = AudioQualityReport.EMPTY
) {
    companion object {
        val EMPTY = AudioAnalysis(emptyList(), emptyList(), 0)
    }
}

/**
 * Streaming analyser for mono float PCM. Feed samples in any chunking; [finish] returns the
 * analysis. Silence is detected from frame RMS (not from transcript gaps), so it works for
 * recordings without a transcript. Memory use is O(frames), never O(samples).
 */
internal class AudioAnalysisAccumulator(
    private val sampleRate: Int = WHISPER_SAMPLE_RATE,
    private val frameMs: Int = FRAME_MS,
    private val silenceRms: Float = SILENCE_FRAME_RMS,
    private val minSilenceMs: Int = MIN_SILENCE_MS
) {
    init {
        require(sampleRate > 0 && frameMs > 0 && minSilenceMs >= frameMs) { "Invalid analyser configuration." }
    }

    private val frameSamples = max(1, sampleRate * frameMs / 1000)
    private val quality = AudioQualityAccumulator(sampleRate)
    private val frameRms = ArrayList<Float>()
    private val framePeak = ArrayList<Float>()
    private var sumSquares = 0.0
    private var peak = 0f
    private var inFrame = 0
    private var totalSamples = 0L

    fun append(samples: FloatArray) {
        quality.append(samples)
        for (s in samples) {
            sumSquares += s.toDouble() * s
            val a = abs(s)
            if (a > peak) peak = a
            if (++inFrame == frameSamples) closeFrame()
        }
        totalSamples += samples.size
    }

    private fun closeFrame() {
        frameRms.add(sqrt(sumSquares / inFrame).toFloat())
        framePeak.add(min(1f, peak))
        sumSquares = 0.0
        peak = 0f
        inFrame = 0
    }

    fun finish(buckets: Int = DEFAULT_BUCKETS): AudioAnalysis {
        if (inFrame > 0) closeFrame()
        val durationMs = (totalSamples * 1000L / sampleRate).toInt()
        return AudioAnalysis(
            peaks = Waveform.downsample(framePeak, buckets),
            silences = SilenceMap.fromFrameRms(frameRms, frameMs, silenceRms, minSilenceMs, durationMs),
            durationMs = durationMs,
            quality = quality.finish()
        )
    }

    companion object {
        const val FRAME_MS = 50
        const val SILENCE_FRAME_RMS = 0.01f
        const val MIN_SILENCE_MS = 700
        const val DEFAULT_BUCKETS = 120
    }
}

object Waveform {
    /** Reduces [framePeaks] to at most [buckets] bars (max of each group), normalised so the loudest is 1. */
    fun downsample(framePeaks: List<Float>, buckets: Int): List<Float> {
        require(buckets > 0) { "Bucket count must be positive." }
        if (framePeaks.isEmpty()) return emptyList()
        val count = min(buckets, framePeaks.size)
        val out = FloatArray(count)
        for (i in 0 until count) {
            val from = (i.toLong() * framePeaks.size / count).toInt()
            val to = max(from + 1, ((i + 1).toLong() * framePeaks.size / count).toInt())
            var m = 0f
            for (j in from until min(to, framePeaks.size)) m = max(m, framePeaks[j])
            out[i] = m
        }
        val top = out.max()
        return if (top <= 0f) out.toList() else out.map { it / top }
    }
}

object SilenceMap {
    /** Keep this much of each silence so speech onsets and trailing words are never clipped. */
    const val LEAVE_MS = 150

    /** Merges consecutive quiet frames into ranges at least [minSilenceMs] long. */
    fun fromFrameRms(
        frameRms: List<Float>,
        frameMs: Int,
        silenceRms: Float,
        minSilenceMs: Int,
        durationMs: Int
    ): List<TimeRangeMs> {
        val ranges = ArrayList<TimeRangeMs>()
        var runStart = -1
        fun close(endFrame: Int) {
            if (runStart < 0) return
            val start = runStart * frameMs
            val end = min(durationMs, endFrame * frameMs)
            if (end - start >= minSilenceMs) ranges.add(TimeRangeMs(start, end))
            runStart = -1
        }
        for (i in frameRms.indices) {
            if (frameRms[i] < silenceRms) {
                if (runStart < 0) runStart = i
            } else close(i)
        }
        close(frameRms.size)
        return ranges
    }

    /**
     * Where to jump when playback has reached [positionMs]: the end of the silence it is inside
     * (minus [leaveMs]), or null when it is not inside a skippable silence. [silences] must be sorted.
     */
    fun skipTarget(silences: List<TimeRangeMs>, positionMs: Int, leaveMs: Int = LEAVE_MS): Int? {
        var low = 0
        var high = silences.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val range = silences[mid]
            when {
                positionMs < range.startMs -> high = mid - 1
                positionMs >= range.endMs -> low = mid + 1
                else -> {
                    val target = range.endMs - leaveMs
                    return if (target > positionMs && range.durationMs > 2 * leaveMs) target else null
                }
            }
        }
        return null
    }

    fun totalSkippableMs(silences: List<TimeRangeMs>, leaveMs: Int = LEAVE_MS): Long =
        silences.sumOf { max(0, it.durationMs - 2 * leaveMs).toLong() }
}
