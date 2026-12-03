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

/**
 * Click-free real-time 48 kHz PCM AudioTrack player for built-in headphone sound checks,
 * L/R balance verification, bass rattle sweeps, and full-range resonance detection.
 */
class HeadphoneAudioTestPlayer {

    private val _state = MutableStateFlow(HeadphoneTestState())
    val state: StateFlow<HeadphoneTestState> = _state.asStateFlow()

    private val running = AtomicBoolean(false)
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

        if (running.get() && workerThread?.isAlive == true) {
            _state.value = _state.value.copy(
                isPlaying = true,
                activeMode = mode,
                fixedFreqHz = safeFreq,
            )
            return
        }

        stop()
        running.set(true)
        _state.value = HeadphoneTestState(
            isPlaying = true,
            activeMode = mode,
            fixedFreqHz = safeFreq,
            liveFreqHz = safeFreq,
            sweepProgress = 0f,
        )

        val thread = Thread({
            runPlaybackLoop()
        }, "OrbitAudioTestThread").apply {
            isDaemon = true
            start()
        }
        workerThread = thread
    }

    @Synchronized
    fun stop() {
        running.set(false)
        val existing = workerThread
        workerThread = null
        if (existing != null && existing.isAlive) {
            try {
                existing.join(350L)
            } catch (_: InterruptedException) {
            }
        }
        _state.value = _state.value.copy(
            isPlaying = false,
            sweepProgress = 0f,
        )
    }

    private fun runPlaybackLoop() {
        val sampleRate = AudioTestWaveforms.DEFAULT_SAMPLE_RATE_HZ
        val minBufBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(BLOCK_FRAMES * 4)

        var track: AudioTrack? = null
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

            while (running.get()) {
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
                _state.value = HeadphoneTestState(
                    isPlaying = true,
                    activeMode = modeNow,
                    fixedFreqHz = freqNow,
                    liveFreqHz = synth.currentFrequencyHz,
                    sweepProgress = synth.sweepProgress,
                )
                val written = track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
            }

            // Graceful 20 ms fade-out block to eliminate stop clicks
            synth.renderStereoBlock(
                outInterleaved = buffer,
                mode = lastMode,
                fixedFreqHz = targetFixedFreqHz,
                fadeOut = true,
                gainDb = targetGainDb,
            )
            try {
                track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
            } catch (_: RuntimeException) {
            }
        } catch (_: RuntimeException) {
        } finally {
            running.set(false)
            try {
                track?.pause()
            } catch (_: RuntimeException) {
            }
            try {
                track?.flush()
            } catch (_: RuntimeException) {
            }
            try {
                track?.release()
            } catch (_: RuntimeException) {
            }
            _state.value = _state.value.copy(isPlaying = false, sweepProgress = 0f)
        }
    }

    private companion object {
        // ~20 ms per stereo PCM block at 48 kHz
        const val BLOCK_FRAMES = 960
    }
}
