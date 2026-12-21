package com.orbiteq.app.service

import android.media.audiofx.Visualizer
import kotlin.math.abs

/** About 20 ms of music as unsigned 8-bit samples. */
class WaveCapture(
    /** Reused by the next capture. */
    val pcm: ByteArray,
    /** The samples keep the level of the music; otherwise the platform scaled them up. */
    val asPlayed: Boolean,
)

class VisualizerController {

    private var visualizer: Visualizer? = null
    private var waveBuffer: ByteArray = ByteArray(DEFAULT_CAPTURE_SIZE)
    private val peakRms = Visualizer.MeasurementPeakRms()
    private var measurementEnabled = false
    private val scaling = CaptureScaling()
    /** What the platform was last told; it starts out scaling. */
    private var activeAsPlayed = false
    private var scalingChangedMs = LONG_AGO
    private var canChangeScaling = true

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var activeSessionId: Int = 0
        private set

    @Volatile
    var sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ
        private set

    @Synchronized
    fun start(sessionId: Int): Boolean {
        stop()
        val requested = sessionId.coerceAtLeast(0)
        return startInternal(requested) || (requested > 0 && startInternal(0))
    }

    /** The latest block of music, or null if there is none. */
    @Synchronized
    fun captureWaveform(nowMs: Long): WaveCapture? {
        val current = visualizer ?: return null
        if (!isRunning) return null
        return try {
            // Captures lie in the past by the latency of the output, so for a moment they are still scaled the old way.
            val settled = nowMs - scalingChangedMs >= SCALING_SETTLE_MS
            val status = current.getWaveForm(waveBuffer)
            if (status != Visualizer.SUCCESS) {
                if (status == Visualizer.ERROR_DEAD_OBJECT || status == Visualizer.ERROR_NO_INIT) stop()
                return null
            }
            val asPlayed = activeAsPlayed && settled
            if (settled) {
                if (activeAsPlayed) {
                    scaling.onPeak(waveBuffer.maxOf { abs((it.toInt() and 0xFF) - 128) }, nowMs)
                } else {
                    val measured = measurementEnabled && current.getMeasurementPeakRms(peakRms) == Visualizer.SUCCESS
                    scaling.onScaled(if (measured) peakRms.mPeak / 100f else Float.NaN, nowMs)
                }
                if (applyScaling(current)) scalingChangedMs = nowMs
            }
            WaveCapture(waveBuffer, asPlayed)
        } catch (_: RuntimeException) {
            stop()
            null
        }
    }

    /** Returns whether the platform now scales differently. */
    private fun applyScaling(target: Visualizer): Boolean {
        if (!canChangeScaling || activeAsPlayed == scaling.asPlayed) return false
        val mode = if (scaling.asPlayed) Visualizer.SCALING_MODE_AS_PLAYED else Visualizer.SCALING_MODE_NORMALIZED
        val accepted = try {
            target.setScalingMode(mode) == Visualizer.SUCCESS
        } catch (_: RuntimeException) {
            false
        }
        if (accepted) activeAsPlayed = scaling.asPlayed else canChangeScaling = false
        return accepted
    }

    /** RMS loudness in dBFS from the latest block, or NaN if unavailable or below -90 dB. */
    @Synchronized
    fun captureLoudnessDb(): Float {
        val current = visualizer ?: return Float.NaN
        if (!isRunning || !measurementEnabled) return Float.NaN
        return try {
            if (current.getMeasurementPeakRms(peakRms) != Visualizer.SUCCESS) return Float.NaN
            val db = peakRms.mRms / 100f
            if (db < MIN_LOUDNESS_DB) Float.NaN else db
        } catch (_: RuntimeException) {
            Float.NaN
        }
    }

    @Synchronized
    fun stop() {
        val existing = visualizer
        visualizer = null
        isRunning = false
        measurementEnabled = false
        activeSessionId = 0
        if (existing != null) {
            try {
                existing.enabled = false
            } catch (_: RuntimeException) {
            }
            try {
                existing.release()
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun startInternal(sessionId: Int): Boolean {
        var created: Visualizer? = null
        return try {
            created = Visualizer(sessionId)
            val captureSize = chooseCaptureSize()
            created.captureSize = captureSize
            scaling.reset()
            activeAsPlayed = false
            canChangeScaling = true
            scalingChangedMs = LONG_AGO
            applyScaling(created)
            val peakRmsEnabled = try {
                created.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS) == Visualizer.SUCCESS
            } catch (_: RuntimeException) {
                false
            }
            val enableStatus = created.setEnabled(true)
            if (enableStatus != Visualizer.SUCCESS) {
                created.release()
                return false
            }

            val reportedRate = try {
                val raw = created.samplingRate
                val hz = if (raw > 1_000_000) raw / 1000 else raw
                if (hz in 8000..192000) hz else DEFAULT_SAMPLE_RATE_HZ
            } catch (_: RuntimeException) {
                DEFAULT_SAMPLE_RATE_HZ
            }

            waveBuffer = ByteArray(captureSize)
            visualizer = created
            measurementEnabled = peakRmsEnabled
            activeSessionId = sessionId
            sampleRateHz = reportedRate
            isRunning = true
            true
        } catch (_: SecurityException) {
            safeRelease(created)
            false
        } catch (_: UnsupportedOperationException) {
            safeRelease(created)
            false
        } catch (_: RuntimeException) {
            safeRelease(created)
            false
        }
    }

    private fun chooseCaptureSize(): Int {
        return try {
            val range = Visualizer.getCaptureSizeRange()
            val minSize = range.getOrElse(0) { 128 }.coerceAtLeast(128)
            val maxSize = range.getOrElse(1) { DEFAULT_CAPTURE_SIZE }.coerceAtLeast(minSize)
            var candidate = DEFAULT_CAPTURE_SIZE.coerceIn(minSize, maxSize)
            // Visualizer capture size must be a power of 2.
            var pow2 = Integer.highestOneBit(candidate)
            if (pow2 < minSize) {
                pow2 = minSize
            }
            pow2
        } catch (_: RuntimeException) {
            DEFAULT_CAPTURE_SIZE
        }
    }

    private fun safeRelease(instance: Visualizer?) {
        if (instance == null) return
        try {
            instance.enabled = false
        } catch (_: RuntimeException) {
        }
        try {
            instance.release()
        } catch (_: RuntimeException) {
        }
    }

    private companion object {
        const val DEFAULT_CAPTURE_SIZE = 1024
        const val DEFAULT_SAMPLE_RATE_HZ = 48000
        const val MIN_LOUDNESS_DB = -90f
        /** Longer than the latency of Bluetooth outputs. */
        const val SCALING_SETTLE_MS = 500L
        const val LONG_AGO = -SCALING_SETTLE_MS
    }
}
