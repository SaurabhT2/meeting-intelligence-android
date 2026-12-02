package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioClipsTest {
    @Test
    fun trimMustHavePositiveLength() {
        assertThrows(IllegalArgumentException::class.java) { TrimSpec(5_000, 5_000) }
        assertThrows(IllegalArgumentException::class.java) { TrimSpec(-1, 100) }
    }

    @Test
    fun trimIsClampedToTheAudioLength() {
        assertEquals(TrimSpec(1_000, 60_000), TrimSpec(1_000, 90_000).clampedTo(60_000))
        assertEquals(TrimSpec(59_999, 60_000), TrimSpec(70_000, 80_000).clampedTo(60_000))
        assertNull(TrimSpec(0, 10).clampedTo(0))
    }

    @Test
    fun fullTrimIsRecognisedAsNothingToTrim() {
        assertTrue(TrimSpec(0, 60_000).isFull(60_000))
        assertFalse(TrimSpec(5_000, 60_000).isFull(60_000))
    }

    @Test
    fun playbackRespectsTheTrimWindow() {
        val trim = TrimSpec(2_000, 8_000)
        assertEquals(2_000, TrimPlayback.enforceStart(trim, 500))
        assertEquals(4_000, TrimPlayback.enforceStart(trim, 4_000))
        assertEquals(500, TrimPlayback.enforceStart(null, 500))
        assertTrue(TrimPlayback.pastEnd(trim, 8_000))
        assertFalse(TrimPlayback.pastEnd(trim, 7_999))
        assertFalse(TrimPlayback.pastEnd(null, 99_999))
    }

    @Test
    fun editsRoundTripThroughJson() {
        val edits = AudioEdits(
            trim = TrimSpec(1_000, 9_000),
            clips = listOf(AudioClip("b", "Decision", 5_000, 7_000), AudioClip("a", "Intro", 1_000, 2_000))
        )
        val parsed = AudioEdits.fromJson(edits.toJson())
        assertEquals(edits.trim, parsed.trim)
        assertEquals(listOf("a", "b"), parsed.clips.map { it.id }) // sorted by start
    }

    @Test
    fun corruptOrMissingSidecarYieldsEmptyEdits() {
        assertEquals(AudioEdits(), AudioEdits.fromJson(null))
        assertEquals(AudioEdits(), AudioEdits.fromJson("{not json"))
        val partial = AudioEdits.fromJson("""{"trim":{"startMs":9,"endMs":3},"clips":[{"id":"x","startMs":5,"endMs":1},{"id":"ok","label":"Valid clip","startMs":1,"endMs":2}]}""")
        assertNull(partial.trim)
        assertEquals(listOf("ok"), partial.clips.map { it.id })
    }

    @Test
    fun addingAClipWithTheSameIdReplacesIt() {
        val edits = AudioEdits().withClip(AudioClip("a", "one", 0, 10)).withClip(AudioClip("a", "two", 0, 20))
        assertEquals(1, edits.clips.size)
        assertEquals("two", edits.clips[0].label)
        assertTrue(edits.withoutClip("a").clips.isEmpty())
    }

    @Test
    fun namedHighlightsPersistAndReplaceByIdWithoutChangingTrim() {
        val original = AudioEdits(trim = TrimSpec(0, 12_000))
        val first = AudioClip("a", "Decision", 2_000, 5_000)
        val second = AudioClip("b", "Action item", 6_000, 9_000)
        val edits = original.withClip(first).withClip(second)
        val decoded = AudioEdits.fromJson(edits.toJson())
        assertEquals(original.trim, decoded.trim)
        assertEquals(listOf("Decision", "Action item"), decoded.clips.map { it.label })
        val renamed = decoded.withClip(first.copy(label = "Final decision"))
        assertEquals(2, renamed.clips.size)
        assertEquals("Final decision", renamed.clips.first().label)
        assertEquals(listOf("b"), renamed.withoutClip("a").clips.map { it.id })
    }

    @Test
    fun namedClipRequiresAValidLabelAndPositiveRange() {
        assertThrows(IllegalArgumentException::class.java) { AudioClip("a", "", 0, 100) }
        assertThrows(IllegalArgumentException::class.java) { AudioClip("a", "Intro", 100, 100) }
    }

    @Test
    fun sidecarIsDerivedFromTheAudioFileName() {
        val audio = java.io.File("/tmp/x/rec.m4a")
        assertEquals("rec.m4a.edits.json", AudioEdits.sidecarFor(audio).name)
    }

    @Test
    fun wavHeaderAndSamplesAreCorrect() {
        val bytes = WavEncoder.encode(floatArrayOf(0f, 1f, -1f, 2f), 16_000)
        assertEquals(44 + 8, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals("WAVE", String(bytes, 8, 4))
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16_000, buf.getInt(24))
        assertEquals(8, buf.getInt(40))
        assertEquals(0.toShort(), buf.getShort(44))
        assertEquals(Short.MAX_VALUE, buf.getShort(46))
        assertEquals((-Short.MAX_VALUE).toShort(), buf.getShort(48))
        assertEquals(Short.MAX_VALUE, buf.getShort(50)) // out-of-range input is clipped, not wrapped
    }

    @Test
    fun sliceIsClampedToTheBuffer() {
        val samples = FloatArray(32_000) { it.toFloat() }
        assertEquals(16_000, WavEncoder.slice(samples, 16_000, 500, 1_500).size)
        assertEquals(8_000, WavEncoder.slice(samples, 16_000, 1_500, 9_999).size)
        assertEquals(0, WavEncoder.slice(samples, 16_000, 5_000, 6_000).size)
    }
}
