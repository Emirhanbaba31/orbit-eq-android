package com.orbiteq.app.service

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.Immutable
import com.orbiteq.app.dsp.AudioTestMode
import com.orbiteq.app.dsp.AudioTestSynthesizer
import com.orbiteq.app.dsp.AudioTestWaveforms
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
data class HeadphoneTestState(
    val isPlaying: Boolean = false,
    val activeMode: AudioTestMode = AudioTestMode.STEREO_TONE,
    val fixedFreqHz: Float = 440f,
    val liveFreqHz: Float = 440f,
    val sweepProgress: Float = 0f,
)

internal class PlaybackSessionCoordinator {

    data class SessionHandle(
        val id: Long,
        val active: AtomicBoolean,
    )

    private var activeToken: AtomicBoolean? = null

    @Volatile
    var activeSessionId: Long = 0L
        private set

    private var nextSessionId: Long = 0L

    @Synchronized
    fun beginSession(): SessionHandle {
        activeToken?.set(false)
        val token = AtomicBoolean(true)
        val id = ++nextSessionId
        activeToken = token
        activeSessionId = id
        return SessionHandle(id = id, active = token)
    }

    @Synchronized
    fun cancelCurrent() {
        activeToken?.set(false)
        activeToken = null
        activeSessionId = 0L
    }

    @Synchronized
    fun finishSession(handle: SessionHandle): Boolean {
        handle.active.set(false)
        if (activeSessionId == handle.id) {
            activeToken = null
            activeSessionId = 0L
            return true
        }
        return false
    }

    fun isCurrent(handle: SessionHandle): Boolean =
        activeSessionId == handle.id && handle.active.get()

    fun hasActiveSession(): Boolean = activeSessionId != 0L
}

/**
 * Click-free real-time 48 kHz PCM AudioTrack player for built-in headphone sound checks,
 * L/R balance verification, bass rattle sweeps, and full-range resonance detection.
 */
class HeadphoneAudioTestPlayer {

    private val _state = MutableStateFlow(HeadphoneTestState())
    val state: StateFlow<HeadphoneTestState> = _state.asStateFlow()

    private val sessionCoordinator = PlaybackSessionCoordinator()
    private var currentHandle: PlaybackSessionCoordinator.SessionHandle? = null
    private var workerThread: Thread? = null

    @Volatile
    private var targetMode: AudioTestMode = AudioTestMode.STEREO_TONE

    @Volatile
    private var targetFixedFreqHz: Float = 440f

    @Volatile
    private var targetGainDb: Float = 0f

    fun setGainDb(gainDb: Float) {
        targetGainDb = if (gainDb.isFinite()) gainDb.coerceIn(-48f, 0f) else 0f
    }

    @Synchronized
    fun start(
        mode: AudioTestMode,
        fixedFreqHz: Float = targetFixedFreqHz,
        gainDb: Float = 0f,
    ) {
        val safeFreq = if (fixedFreqHz.isFinite()) fixedFreqHz.coerceIn(20f, 18000f) else 440f
        val safeGain = if (gainDb.isFinite()) gainDb.coerceIn(-48f, 0f) else 0f
        targetMode = mode
        targetFixedFreqHz = safeFreq
        targetGainDb = safeGain

        val existingHandle = currentHandle
        if (existingHandle != null &&
            sessionCoordinator.isCurrent(existingHandle) &&
            workerThread?.isAlive == true
        ) {
            _state.value = _state.value.copy(
                isPlaying = true,
                activeMode = mode,
                fixedFreqHz = safeFreq,
            )
            return
        }

        val handle = sessionCoordinator.beginSession()
        currentHandle = handle
        _state.value = HeadphoneTestState(
            isPlaying = true,
            activeMode = mode,
            fixedFreqHz = safeFreq,
            liveFreqHz = safeFreq,
            sweepProgress = 0f,
        )

        val thread = Thread({
            runPlaybackLoop(handle)
        }, "OrbitAudioTestThread-${handle.id}").apply {
            isDaemon = true
            start()
        }
        workerThread = thread
    }

    @Synchronized
    fun stop() {
        // Non-blocking: signal cancellation via per-session token and let the worker drain its fade-out.
        sessionCoordinator.cancelCurrent()
        currentHandle = null
        workerThread = null
        _state.value = _state.value.copy(
            isPlaying = false,
            sweepProgress = 0f,
        )
    }

    private fun runPlaybackLoop(session: PlaybackSessionCoordinator.SessionHandle) {
        val sampleRate = AudioTestWaveforms.DEFAULT_SAMPLE_RATE_HZ
        val minBufBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(BLOCK_FRAMES * 4)

        var track: AudioTrack? = null
        var totalFramesWritten = 0L
        var wroteFadeOut = false
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBufBytes, BLOCK_FRAMES * 8))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                return
            }

            val synth = AudioTestSynthesizer(sampleRateHz = sampleRate)
            val buffer = ShortArray(BLOCK_FRAMES * 2)
            var lastMode = targetMode
            track.play()

            while (session.active.get()) {
                val modeNow = targetMode
                val freqNow = targetFixedFreqHz
                if (modeNow != lastMode) {
                    synth.reset()
                    lastMode = modeNow
                }
                synth.renderStereoBlock(
                    outInterleaved = buffer,
                    mode = modeNow,
                    fixedFreqHz = freqNow,
                    fadeOut = false,
                    gainDb = targetGainDb,
                )
                if (sessionCoordinator.isCurrent(session)) {
                    _state.value = HeadphoneTestState(
                        isPlaying = true,
                        activeMode = modeNow,
                        fixedFreqHz = freqNow,
                        liveFreqHz = synth.currentFrequencyHz,
                        sweepProgress = synth.sweepProgress,
                    )
                }
                val written = track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
                totalFramesWritten += written / 2L
            }

            // Graceful 20 ms fade-out block to eliminate stop clicks, drained via stop() below.
            synth.renderStereoBlock(
                outInterleaved = buffer,
                mode = lastMode,
                fixedFreqHz = targetFixedFreqHz,
                fadeOut = true,
                gainDb = targetGainDb,
            )
            try {
                val written = track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                if (written > 0) {
                    totalFramesWritten += written / 2L
                    wroteFadeOut = true
                }
            } catch (_: RuntimeException) {
            }

            if (wroteFadeOut) {
                try {
                    track.stop()
                    val deadlineNs = System.nanoTime() + DRAIN_TIMEOUT_MS * 1_000_000L
                    while (System.nanoTime() < deadlineNs && !sessionCoordinator.hasActiveSession()) {
                        val head = track.playbackHeadPosition.toLong() and 0xFFFF_FFFFL
                        if (head >= totalFramesWritten) break
                        Thread.sleep(5L)
                    }
                } catch (_: RuntimeException) {
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        } catch (_: RuntimeException) {
        } finally {
            val wasOwner = sessionCoordinator.finishSession(session)
            try {
                track?.release()
            } catch (_: RuntimeException) {
            }
            if (wasOwner) {
                _state.value = _state.value.copy(isPlaying = false, sweepProgress = 0f)
            }
        }
    }

    private companion object {
        // ~20 ms per stereo PCM block at 48 kHz
        const val BLOCK_FRAMES = 960
        const val DRAIN_TIMEOUT_MS = 250L
    }
}
