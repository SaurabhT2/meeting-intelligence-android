package com.saurabhtiwari.voicetranscriber

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** Deterministic capture-quality assessment; this is feedback, not a speech-recognition score. */
data class AudioQualityReport(
    val durationMs: Int,
    val rms: Float,
    val peak: Float,
    val clippedSampleRatio: Float,
    val silentFrameRatio: Float,
    val estimatedNoiseFloorRms: Float,
    val estimatedSnrDb: Float?,
    val grade: Grade,
    val feedback: List<String>
) {
    enum class Grade { GOOD, WARNING, POOR }

    companion object {
        val EMPTY = AudioQualityReport(
            0, 0f, 0f, 0f, 1f, 0f, null, Grade.POOR,
            listOf("No audio samples were available to assess.")
        )
    }
}

/**
 * Streaming PCM quality estimator. It reports measurable signal defects and uses a conservative
 * lower-quintile frame RMS as a noise-floor proxy. The SNR is explicitly an estimate, not a
 * calibrated acoustic measurement; real-device and reference-audio acceptance remains required.
 */
internal class AudioQualityAccumulator(
    private val sampleRate: Int = WHISPER_SAMPLE_RATE,
    private val frameMs: Int = 100,
    private val silenceRms: Float = 0.008f,
    private val clippingThreshold: Float = 0.995f
) {
    init {
        require(sampleRate > 0 && frameMs > 0)
        require(silenceRms >= 0f && clippingThreshold in 0f..1f)
    }

    private val frameSamples = max(1, sampleRate * frameMs / 1000)
    private val frameLevels = ArrayList<Float>()
    private var frameSquares = 0.0
    private var framePeak = 0f
    private var frameCount = 0
    private var totalSamples = 0L
    private var totalSquares = 0.0
    private var clippedSamples = 0L
    private var absolutePeak = 0f

    fun append(samples: FloatArray) {
        for (sample in samples) {
            val value = sample.coerceIn(-1f, 1f)
            val absolute = kotlin.math.abs(value)
            totalSquares += value.toDouble() * value
            frameSquares += value.toDouble() * value
            if (absolute > absolutePeak) absolutePeak = absolute
            if (absolute > framePeak) framePeak = absolute
            if (absolute >= clippingThreshold) clippedSamples++
            totalSamples++
            if (++frameCount == frameSamples) closeFrame()
        }
    }

    private fun closeFrame() {
        if (frameCount == 0) return
        frameLevels.add(sqrt(frameSquares / frameCount).toFloat())
        frameSquares = 0.0
        framePeak = 0f
        frameCount = 0
    }

    fun finish(): AudioQualityReport {
        closeFrame()
        if (totalSamples == 0L) return AudioQualityReport.EMPTY
        val durationMs = (totalSamples * 1000L / sampleRate).toInt()
        val rms = sqrt(totalSquares / totalSamples).toFloat()
        val silentFrames = frameLevels.count { it < silenceRms }
        val silentRatio = silentFrames.toFloat() / frameLevels.size.coerceAtLeast(1)
        val sorted = frameLevels.sorted()
        val noiseFloor = percentile(sorted, 0.20f)
        val activeLevel = percentile(sorted, 0.80f)
        val snr = if (noiseFloor > 0f && activeLevel > 0f) {
            (20.0 * log10(activeLevel.toDouble() / noiseFloor)).toFloat().coerceAtLeast(0f)
        } else null
        val clippedRatio = clippedSamples.toFloat() / totalSamples
        val feedback = mutableListOf<String>()
        var grade = AudioQualityReport.Grade.GOOD

        if (durationMs < MIN_ACCEPTABLE_DURATION_MS) {
            grade = AudioQualityReport.Grade.POOR
            feedback += "Recording is very short; capture a longer sample before relying on its transcript."
        }
        if (rms < LOW_RMS) {
            grade = AudioQualityReport.Grade.POOR
            feedback += "Input level is very low. Move closer to the microphone and check microphone access."
        }
        if (clippedRatio > CLIPPING_RATIO_LIMIT) {
            grade = AudioQualityReport.Grade.POOR
            feedback += "Audio is clipping. Reduce input gain or move the microphone farther from the speaker."
        }
        if (silentRatio > SILENCE_RATIO_LIMIT && rms >= LOW_RMS) {
            if (grade == AudioQualityReport.Grade.GOOD) grade = AudioQualityReport.Grade.WARNING
            feedback += "Large silent portions were detected. Check microphone placement and recording continuity."
        }
        if (noiseFloor > NOISE_FLOOR_LIMIT && (snr == null || snr < MIN_ESTIMATED_SNR_DB)) {
            if (grade == AudioQualityReport.Grade.GOOD) grade = AudioQualityReport.Grade.WARNING
            feedback += "Background noise may be high. Enable supported device noise suppression and record in a quieter space."
        }
        if (feedback.isEmpty()) feedback += "Recording level and continuity look acceptable."
        return AudioQualityReport(
            durationMs, rms, absolutePeak, clippedRatio, silentRatio, noiseFloor, snr, grade, feedback
        )
    }

    private fun percentile(values: List<Float>, fraction: Float): Float {
        if (values.isEmpty()) return 0f
        val index = ((values.size - 1) * fraction).toInt().coerceIn(0, values.lastIndex)
        return values[index]
    }

    private companion object {
        const val MIN_ACCEPTABLE_DURATION_MS = 1_000
        const val LOW_RMS = 0.008f
        const val CLIPPING_RATIO_LIMIT = 0.01f
        const val SILENCE_RATIO_LIMIT = 0.35f
        const val NOISE_FLOOR_LIMIT = 0.025f
        const val MIN_ESTIMATED_SNR_DB = 12f
    }
}
