package com.saurabhtiwari.voicetranscriber

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingLifecycleTest {
    private class FakeRecorder(
        private val result: File?,
        private val stopFailure: Exception? = null
    ) : MeetingRecorder {
        var starts = 0
        var pauses = 0
        var resumes = 0
        var stops = 0

        override fun start(): File {
            starts++
            return result ?: error("No output file configured")
        }

        override fun pause() { pauses++ }
        override fun resume() { resumes++ }
        override fun stop(): File? {
            stops++
            stopFailure?.let { throw it }
            return result
        }
    }

    private fun tempFile(name: String = "recording.m4a") =
        File(Files.createTempDirectory("recording-lifecycle").toFile(), name)

    private fun started(recorder: MeetingRecorder, afterStop: () -> Unit = {}) =
        RecordingLifecycle.Started(recorder, recorder.start(), afterStop)

    @Test
    fun startIsIdempotentAndCreatesOnlyOneRecorder() {
        var now = 1_000L
        val lifecycle = RecordingLifecycle { now }
        val file = tempFile()
        val recorder = FakeRecorder(file)
        var creates = 0

        assertTrue(lifecycle.start { creates++; started(recorder) })
        now += 500L
        assertTrue(lifecycle.start { creates++; error("must not create a second recorder") })

        assertEquals(1, creates)
        assertEquals(1, recorder.starts)
        assertTrue(lifecycle.state.value.active)
        assertSame(file, lifecycle.state.value.file)
        assertEquals(500L, lifecycle.state.value.elapsedAt(now))
    }

    @Test
    fun pauseAndResumeAreIdempotentAndPausedTimeIsExcluded() {
        var now = 10_000L
        val lifecycle = RecordingLifecycle { now }
        val file = tempFile()
        val recorder = FakeRecorder(file)
        assertTrue(lifecycle.start { RecordingLifecycle.Started(recorder, file) })

        now = 12_000L
        lifecycle.pause()
        lifecycle.pause()
        assertEquals(1, recorder.pauses)
        assertTrue(lifecycle.state.value.paused)
        assertEquals(2_000L, lifecycle.state.value.elapsedAt(90_000L))

        now = 90_000L
        lifecycle.resume()
        lifecycle.resume()
        assertEquals(1, recorder.resumes)
        assertFalse(lifecycle.state.value.paused)
        now = 91_500L
        assertEquals(3_500L, lifecycle.state.value.elapsedAt(now))
    }

    @Test
    fun pauseBeforeStartAndResumeAfterStopAreSafeNoOps() {
        val lifecycle = RecordingLifecycle { 1_000L }
        lifecycle.pause()
        lifecycle.resume()
        assertFalse(lifecycle.state.value.active)

        val file = tempFile()
        val recorder = FakeRecorder(file)
        assertTrue(lifecycle.start { RecordingLifecycle.Started(recorder, file) })
        assertSame(file, lifecycle.stop())
        lifecycle.resume()
        assertEquals(0, recorder.resumes)
        assertFalse(lifecycle.state.value.active)
    }

    @Test
    fun stopIsIdempotentAndCompletedFileCanBeTakenOnlyOnce() {
        val lifecycle = RecordingLifecycle { 5_000L }
        val file = tempFile()
        val recorder = FakeRecorder(file)
        var cleanupCalls = 0
        assertTrue(lifecycle.start {
            started(recorder) { cleanupCalls++ }
        })

        assertSame(file, lifecycle.stop())
        assertNull(lifecycle.stop())
        assertSame(file, lifecycle.takeCompleted())
        assertNull(lifecycle.takeCompleted())
        assertEquals(1, recorder.stops)
        assertEquals(1, cleanupCalls)
    }

    @Test
    fun startFailurePublishesErrorAndAllowsRetry() {
        val lifecycle = RecordingLifecycle { 1_000L }
        assertFalse(lifecycle.start { throw IllegalStateException("microphone unavailable") })
        assertEquals("microphone unavailable", lifecycle.state.value.error)
        assertFalse(lifecycle.state.value.active)

        val file = tempFile()
        val recorder = FakeRecorder(file)
        assertTrue(lifecycle.start { RecordingLifecycle.Started(recorder, file) })
        assertTrue(lifecycle.state.value.active)
        assertEquals("", lifecycle.state.value.error)
    }

    @Test
    fun tooShortOrFailedFinalizationDoesNotPublishCompletedFile() {
        val lifecycle = RecordingLifecycle { 1_000L }
        // A real recorder's start returns a file; its stop may still return null for a short clip.
        val file = tempFile()
        val shortRecorder = object : MeetingRecorder {
            override fun start() = file
            override fun pause() = Unit
            override fun resume() = Unit
            override fun stop(): File? = null
        }
        assertTrue(lifecycle.start { started(shortRecorder) })
        assertNull(lifecycle.stop())
        assertNull(lifecycle.takeCompleted())
        assertFalse(lifecycle.state.value.active)
        assertTrue(lifecycle.state.value.error.isNotBlank())
    }

    @Test
    fun stopExceptionStillRunsCleanupAndPublishesFailure() {
        val lifecycle = RecordingLifecycle { 1_000L }
        val file = tempFile()
        val recorder = FakeRecorder(file, IllegalStateException("encoder finalization failed"))
        var cleanupCalls = 0
        assertTrue(lifecycle.start {
            RecordingLifecycle.Started(recorder, file) { cleanupCalls++ }
        })

        assertNull(lifecycle.stop())
        assertEquals("encoder finalization failed", lifecycle.state.value.error)
        assertEquals(1, cleanupCalls)
        assertNull(lifecycle.takeCompleted())
    }

    @Test
    fun optionalLiveCleanupFailureDoesNotDiscardCompletedRecording() {
        val lifecycle = RecordingLifecycle { 1_000L }
        val file = tempFile()
        val recorder = FakeRecorder(file)
        assertTrue(lifecycle.start {
            started(recorder) { error("live backend unavailable") }
        })

        assertSame(file, lifecycle.stop())
        assertSame(file, lifecycle.takeCompleted())
        assertEquals("", lifecycle.state.value.error)
    }

    @Test
    fun repeatedStartStopCyclesNeverReuseAStoppedRecorder() {
        val lifecycle = RecordingLifecycle { 1_000L }
        val recorders = mutableListOf<FakeRecorder>()
        repeat(5) { index ->
            val file = tempFile("recording-$index.m4a")
            val recorder = FakeRecorder(file)
            recorders += recorder
            assertTrue(lifecycle.start { started(recorder) })
            assertSame(file, lifecycle.stop())
            assertSame(file, lifecycle.takeCompleted())
        }
        assertEquals(List(5) { 1 }, recorders.map { it.starts })
        assertEquals(List(5) { 1 }, recorders.map { it.stops })
    }
    @Test
    fun stopWhilePausedFinalizesFileAndPublishesCompletedFileOnce() {
        var now = 1_000L
        val lifecycle = RecordingLifecycle { now }
        val file = tempFile()
        val recorder = FakeRecorder(file)
        var cleanupCalls = 0
        assertTrue(lifecycle.start { started(recorder) { cleanupCalls++ } })

        now = 3_000L
        lifecycle.pause()
        now = 33_000L

        assertSame(file, lifecycle.stop())
        assertFalse(lifecycle.state.value.active)
        assertSame(file, lifecycle.takeCompleted())
        assertNull(lifecycle.takeCompleted())
        assertEquals(1, recorder.stops)
        assertEquals(1, cleanupCalls)
    }

}