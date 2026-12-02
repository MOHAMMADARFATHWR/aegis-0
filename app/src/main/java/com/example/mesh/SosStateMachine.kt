package com.example.mesh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SosPayload(
    val nodeIdHex: String,
    val timestampMs: Long,
    val lat: Double?,
    val lon: Double?,
    val accuracyMeters: Float?,
    val fixAgeSeconds: Long?,
    val batteryPct: Int,
    val note: String,
    val priorityFlag: Boolean = true,
) {
    fun formatWireText(): String {
        val cleanNote = note.trim().take(140).ifBlank { "EMERGENCY SOS" }
        val locStr = if (lat != null && lon != null) {
            "POS %.5f,%.5f (±%.0fm age %ds)".format(
                java.util.Locale.US,
                lat,
                lon,
                accuracyMeters ?: 0f,
                fixAgeSeconds ?: 0L,
            )
        } else {
            "POS NO_FIX"
        }
        return "[SOS] $cleanNote | $locStr | BAT $batteryPct% | ID ${nodeIdHex.takeLast(4)}"
    }
}

sealed interface SosState {
    data object Idle : SosState
    data class BlockedRfSilent(val reason: String) : SosState
    data class Armed(val note: String) : SosState
    data class Countdown(
        val secondsRemaining: Int,
        val totalSeconds: Int,
        val note: String,
    ) : SosState

    data class Broadcasting(
        val attempt: Int,
        val payload: SosPayload,
        val peersReached: Int,
    ) : SosState

    data class Acked(
        val ackedByPeerIds: Set<String>,
        val payload: SosPayload,
    ) : SosState

    data class Retrying(
        val attempt: Int,
        val nextRetryInSec: Int,
        val payload: SosPayload,
    ) : SosState

    data object Stopped : SosState
}

/**
 * §7.6 SOS Beacon State Machine:
 * Idle -> Armed -> Countdown(5s cancellable) -> Broadcasting -> Acked / Retrying(exp backoff capped 60s) -> Stopped
 * Blocked deterministically whenever RF-Silent is ON.
 */
class SosStateMachine(
    private val scope: CoroutineScope,
    private val isRfSilentProvider: () -> Boolean,
    private val payloadFactory: (note: String) -> SosPayload,
    private val onTransmitSos: suspend (SosPayload) -> Int,
    private val onHapticTick: (secondsLeft: Int) -> Unit = {},
    private val stepDelayMs: Long = 1_000L,
    private val countdownSeconds: Int = 5,
) {
    private val _state = MutableStateFlow<SosState>(SosState.Idle)
    val state: StateFlow<SosState> = _state.asStateFlow()

    private var activeJob: Job? = null

    fun armAndStartCountdown(note: String = "Need assistance"): Boolean {
        if (isRfSilentProvider()) {
            _state.value = SosState.BlockedRfSilent(
                "RF-Silent mode is ON. Hold RF-SILENT for 0.8s to re-enable radio before SOS broadcast.",
            )
            return false
        }
        val cleanNote = note.trim().take(140)
        activeJob?.cancel()
        _state.value = SosState.Armed(cleanNote)

        activeJob = scope.launch {
            for (sec in countdownSeconds downTo 1) {
                if (isRfSilentProvider()) {
                    _state.value = SosState.BlockedRfSilent("Cancelled: RF-Silent activated during countdown.")
                    return@launch
                }
                _state.value = SosState.Countdown(
                    secondsRemaining = sec,
                    totalSeconds = countdownSeconds,
                    note = cleanNote,
                )
                onHapticTick(sec)
                delay(stepDelayMs)
            }

            if (isRfSilentProvider()) {
                _state.value = SosState.BlockedRfSilent("Cancelled: RF-Silent activated before transmit.")
                return@launch
            }

            val payload = payloadFactory(cleanNote)
            var attempt = 1
            while (isActive) {
                if (isRfSilentProvider()) {
                    _state.value = SosState.BlockedRfSilent("Broadcast halted: RF-Silent activated.")
                    return@launch
                }
                val peersReached = runCatching { onTransmitSos(payload) }.getOrDefault(0)
                _state.value = SosState.Broadcasting(
                    attempt = attempt,
                    payload = payload,
                    peersReached = peersReached,
                )

                val backoffSec = backoffSecondsForAttempt(attempt)
                for (rem in backoffSec downTo 1) {
                    delay(stepDelayMs)
                    if (!isActive || _state.value is SosState.Acked || _state.value is SosState.Stopped) {
                        return@launch
                    }
                    _state.value = SosState.Retrying(
                        attempt = attempt,
                        nextRetryInSec = rem,
                        payload = payload,
                    )
                }
                attempt++
            }
        }
        return true
    }

    fun onAckReceived(peerId: String) {
        val current = _state.value
        val payload = when (current) {
            is SosState.Broadcasting -> current.payload
            is SosState.Retrying -> current.payload
            is SosState.Acked -> current.payload
            else -> return
        }
        val prevPeers = (current as? SosState.Acked)?.ackedByPeerIds.orEmpty()
        _state.value = SosState.Acked(ackedByPeerIds = prevPeers + peerId, payload = payload)
        activeJob?.cancel()
    }

    fun cancelOrStop() {
        activeJob?.cancel()
        activeJob = null
        _state.value = SosState.Stopped
    }

    fun resetToIdle() {
        activeJob?.cancel()
        activeJob = null
        _state.value = SosState.Idle
    }

    fun onRfSilentEnabled() {
        val curr = _state.value
        if (curr is SosState.Armed || curr is SosState.Countdown || curr is SosState.Broadcasting || curr is SosState.Retrying) {
            activeJob?.cancel()
            activeJob = null
            _state.value = SosState.BlockedRfSilent("SOS halted because RF-Silent was enabled.")
        }
    }

    companion object {
        fun backoffSecondsForAttempt(attempt: Int): Int {
            return when {
                attempt <= 1 -> 10
                attempt == 2 -> 20
                attempt == 3 -> 40
                else -> 60
            }
        }
    }
}
