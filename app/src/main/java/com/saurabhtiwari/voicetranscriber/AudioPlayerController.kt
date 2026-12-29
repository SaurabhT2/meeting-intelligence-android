package com.saurabhtiwari.voicetranscriber

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlayerState(
    val loaded: Boolean = false,
    val playing: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val speed: Float = 1f,
    val error: String = "",
    /** P2-04: when true, silences longer than [SilenceMap] thresholds are skipped during playback. */
    val skipSilence: Boolean = false,
    /** P2-05: normalised 0..1 peak per bar; empty until the audio has been analysed. */
    val waveform: List<Float> = emptyList(),
    /** P2-04: whether any skippable silence was found (the toggle is hidden when there is none). */
    val hasSilence: Boolean = false,
    /** P2-16: measured recording-quality feedback, available after local audio analysis. */
    val quality: AudioQualityReport? = null,
    /** P2-06: non-destructive trim window; playback and seeking stay inside it. */
    val trim: TrimSpec? = null
)

/**
 * Plays one recorded audio file at a time with the platform [MediaPlayer] (no extra dependency;
 * recordings are local AAC files). Must be used from the main thread; [scope] should be a main-thread
 * scope such as `viewModelScope`.
 */
class AudioPlayerController(private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = mutableState.asStateFlow()

    private var player: MediaPlayer? = null
    private var loadedPath: String? = null
    private var prepared = false
    private var finished = false
    private var ticker: Job? = null
    private var silences: List<TimeRangeMs> = emptyList()
    private var skipSilence = false
    private var trim: TrimSpec? = null

    /** Loads a recording stored on this device. */
    fun load(file: File) = loadDataSource(file.absolutePath, file.absolutePath)

    /** Loads an authenticated, short-lived HTTPS URL for a synced meeting recording. */
    fun loadUrl(url: String) {
        if (!url.startsWith("https://")) {
            fail("The secure audio URL is invalid.")
            return
        }
        loadDataSource(url, "remote:$url")
    }

    private fun loadDataSource(dataSource: String, identity: String) {
        if (player != null && loadedPath == identity) return
        release()
        val mediaPlayer = MediaPlayer()
        try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mediaPlayer.setDataSource(dataSource)
            mediaPlayer.setOnPreparedListener { ready ->
                if (player !== ready) return@setOnPreparedListener
                prepared = true
                val duration = ready.duration.coerceAtLeast(0)
                trim = trim?.clampedTo(duration)
                mutableState.value = PlayerState(
                    loaded = true,
                    durationMs = duration,
                    skipSilence = skipSilence,
                    hasSilence = silences.isNotEmpty(),
                    waveform = mutableState.value.waveform,
                    quality = mutableState.value.quality,
                    trim = trim
                )
            }
            mediaPlayer.setOnCompletionListener {
                finished = true
                stopTicker()
                mutableState.update { it.copy(playing = false, positionMs = it.durationMs) }
            }
            mediaPlayer.setOnErrorListener { _, _, _ ->
                fail("This recording could not be played. Reload the secure audio link and try again.")
                true
            }
            player = mediaPlayer
            loadedPath = identity
            mediaPlayer.prepareAsync()
        } catch (error: Exception) {
            mediaPlayer.release()
            player = null
            loadedPath = null
            mutableState.value = PlayerState(error = "This recording could not be played.")
        }
    }

    fun toggle() {
        val active = player ?: return
        if (!prepared) return
        try {
            if (active.isPlaying) {
                active.pause()
                stopTicker()
                mutableState.update { it.copy(playing = false) }
            } else {
                if (finished) {
                    active.seekTo(trim?.startMs ?: 0)
                    finished = false
                } else {
                    val current = active.currentPosition
                    val resume = if (TrimPlayback.pastEnd(trim, current)) trim!!.startMs else TrimPlayback.enforceStart(trim, current)
                    if (resume != current) active.seekTo(resume)
                }
                active.start()
                startTicker()
                mutableState.update { it.copy(playing = true) }
            }
        } catch (_: IllegalStateException) {
            fail("This recording could not be played.")
        }
    }

    /** Jumps to [positionMs] without changing whether audio is playing. */
    fun seekTo(positionMs: Int) {
        val active = player ?: return
        if (!prepared) return
        try {
            val duration = mutableState.value.durationMs.coerceAtLeast(0)
            val window = trim
            val target = if (window != null) {
                positionMs.coerceIn(window.startMs, (window.endMs - 1).coerceAtLeast(window.startMs))
            } else {
                positionMs.coerceIn(0, duration)
            }
            active.seekTo(target)
            finished = false
            mutableState.update { it.copy(positionMs = target) }
        } catch (_: IllegalStateException) {
            fail("This recording could not be played.")
        }
    }

    /** Changes playback speed without changing the current play/pause state. */
    fun setSpeed(speed: Float) {
        require(speed in SUPPORTED_SPEEDS) { "Unsupported playback speed." }
        val active = player ?: return
        if (!prepared) return
        try {
            active.playbackParams = active.playbackParams.setSpeed(speed)
            mutableState.update { it.copy(speed = speed) }
        } catch (_: IllegalStateException) {
            fail("Playback speed could not be changed.")
        }
    }

    /** Supplies the analysed waveform and silences (call once per loaded recording). */
    fun setAnalysis(analysis: AudioAnalysis) {
        silences = analysis.silences
        mutableState.update {
            it.copy(
                waveform = analysis.peaks,
                hasSilence = silences.isNotEmpty(),
                quality = analysis.quality
            )
        }
    }

    /** Turns silence skipping on or off; takes effect on the next position tick. */
    fun setSkipSilence(enabled: Boolean) {
        skipSilence = enabled
        mutableState.update { it.copy(skipSilence = enabled) }
        if (enabled && mutableState.value.playing) startTicker() // switch to the faster polling rate
    }

    /** Sets or clears ([null]) the non-destructive trim window. A position outside it is moved inside. */
    fun setTrim(spec: TrimSpec?) {
        val clamped = spec?.clampedTo(mutableState.value.durationMs.takeIf { it > 0 } ?: Int.MAX_VALUE)
        trim = clamped?.takeUnless { mutableState.value.durationMs > 0 && it.isFull(mutableState.value.durationMs) }
        mutableState.update { it.copy(trim = trim) }
        val active = player
        if (active != null && prepared) {
            try {
                val current = active.currentPosition
                val window = trim
                if (window != null && (current < window.startMs || current >= window.endMs)) seekTo(window.startMs)
            } catch (_: IllegalStateException) {
            }
        }
    }

    /** Starts playing at the moment a transcript line begins (see [Playback.seekTargetMs]). */
    fun playFrom(startSeconds: Double) {
        if (!prepared) return
        seekTo(Playback.seekTargetMs(startSeconds, mutableState.value.durationMs))
        if (!mutableState.value.playing) toggle()
    }

    fun pause() {
        val active = player ?: return
        if (!prepared) return
        try {
            if (active.isPlaying) active.pause()
        } catch (_: IllegalStateException) {
        }
        stopTicker()
        mutableState.update { it.copy(playing = false) }
    }

    fun release() {
        stopTicker()
        player?.let {
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
        player = null
        loadedPath = null
        prepared = false
        finished = false
        silences = emptyList()
        trim = null
        mutableState.value = PlayerState(skipSilence = skipSilence)
    }

    private fun fail(message: String) {
        stopTicker()
        mutableState.update { it.copy(playing = false, error = message) }
    }

    private fun startTicker() {
        stopTicker()
        ticker = scope.launch {
            while (isActive) {
                val active = player
                if (active != null && prepared) {
                    try {
                        var position = active.currentPosition
                        if (TrimPlayback.pastEnd(trim, position)) {
                            active.pause()
                            finished = true
                            stopTicker()
                            mutableState.update { it.copy(playing = false, positionMs = trim?.endMs ?: position) }
                            return@launch
                        }
                        if (skipSilence) {
                            SilenceMap.skipTarget(silences, position)?.let { target ->
                                active.seekTo(target)
                                position = target
                            }
                        }
                        mutableState.update { it.copy(positionMs = position) }
                    } catch (_: IllegalStateException) {
                        return@launch
                    }
                }
                delay(if (skipSilence) SKIP_POLL_MS else POSITION_POLL_MS)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private companion object {
        const val POSITION_POLL_MS = 250L
        const val SKIP_POLL_MS = 100L
        val SUPPORTED_SPEEDS = setOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    }
}
