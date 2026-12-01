package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioAnalysisTest {
    private val rate = 16_000

    private fun tone(seconds: Double, amplitude: Float = 0.5f) =
        FloatArray((seconds * rate).toInt()) { (amplitude * sin(2 * PI * 220 * it / rate)).toFloat() }

    private fun quiet(seconds: Double) = FloatArray((seconds * rate).toInt())

    private fun analyse(vararg parts: FloatArray, chunk: Int = Int.MAX_VALUE): AudioAnalysis {
        val acc = AudioAnalysisAccumulator(rate)
        val all = parts.fold(FloatArray(0)) { a, b -> a + b }
        var i = 0
        while (i < all.size) {
            val end = minOf(all.size, i + chunk)
            acc.append(all.copyOfRange(i, end))
            i = end
        }
        return acc.finish()
    }

    @Test
    fun findsASilenceBetweenTwoSpeechBursts() {
        val result = analyse(tone(2.0), quiet(3.0), tone(2.0))
        assertEquals(1, result.silences.size)
        assertEquals(2_000, result.silences[0].startMs)
        assertEquals(5_000, result.silences[0].endMs)
        assertEquals(7_000, result.durationMs)
    }

    @Test
    fun ignoresPausesShorterThanTheMinimum() {
        assertTrue(analyse(tone(2.0), quiet(0.4), tone(2.0)).silences.isEmpty())
    }

    @Test
    fun chunkingDoesNotChangeTheResult() {
        val whole = analyse(tone(1.0), quiet(2.0), tone(1.0))
        val split = analyse(tone(1.0), quiet(2.0), tone(1.0), chunk = 777)
        assertEquals(whole.silences, split.silences)
        assertEquals(whole.peaks, split.peaks)
    }

    @Test
    fun trailingSilenceIsClosedAtTheEndOfTheAudio() {
        val result = analyse(tone(1.0), quiet(2.0))
        assertEquals(TimeRangeMs(1_000, 3_000), result.silences.single())
    }

    @Test
    fun waveformIsNormalisedAndBounded() {
        val result = analyse(tone(1.0, 0.2f), tone(1.0, 0.4f))
        assertTrue(result.peaks.size <= AudioAnalysisAccumulator.DEFAULT_BUCKETS)
        assertEquals(1f, result.peaks.max(), 0.0001f)
        assertTrue(result.peaks.all { it in 0f..1f })
    }

    @Test
    fun emptyAudioProducesEmptyAnalysis() {
        val result = analyse()
        assertTrue(result.peaks.isEmpty() && result.silences.isEmpty())
        assertEquals(0, result.durationMs)
    }

    @Test
    fun downsampleKeepsPeaksWhenFewerFramesThanBuckets() {
        assertEquals(listOf(0.5f, 1f), Waveform.downsample(listOf(0.25f, 0.5f), 10))
    }

    @Test
    fun skipTargetJumpsToJustBeforeSpeechResumes() {
        val silences = listOf(TimeRangeMs(2_000, 5_000), TimeRangeMs(9_000, 9_200))
        assertEquals(4_850, SilenceMap.skipTarget(silences, 2_000))
        assertEquals(4_850, SilenceMap.skipTarget(silences, 3_333))
        assertNull(SilenceMap.skipTarget(silences, 4_900)) // already within the kept tail
        assertNull(SilenceMap.skipTarget(silences, 1_000))
        assertNull(SilenceMap.skipTarget(silences, 5_000))
        assertNull(SilenceMap.skipTarget(silences, 9_100)) // too short to be worth skipping
        assertNull(SilenceMap.skipTarget(emptyList(), 100))
    }

    @Test
    fun totalSkippableExcludesTheKeptMargins() {
        assertEquals(2_700L, SilenceMap.totalSkippableMs(listOf(TimeRangeMs(2_000, 5_000))))
    }
}
