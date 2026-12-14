package io.github.venompool888.fluidcapsule.integration

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

class DownloadEtaEstimator(
    private val alpha: Double = DEFAULT_ALPHA,
    private val minSampleDeltaMillis: Long = MIN_SAMPLE_DELTA_MILLIS,
    private val minProgressDelta: Float = MIN_PROGRESS_DELTA,
    private val stallTimeoutMillis: Long = STALL_TIMEOUT_MILLIS,
    private val maxEtaSeconds: Long = MAX_ETA_SECONDS,
) {
    private data class State(
        var lastFraction: Float,
        var lastAdvanceMillis: Long,
        var emaRatePerSec: Double? = null,
        var sampleCount: Int = 0,
        var lastEtaSeconds: Long? = null,
    )

    private val states = ConcurrentHashMap<String, State>()

    fun update(
        key: String,
        fraction: Float?,
        explicitEtaSeconds: Long?,
        nowMillis: Long,
    ): Long? {
        if (fraction == null) {
            val state = states[key]
            if (explicitEtaSeconds != null) {
                val clamped = explicitEtaSeconds.coerceIn(0L, maxEtaSeconds)
                if (state != null) {
                    state.lastEtaSeconds = clamped
                    state.lastAdvanceMillis = nowMillis
                }
                return clamped
            }
            if (state != null && nowMillis - state.lastAdvanceMillis <= stallTimeoutMillis) {
                return state.lastEtaSeconds
            }
            return null
        }

        val clampedFraction = fraction.coerceIn(0f, 1f)
        if (clampedFraction >= NEAR_COMPLETE_FRACTION) {
            val state = states[key]
            if (state != null) {
                state.lastFraction = clampedFraction
                state.lastAdvanceMillis = nowMillis
                state.lastEtaSeconds = 0L
            } else {
                states[key] = State(
                    lastFraction = clampedFraction,
                    lastAdvanceMillis = nowMillis,
                    lastEtaSeconds = 0L,
                )
            }
            return 0L
        }

        val state = states[key]
        if (state == null) {
            val initialEta = explicitEtaSeconds?.takeIf { it in 0L..maxEtaSeconds }
            states[key] = State(
                lastFraction = clampedFraction,
                lastAdvanceMillis = nowMillis,
                lastEtaSeconds = initialEta,
            )
            return initialEta
        }

        // Reset baseline if progress jumped backward (e.g. retry or next item in queue).
        if (clampedFraction < state.lastFraction - BACKWARD_RESET_TOLERANCE) {
            val initialEta = explicitEtaSeconds?.takeIf { it in 0L..maxEtaSeconds }
            state.lastFraction = clampedFraction
            state.lastAdvanceMillis = nowMillis
            state.emaRatePerSec = null
            state.sampleCount = 0
            state.lastEtaSeconds = initialEta
            return initialEta
        }

        val dtMillis = nowMillis - state.lastAdvanceMillis
        val deltaFraction = clampedFraction - state.lastFraction

        if (dtMillis >= minSampleDeltaMillis && deltaFraction >= minProgressDelta) {
            val instRate = deltaFraction.toDouble() / (dtMillis.toDouble() / 1000.0)
            val prevRate = state.emaRatePerSec
            val nextRate = if (prevRate == null) {
                instRate
            } else {
                alpha * instRate + (1.0 - alpha) * prevRate
            }
            state.emaRatePerSec = nextRate
            state.sampleCount += 1
            state.lastFraction = clampedFraction
            state.lastAdvanceMillis = nowMillis

            val computedEta = if (explicitEtaSeconds != null) {
                explicitEtaSeconds.coerceIn(0L, maxEtaSeconds)
            } else if (nextRate > MIN_RATE_PER_SEC && state.sampleCount >= 1) {
                val rawSeconds = ((1.0 - clampedFraction.toDouble()) / nextRate).roundToLong()
                if (rawSeconds in 0L..maxEtaSeconds) rawSeconds else null
            } else {
                null
            }
            state.lastEtaSeconds = computedEta
            return computedEta
        }

        if (explicitEtaSeconds != null) {
            val clamped = explicitEtaSeconds.coerceIn(0L, maxEtaSeconds)
            state.lastEtaSeconds = clamped
            state.lastAdvanceMillis = nowMillis
            return clamped
        }

        if (dtMillis > stallTimeoutMillis) {
            state.lastEtaSeconds = null
            return null
        }

        return state.lastEtaSeconds
    }

    fun clear(key: String) {
        states.remove(key)
    }

    companion object {
        const val DEFAULT_ALPHA = 0.30
        const val MIN_SAMPLE_DELTA_MILLIS = 250L
        const val MIN_PROGRESS_DELTA = 0.002f
        const val STALL_TIMEOUT_MILLIS = 12_000L
        const val MAX_ETA_SECONDS = 99L * 3600L
        private const val NEAR_COMPLETE_FRACTION = 0.999f
        private const val BACKWARD_RESET_TOLERANCE = 0.02f
        private const val MIN_RATE_PER_SEC = 1e-7
    }
}
