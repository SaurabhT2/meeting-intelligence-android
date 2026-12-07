package com.saurabhtiwari.voicetranscriber

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** Durable marker for a recording that was active when Android terminated the app process. */
data class InterruptedRecording(
    val audioFile: File,
    val startedAtEpochMs: Long
)

/**
 * Stores only the active recording path and start time. The marker is removed after a normal
 * stop; if the process is killed, the next app launch can warn the owner without automatically
 * uploading a potentially truncated media container.
 */
class RecordingRecoveryStore(private val markerFile: File) {
    @Synchronized
    fun markStarted(audioFile: File, startedAtEpochMs: Long = System.currentTimeMillis()) {
        markerFile.parentFile?.mkdirs()
        val temporary = File(markerFile.parentFile, markerFile.name + ".tmp")
        DataOutputStream(temporary.outputStream().buffered()).use { output ->
            output.writeInt(FORMAT_VERSION)
            output.writeUTF(audioFile.absolutePath)
            output.writeLong(startedAtEpochMs)
            output.flush()
        }
        if (markerFile.exists() && !markerFile.delete()) {
            temporary.delete()
            throw IllegalStateException("Unable to replace the recording recovery marker.")
        }
        if (!temporary.renameTo(markerFile)) {
            temporary.delete()
            throw IllegalStateException("Unable to persist the recording recovery marker.")
        }
    }

    @Synchronized
    fun takeInterrupted(): InterruptedRecording? {
        if (!markerFile.isFile) return null
        return try {
            DataInputStream(markerFile.inputStream().buffered()).use { input ->
                require(input.readInt() == FORMAT_VERSION) { "Unsupported recovery marker." }
                val audio = File(input.readUTF())
                val startedAt = input.readLong()
                require(input.available() == 0) { "Invalid recovery marker." }
                if (!audio.isFile || audio.length() == 0L) null
                else InterruptedRecording(audio, startedAt)
            }
        } catch (_: Exception) {
            null
        } finally {
            markerFile.delete()
        }
    }

    @Synchronized
    fun clear() {
        markerFile.delete()
        File(markerFile.parentFile, markerFile.name + ".tmp").delete()
    }

    private companion object {
        const val FORMAT_VERSION = 1
    }
}
