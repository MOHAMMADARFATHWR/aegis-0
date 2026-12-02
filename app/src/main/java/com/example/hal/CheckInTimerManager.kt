package com.example.hal

import com.example.data.ShellPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface CheckInTimerState {
    data object Inactive : CheckInTimerState
    data class Armed(
        val remainingSeconds: Long,
        val intervalMinutes: Int,
        val deadlineEpochMs: Long,
    ) : CheckInTimerState

    data class GraceAlarm(
        val graceSecondsLeft: Int,
    ) : CheckInTimerState

    data object EscalatedToSos : CheckInTimerState
    data class EscalationBlockedRfSilent(val reason: String) : CheckInTimerState
}

/**
 * Dead-Man's Switch Check-In Timer (§6.9):
 * Persists deadline across process death via ShellPreferences.
 * If timer expires without "I'm OK" confirmation, triggers a 15-second cancellable grace alarm
 * before auto-arming an SOS beacon (still gated by RF-Silent).
 */
class CheckInTimerManager(
    private val scope: CoroutineScope,
    private val prefs: ShellPreferences,
    private val isRfSilentProvider: () -> Boolean,
    private val onHapticAlarm: () -> Unit,
    private val onEscalateToSos: () -> Unit,
    private val tickDelayMs: Long = 1_000L,
    private val graceSeconds: Int = 15,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow<CheckInTimerState>(CheckInTimerState.Inactive)
    val state: StateFlow<CheckInTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun restoreIfPersisted() {
        val savedDeadline = prefs.getCheckInDeadlineMs() ?: return
        val intervalMin = prefs.getCheckInIntervalMinutes()
        runLoop(savedDeadline, intervalMin)
    }

    fun startOrReset(intervalMinutes: Int = prefs.getCheckInIntervalMinutes()) {
        val clamped = intervalMinutes.coerceIn(1, 720)
        prefs.setCheckInIntervalMinutes(clamped)
        val deadline = nowProvider() + clamped * 60_000L
        prefs.setCheckInDeadlineMs(deadline)
        runLoop(deadline, clamped)
    }

    fun confirmOkAndDisarm() {
        timerJob?.cancel()
        timerJob = null
        prefs.setCheckInDeadlineMs(null)
        _state.value = CheckInTimerState.Inactive
    }

    private fun runLoop(deadlineMs: Long, intervalMin: Int) {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                val remMs = deadlineMs - nowProvider()
                if (remMs <= 0L) break
                _state.value = CheckInTimerState.Armed(
                    remainingSeconds = (remMs / 1000L).coerceAtLeast(1L),
                    intervalMinutes = intervalMin,
                    deadlineEpochMs = deadlineMs,
                )
                delay(tickDelayMs)
            }

            // Grace cancel window with haptic alarm before SOS escalation
            for (sec in graceSeconds downTo 1) {
                if (!isActive) return@launch
                _state.value = CheckInTimerState.GraceAlarm(graceSecondsLeft = sec)
                onHapticAlarm()
                delay(tickDelayMs)
            }

            prefs.setCheckInDeadlineMs(null)
            if (isRfSilentProvider()) {
                _state.value = CheckInTimerState.EscalationBlockedRfSilent(
                    "Check-in expired, but SOS transmit is blocked while RF-Silent is ON.",
                )
            } else {
                _state.value = CheckInTimerState.EscalatedToSos
                onEscalateToSos()
            }
        }
    }
}
