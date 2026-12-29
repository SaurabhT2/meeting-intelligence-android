package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioQualityTest {
    @Test
    fun quietInputIsReportedAsPoorQuality() {
        val analyzer = AudioQualityAccumulator(sampleRate = 1_000, frameMs = 100)
        analyzer.append(FloatArray(2_000) { 0.001f })
        val report = analyzer.finish()
        assertEquals(AudioQualityReport.Grade.POOR, report.grade)
        assertTrue(report.feedback.any { it.contains("very low") })
    }

    @Test
    fun clippedInputProducesActionableFeedback() {
        val analyzer = AudioQualityAccumulator(sampleRate = 1_000, frameMs = 100)
        analyzer.append(FloatArray(2_000) { if (it % 2 == 0) 1f else -1f })
        val report = analyzer.finish()
        assertTrue(report.clippedSampleRatio > 0.99f)
        assertTrue(report.feedback.any { it.contains("clipping") })
    }

    @Test
    fun cleanToneIsNotFlaggedForClippingOrSilence() {
        val analyzer = AudioQualityAccumulator(sampleRate = 1_000, frameMs = 100)
        analyzer.append(FloatArray(2_000) { (0.02 * sin(2 * PI * 100 * it / 1_000)).toFloat() })
        val report = analyzer.finish()
        assertEquals(AudioQualityReport.Grade.GOOD, report.grade)
        assertEquals(0f, report.clippedSampleRatio, 0f)
        assertEquals(0f, report.silentFrameRatio, 0f)
    }

    @Test
    fun steadyHighNoiseFloorProducesWarning() {
        val analyzer = AudioQualityAccumulator(sampleRate = 1_000, frameMs = 100)
        analyzer.append(FloatArray(2_000) { 0.05f })
        val report = analyzer.finish()
        assertEquals(AudioQualityReport.Grade.WARNING, report.grade)
        assertTrue(report.estimatedNoiseFloorRms > 0.025f)
        assertTrue(report.feedback.any { it.contains("Background noise") })
    }

    @Test
    fun longSilentIntervalsProduceContinuityFeedback() {
        val analyzer = AudioQualityAccumulator(sampleRate = 1_000, frameMs = 100)
        analyzer.append(FloatArray(2_000) { if (it < 800) 0f else 0.05f })
        val report = analyzer.finish()
        assertTrue(report.silentFrameRatio >= 0.35f)
        assertTrue(report.feedback.any { it.contains("silent portions") })
    }

    @Test
    fun arbitraryChunkingProducesSameQualityReport() {
        val input = FloatArray(3_000) { (0.1 * sin(2 * PI * 80 * it / 1_000)).toFloat() }
        val whole = AudioQualityAccumulator(sampleRate = 1_000).apply { append(input) }.finish()
        val split = AudioQualityAccumulator(sampleRate = 1_000).apply {
            input.toList().chunked(137).forEach { append(it.toFloatArray()) }
        }.finish()
        assertEquals(whole, split)
    }

    @Test
    fun emptyInputIsExplicitlyUnusable() {
        assertEquals(AudioQualityReport.EMPTY, AudioQualityAccumulator().finish())
    }
}
