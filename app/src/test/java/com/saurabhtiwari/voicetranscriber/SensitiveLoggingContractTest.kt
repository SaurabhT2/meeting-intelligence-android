package com.saurabhtiwari.voicetranscriber

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveLoggingContractTest {
    private fun repoFile(path: String): File {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, path)
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        error("Could not locate repository file: $path")
    }

    @Test
    fun authenticationRecordingAndAudioLinkPathsDoNotWriteSensitiveLogs() {
        val sensitivePaths = listOf(
            "app/src/main/java/com/saurabhtiwari/voicetranscriber/WorkspaceBackend.kt",
            "app/src/main/java/com/saurabhtiwari/voicetranscriber/MainActivity.kt",
            "app/src/main/java/com/saurabhtiwari/voicetranscriber/LiveStreamer.kt",
            "app/src/main/java/com/saurabhtiwari/voicetranscriber/SyncWork.kt",
            "app/src/main/java/com/saurabhtiwari/voicetranscriber/Recording.kt",
            "app/src/main/java/com/saurabhtiwari/voicetranscriber/AudioLinks.kt"
        )
        val loggingCall = Regex("""\b(?:Log|Timber)\.[vdiew]\s*\(|System\.(?:out|err)|println\s*\(|printStackTrace\s*\(""")
        val violations = sensitivePaths.flatMap { path ->
            repoFile(path).readLines().mapIndexedNotNull { index, line ->
                if (loggingCall.containsMatchIn(line)) "$path:${index + 1}: $line" else null
            }
        }
        assertTrue(
            "Sensitive paths must not write raw auth tokens, audio links or transcripts to logs:\n" +
                violations.joinToString("\n"),
            violations.isEmpty()
        )
    }
}