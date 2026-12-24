package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Non-destructive trim: the audio file is never modified, only the range that plays/exports (P2-06). */
data class TrimSpec(val startMs: Int, val endMs: Int) {
    init {
        require(startMs >= 0 && endMs > startMs) { "Trim end must be after trim start." }
    }

    fun clampedTo(durationMs: Int): TrimSpec? {
        if (durationMs <= 0) return null
        val start = startMs.coerceIn(0, durationMs - 1)
        val end = endMs.coerceIn(start + 1, durationMs)
        return TrimSpec(start, end)
    }

    /** True when it covers (almost) the whole recording, i.e. there is nothing to trim. */
    fun isFull(durationMs: Int, toleranceMs: Int = 250): Boolean =
        startMs <= toleranceMs && endMs >= durationMs - toleranceMs
}

/** A named audio highlight / shareable clip over part of a recording (P2-06, P2-08). */
data class AudioClip(val id: String, val label: String, val startMs: Int, val endMs: Int) {
    init {
        require(id.isNotBlank()) { "Clip id is required." }
        require(label.isNotBlank() && label.length <= 160) { "Clip label must contain 1–160 characters." }
        require(startMs >= 0 && endMs > startMs) { "Clip end must be after clip start." }
    }

    val durationMs: Int get() = endMs - startMs
}

/** Private photo attached to a synced meeting (P2-39). */
data class PhotoAttachment(
    val id: String,
    val filename: String,
    val contentType: String,
    val sizeBytes: Long,
    val status: String,
    val downloadUrl: String?
)

/** Edits for one recording, stored beside it as a small JSON sidecar. */
data class AudioEdits(val trim: TrimSpec? = null, val clips: List<AudioClip> = emptyList()) {
    fun withClip(clip: AudioClip): AudioEdits = copy(clips = (clips.filterNot { it.id == clip.id } + clip).sortedBy { it.startMs })
    fun withoutClip(id: String): AudioEdits = copy(clips = clips.filterNot { it.id == id })

    fun toJson(): String = JSONObject().apply {
        put("version", 1)
        trim?.let { put("trim", JSONObject().put("startMs", it.startMs).put("endMs", it.endMs)) }
        put("clips", JSONArray().also { array ->
            clips.forEach {
                array.put(JSONObject().put("id", it.id).put("label", it.label).put("startMs", it.startMs).put("endMs", it.endMs))
            }
        })
    }.toString()

    companion object {
        /** Tolerant parse: corrupt or partial content yields empty edits rather than a crash. */
        fun fromJson(text: String?): AudioEdits {
            if (text.isNullOrBlank()) return AudioEdits()
            return try {
                val root = JSONObject(text)
                val trim = root.optJSONObject("trim")?.let {
                    runCatching { TrimSpec(it.getInt("startMs"), it.getInt("endMs")) }.getOrNull()
                }
                val clips = ArrayList<AudioClip>()
                val array = root.optJSONArray("clips") ?: JSONArray()
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    runCatching {
                        clips.add(AudioClip(o.getString("id"), o.optString("label"), o.getInt("startMs"), o.getInt("endMs")))
                    }
                }
                AudioEdits(trim, clips.sortedBy { it.startMs })
            } catch (_: Exception) {
                AudioEdits()
            }
        }

        fun sidecarFor(audio: File): File = File(audio.parentFile, audio.name + ".edits.json")

        fun load(audio: File): AudioEdits = fromJson(sidecarFor(audio).takeIf { it.exists() }?.readText())

        fun save(audio: File, edits: AudioEdits) = writeTextAtomically(sidecarFor(audio), edits.toJson())
    }
}

/** Playback behaviour implied by a trim. */
object TrimPlayback {
    /** Position to resume from: a position before the trim start jumps to the start. */
    fun enforceStart(trim: TrimSpec?, positionMs: Int): Int = if (trim != null && positionMs < trim.startMs) trim.startMs else positionMs

    fun pastEnd(trim: TrimSpec?, positionMs: Int): Boolean = trim != null && positionMs >= trim.endMs
}

/** Encodes float PCM as a mono 16-bit WAV so a clip can be shared without a codec dependency. */
object WavEncoder {
    fun encode(samples: FloatArray, sampleRate: Int): ByteArray {
        require(sampleRate > 0) { "Sample rate must be positive." }
        val dataBytes = samples.size * 2
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        buffer.putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(dataBytes)
        for (s in samples) {
            val clipped = s.coerceIn(-1f, 1f)
            buffer.putShort((clipped * Short.MAX_VALUE).toInt().toShort())
        }
        return buffer.array()
    }

    /** Samples for [startMs, endMs) of a mono buffer, clamped to its length; empty when out of range. */
    fun slice(samples: FloatArray, sampleRate: Int, startMs: Int, endMs: Int): FloatArray {
        val from = (startMs.toLong() * sampleRate / 1000).coerceIn(0, samples.size.toLong()).toInt()
        val to = (endMs.toLong() * sampleRate / 1000).coerceIn(from.toLong(), samples.size.toLong()).toInt()
        return samples.copyOfRange(from, to)
    }
}
