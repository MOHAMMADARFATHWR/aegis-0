package com.example.mesh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SosStateMachineTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testPayload(note: String) = SosPayload(
        nodeIdHex = "0102030405060708",
        timestampMs = 1_764_672_000_000L,
        lat = 12.9716,
        lon = 77.5946,
        accuracyMeters = 5f,
        fixAgeSeconds = 2L,
        batteryPct = 42,
        note = note,
    )

    @Test
    fun `SOS arming is blocked when RF-Silent is ON`() = runTest(testDispatcher) {
        var transmitCount = 0
        val sm = SosStateMachine(
            scope = this,
            isRfSilentProvider = { true },
            payloadFactory = ::testPayload,
            onTransmitSos = {
                transmitCount++
                0
            },
            stepDelayMs = 100L,
        )

        val started = sm.armAndStartCountdown("Injured ankle")
        assertFalse(started)
        assertTrue(sm.state.value is SosState.BlockedRfSilent)
        assertEquals(0, transmitCount)
    }

    @Test
    fun `cancelling during 5-second countdown prevents transmit and transitions to Stopped`() = runTest(testDispatcher) {
        var transmitCount = 0
        val hapticTicks = mutableListOf<Int>()
        val sm = SosStateMachine(
            scope = this,
            isRfSilentProvider = { false },
            payloadFactory = ::testPayload,
            onTransmitSos = {
                transmitCount++
                1
            },
            onHapticTick = { hapticTicks.add(it) },
            stepDelayMs = 100L,
            countdownSeconds = 5,
        )

        assertTrue(sm.armAndStartCountdown("Test"))
        runCurrent()
        assertTrue(sm.state.value is SosState.Countdown)
        assertEquals(5, (sm.state.value as SosState.Countdown).secondsRemaining)

        advanceTimeBy(220L)
        runCurrent()
        sm.cancelOrStop()
        advanceUntilIdle()

        assertEquals(SosState.Stopped, sm.state.value)
        assertEquals(0, transmitCount)
        assertTrue(hapticTicks.isNotEmpty())
    }

    @Test
    fun `SOS transmits after countdown enters backoff retry and transitions to Acked on peer ACK`() = runTest(testDispatcher) {
        var transmitCount = 0
        val sm = SosStateMachine(
            scope = this,
            isRfSilentProvider = { false },
            payloadFactory = ::testPayload,
            onTransmitSos = {
                transmitCount++
                2
            },
            stepDelayMs = 100L,
            countdownSeconds = 5,
        )

        assertEquals(10, SosStateMachine.backoffSecondsForAttempt(1))
        assertEquals(20, SosStateMachine.backoffSecondsForAttempt(2))
        assertEquals(40, SosStateMachine.backoffSecondsForAttempt(3))
        assertEquals(60, SosStateMachine.backoffSecondsForAttempt(4))

        sm.armAndStartCountdown("Lost on ridge")
        // Advance through 5 steps of 100ms = 500ms + margin
        advanceTimeBy(550L)
        runCurrent()

        assertEquals(1, transmitCount)
        assertTrue(
            "Expected Broadcasting or Retrying, got ${sm.state.value}",
            sm.state.value is SosState.Broadcasting || sm.state.value is SosState.Retrying,
        )

        sm.onAckReceived("peer_alex_3f")
        assertTrue(sm.state.value is SosState.Acked)
        assertTrue("peer_alex_3f" in (sm.state.value as SosState.Acked).ackedByPeerIds)
    }
}
