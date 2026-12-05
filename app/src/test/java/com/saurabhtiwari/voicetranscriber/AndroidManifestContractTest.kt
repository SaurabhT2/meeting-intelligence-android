package com.saurabhtiwari.voicetranscriber

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class AndroidManifestContractTest {
    private fun repoFile(path: String): File {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, path)
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        error("Could not locate repository file: $path")
    }

    private fun manifest() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder()
        .parse(repoFile("app/src/main/AndroidManifest.xml"))
        .documentElement

    private fun Element.nodes(tag: String) = getElementsByTagName(tag)

    private fun Element.attribute(name: String) = getAttributeNS(
        "http://schemas.android.com/apk/res/android", name
    )

    @Test
    fun microphoneAndForegroundServicePermissionsAreDeclared() {
        val root = manifest()
        val permissions = root.nodes("uses-permission")
        val names = (0 until permissions.length).map {
            (permissions.item(it) as Element).attribute("name")
        }
        assertTrue("RECORD_AUDIO", names.contains("android.permission.RECORD_AUDIO"))
        assertTrue("FOREGROUND_SERVICE", names.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue("FOREGROUND_SERVICE_MICROPHONE", names.contains("android.permission.FOREGROUND_SERVICE_MICROPHONE"))
        assertTrue("POST_NOTIFICATIONS", names.contains("android.permission.POST_NOTIFICATIONS"))
    }

    @Test
    fun recordingServiceIsPrivateAndDeclaredAsMicrophoneForegroundService() {
        val services = manifest().nodes("service")
        val service = (0 until services.length)
            .map { services.item(it) as Element }
            .firstOrNull { it.attribute("name") == ".RecordingService" }
        assertNotNull("RecordingService declaration", service)
        assertEquals("false", service!!.attribute("exported"))
        assertEquals("microphone", service.attribute("foregroundServiceType"))
    }

    @Test
    fun backgroundWorkServiceIsPrivateAndDeclaredAsDataSync() {
        val services = manifest().nodes("service")
        val service = (0 until services.length)
            .map { services.item(it) as Element }
            .firstOrNull { it.attribute("name") == ".KeepAliveService" }
        assertNotNull("KeepAliveService declaration", service)
        assertEquals("false", service!!.attribute("exported"))
        assertEquals("dataSync", service.attribute("foregroundServiceType"))
    }

    @Test
    fun applicationDisablesBackupAndCleartextTraffic() {
        val app = manifest().nodes("application").item(0) as Element
        assertEquals("false", app.attribute("allowBackup"))
        assertEquals("false", app.attribute("usesCleartextTraffic"))
    }

    @Test
    fun authCallbackDeepLinkUsesTheRegisteredPrivateSchemeAndSingleTopActivity() {
        val root = manifest()
        val filters = root.nodes("intent-filter")
        var found = false
        for (i in 0 until filters.length) {
            val filter = filters.item(i) as Element
            val data = filter.nodes("data")
            for (j in 0 until data.length) {
                val item = data.item(j) as Element
                if (item.attribute("scheme") == "meetingworkspace" &&
                    item.attribute("host") == "auth" &&
                    item.attribute("path") == "/callback"
                ) found = true
            }
        }
        assertTrue("meetingworkspace://auth/callback", found)

        val activities = root.nodes("activity")
        val mainActivity = (0 until activities.length)
            .map { activities.item(it) as Element }
            .firstOrNull { it.attribute("name") == ".MainActivity" }
        assertNotNull("MainActivity declaration", mainActivity)
        assertEquals("singleTop", mainActivity!!.attribute("launchMode"))
    }

    @Test
    fun androidCiRequiresUnitTestsLintBuildAndAlignmentCheck() {
        val workflow = repoFile(".github/workflows/android.yml").readText()
        assertTrue(workflow.contains("./gradlew testDebugUnitTest"))
        assertTrue(workflow.contains("./gradlew lintDebug"))
        assertTrue(workflow.contains("./gradlew assembleDebug"))
        assertTrue(workflow.contains("./scripts/check-16kb-alignment.sh app/build/outputs/apk/debug/app-debug.apk"))
        assertFalse(workflow.contains("continue-on-error: true"))
    }
}