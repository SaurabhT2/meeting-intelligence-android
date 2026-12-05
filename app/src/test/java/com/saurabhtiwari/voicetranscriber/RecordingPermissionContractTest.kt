package com.saurabhtiwari.voicetranscriber

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-level guard for the permission boundary. Runtime permission-dialog behavior is covered
 * separately by emulator instrumentation; this contract prevents a regression where a denied
 * microphone permission could still invoke the recording start path.
 */
class RecordingPermissionContractTest {
    private fun source(): String {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(
                directory,
                "app/src/main/java/com/saurabhtiwari/voicetranscriber/WorkspaceRootScreen.kt"
            )
            if (candidate.isFile) return candidate.readText()
            directory = directory.parentFile
        }
        error("Could not locate MainActivity.kt")
    }

    @Test
    fun deniedMicrophonePermissionReportsErrorWithoutStartingRecording() {
        val code = source()
        val callbackStart = code.indexOf("val recordingPermissions = rememberLauncherForActivityResult")
        val requestStart = code.indexOf("fun requestRecording()", callbackStart)
        val requestEnd = code.indexOf("val transcriptionStatus", requestStart)
        assertTrue("permission callback must exist", callbackStart >= 0)
        assertTrue("recording request function must exist", requestStart > callbackStart)
        assertTrue("permission request block must be bounded", requestEnd > requestStart)

        val callback = code.substring(callbackStart, requestStart)
        assertTrue(
            "recording must start only when microphone permission is granted",
            callback.contains("if (micGranted) vm.startRecording()")
        )
        assertTrue(
            "denial must report an actionable microphone error",
            callback.contains("else vm.reportRecordingError(") &&
                callback.contains("Microphone access is required to record a meeting.")
        )
    }

    @Test
    fun notificationPermissionIsOptionalButMicrophonePermissionIsMandatory() {
        val code = source()
        val callbackStart = code.indexOf("val recordingPermissions = rememberLauncherForActivityResult")
        val requestStart = code.indexOf("fun requestRecording()", callbackStart)
        val requestEnd = code.indexOf("val transcriptionStatus", requestStart)
        assertTrue(callbackStart >= 0 && requestStart > callbackStart && requestEnd > requestStart)
        val request = code.substring(requestStart, requestEnd)

        assertTrue(request.contains("val micGranted = ContextCompat.checkSelfPermission"))
        assertTrue(request.contains("if (!micGranted) add(Manifest.permission.RECORD_AUDIO)"))
        assertTrue(request.contains("if (needsNotifications) add(Manifest.permission.POST_NOTIFICATIONS)"))
        assertTrue(request.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU"))
    }
}