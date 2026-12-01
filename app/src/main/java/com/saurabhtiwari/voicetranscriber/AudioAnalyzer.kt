package com.saurabhtiwari.voicetranscriber

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/**
 * Android glue for [AudioAnalysisAccumulator] and [WavEncoder]: decodes a local recording with the
 * existing [AndroidAudioDecoder] (16 kHz mono float) so waveform, silence map and clips come from the
 * audio itself, not from the transcript.
 */
object AudioAnalyzer {
    suspend fun analyze(context: Context, file: File): AudioAnalysis = withContext(Dispatchers.IO) {
        val accumulator = AudioAnalysisAccumulator(WHISPER_SAMPLE_RATE)
        AndroidAudioDecoder.decodeToChunks(
            context = context,
            uri = Uri.fromFile(file),
            onDuration = { },
            onChunk = { samples, _ -> accumulator.append(samples) }
        )
        accumulator.finish()
    }

    /**
     * Writes [range] of [file] as a mono 16-bit WAV to [out]. The source file is not modified.
     * Only the samples inside the range are kept in memory.
     * @return false when the range lies outside the audio (nothing is written).
     */
    suspend fun writeClipWav(context: Context, file: File, range: TimeRangeMs, out: OutputStream): Boolean =
        withContext(Dispatchers.IO) {
            val fromSample = range.startMs.toLong() * WHISPER_SAMPLE_RATE / 1000
            val toSample = range.endMs.toLong() * WHISPER_SAMPLE_RATE / 1000
            val kept = ArrayList<FloatArray>()
            var offset = 0L
            AndroidAudioDecoder.decodeToChunks(
                context = context,
                uri = Uri.fromFile(file),
                onDuration = { },
                onChunk = { samples, _ ->
                    val chunkStart = offset
                    val chunkEnd = offset + samples.size
                    offset = chunkEnd
                    if (chunkEnd > fromSample && chunkStart < toSample) {
                        val from = (maxOf(fromSample, chunkStart) - chunkStart).toInt()
                        val to = (minOf(toSample, chunkEnd) - chunkStart).toInt()
                        kept.add(samples.copyOfRange(from, to))
                    }
                }
            )
            val clip = FloatArray(kept.sumOf { it.size })
            var position = 0
            for (part in kept) {
                part.copyInto(clip, position)
                position += part.size
            }
            if (clip.isEmpty()) return@withContext false
            out.write(WavEncoder.encode(clip, WHISPER_SAMPLE_RATE))
            true
        }
}
