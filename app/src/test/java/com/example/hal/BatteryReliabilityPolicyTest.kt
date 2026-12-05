package com.example.hal

import com.example.agent.DeviceTier
import com.example.ui.state.PowerProfile
import com.google.android.gms.location.Priority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReliabilityPolicyTest {

    @Test
    fun `resolveEffectivePowerProfile adapts to battery level, charging state, system battery saver, and user override`() {
        // 1. Nominal battery (85%, not charging, no battery saver) -> NORMAL
        assertEquals(
            PowerProfile.NORMAL,
            BatteryReliabilityPolicy.resolveEffectivePowerProfile(
                batteryPct = 85,
                isCharging = false,
                isSystemBatterySaver = false,
                userOverride = null,
            ),
        )

        // 2. Low battery (24%, not charging) -> CONSERVE
        assertEquals(
            PowerProfile.CONSERVE,
            BatteryReliabilityPolicy.resolveEffectivePowerProfile(
                batteryPct = 24,
                isCharging = false,
                isSystemBatterySaver = false,
                userOverride = null,
            ),
        )

        // 3. Critical battery (12%) -> SURVIVAL
        assertEquals(
            PowerProfile.SURVIVAL,
            BatteryReliabilityPolicy.resolveEffectivePowerProfile(
                batteryPct = 12,
                isCharging = false,
                isSystemBatterySaver = false,
                userOverride = null,
            ),
        )

        // 4. Android system Battery Saver active at 65% (not charging) -> CONSERVE
        assertEquals(
            PowerProfile.CONSERVE,
            BatteryReliabilityPolicy.resolveEffectivePowerProfile(
                batteryPct = 65,
                isCharging = false,
                isSystemBatterySaver = true,
                userOverride = null,
            ),
        )

        // 5. Explicit user override wins
        assertEquals(
            PowerProfile.SURVIVAL,
            BatteryReliabilityPolicy.resolveEffectivePowerProfile(
                batteryPct = 95,
                isCharging = true,
                isSystemBatterySaver = false,
                userOverride = PowerProfile.SURVIVAL,
            ),
        )
    }

    @Test
    fun `buildAdaptiveGnssConfig scales GPS sampling intervals across Normal, Conserve, Survival, SOS boost, and stationary backoff`() {
        val normal = BatteryReliabilityPolicy.buildAdaptiveGnssConfig(
            powerProfile = PowerProfile.NORMAL,
            isSosActive = false,
            isStationary = false,
        )
        assertEquals(Priority.PRIORITY_HIGH_ACCURACY, normal.priority)
        assertEquals(1_000L, normal.intervalMs)
        assertEquals(1f, normal.minUpdateDistanceMeters, 0.01f)

        val conserve = BatteryReliabilityPolicy.buildAdaptiveGnssConfig(
            powerProfile = PowerProfile.CONSERVE,
            isSosActive = false,
            isStationary = false,
        )
        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, conserve.priority)
        assertEquals(5_000L, conserve.intervalMs)
        assertEquals(2f, conserve.minUpdateDistanceMeters, 0.01f)

        val survival = BatteryReliabilityPolicy.buildAdaptiveGnssConfig(
            powerProfile = PowerProfile.SURVIVAL,
            isSosActive = false,
            isStationary = false,
        )
        assertEquals(Priority.PRIORITY_LOW_POWER, survival.priority)
        assertEquals(30_000L, survival.intervalMs)
        assertEquals(5f, survival.minUpdateDistanceMeters, 0.01f)

        // Emergency SOS in SURVIVAL mode boosts fix frequency from 30s to 5s
        val survivalSosBoost = BatteryReliabilityPolicy.buildAdaptiveGnssConfig(
            powerProfile = PowerProfile.SURVIVAL,
            isSosActive = true,
            isStationary = false,
        )
        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, survivalSosBoost.priority)
        assertEquals(5_000L, survivalSosBoost.intervalMs)
        assertEquals(2f, survivalSosBoost.minUpdateDistanceMeters, 0.01f)

        // Stationary backoff doubles interval and distance threshold when SOS is not active
        val normalStationary = BatteryReliabilityPolicy.buildAdaptiveGnssConfig(
            powerProfile = PowerProfile.NORMAL,
            isSosActive = false,
            isStationary = true,
        )
        assertEquals(2_000L, normalStationary.intervalMs)
        assertEquals(2f, normalStationary.minUpdateDistanceMeters, 0.01f)
    }

    @Test
    fun `BleScanRateLimiter enforces max 4 starts per 30s rolling window to prevent Android OS BLE ban`() {
        val limiter = BleScanRateLimiter(maxScansPerWindow = 4, windowDurationMs = 30_000L)
        val t0 = 1_000_000L

        // First 4 scan starts within 30 seconds are permitted
        val s1 = limiter.tryAcquireScanSlot(t0)
        val s2 = limiter.tryAcquireScanSlot(t0 + 2_000L)
        val s3 = limiter.tryAcquireScanSlot(t0 + 5_000L)
        val s4 = limiter.tryAcquireScanSlot(t0 + 9_000L)
        assertTrue(s1.allowed)
        assertTrue(s2.allowed)
        assertTrue(s3.allowed)
        assertTrue(s4.allowed)
        assertEquals(4, limiter.scansInWindow(t0 + 10_000L))

        // 5th scan start at +10s is blocked before triggering Android's 5-scan OS lock
        val s5Blocked = limiter.tryAcquireScanSlot(t0 + 10_000L)
        assertFalse(s5Blocked.allowed)
        assertEquals(20_000L, s5Blocked.waitMs)
        assertTrue(s5Blocked.reason.contains("BLE scan throttled"))

        // After the oldest scan expires at t0 + 30,001 ms, a new scan slot becomes available
        val s6Allowed = limiter.tryAcquireScanSlot(t0 + 30_001L)
        assertTrue(s6Allowed.allowed)
        assertEquals(4, s6Allowed.scansInRollingWindow)
    }

    @Test
    fun `buildBleDutyCycle adapts scan, rest, and DTN relay windows across battery profiles and SOS boost`() {
        val normal = BatteryReliabilityPolicy.buildBleDutyCycle(PowerProfile.NORMAL, isSosActive = false)
        assertEquals(12_000L, normal.scanWindowMs)
        assertEquals(18_000L, normal.restWindowMs)
        assertEquals(2_000L, normal.relayTickIntervalMs)

        val conserve = BatteryReliabilityPolicy.buildBleDutyCycle(PowerProfile.CONSERVE, isSosActive = false)
        assertEquals(8_000L, conserve.scanWindowMs)
        assertEquals(22_000L, conserve.restWindowMs)
        assertEquals(5_000L, conserve.relayTickIntervalMs)

        val survival = BatteryReliabilityPolicy.buildBleDutyCycle(PowerProfile.SURVIVAL, isSosActive = false)
        assertEquals(5_000L, survival.scanWindowMs)
        assertEquals(55_000L, survival.restWindowMs)
        assertEquals(10_000L, survival.relayTickIntervalMs)

        val sosBoost = BatteryReliabilityPolicy.buildBleDutyCycle(PowerProfile.SURVIVAL, isSosActive = true)
        assertEquals(15_000L, sosBoost.scanWindowMs)
        assertEquals(5_000L, sosBoost.restWindowMs)
        assertEquals(1_500L, sosBoost.relayTickIntervalMs)
    }

    @Test
    fun `evaluateDeviceCompatibility verifies low-range, mid-range, and flagship Android device matrices`() {
        // 1. Low-range Android device (3 GB / 4 GB RAM, API 29, de-Googled AOSP, missing barometer/compass/telephony)
        val lowRangeAudit = BatteryReliabilityPolicy.evaluateDeviceCompatibility(
            totalRamMb = 3_800L,
            availableRamMb = 1_200L,
            sdkInt = 29,
            powerProfile = PowerProfile.CONSERVE,
            isSosActive = false,
            hasPlayServices = false,
            hasBarometer = false,
            hasCompass = false,
            hasTelephony = false,
            hasBluetoothLe = true,
            hasConnectedDevicePerms = true,
        )
        assertEquals(DeviceTier.TIER_C_SUB_6GB, lowRangeAudit.deviceTier)
        assertTrue(lowRangeAudit.isLowRamDevice)
        assertTrue(lowRangeAudit.deGoogledFallbackReady)
        assertTrue(lowRangeAudit.deviceClassLabel.contains("Low-Range Tier C"))
        assertTrue(lowRangeAudit.missingSensorFallbacks.any { it.contains("De-Googled AOSP") })
        assertTrue(lowRangeAudit.missingSensorFallbacks.any { it.contains("No Barometer") })
        assertTrue(lowRangeAudit.missingSensorFallbacks.any { it.contains("No Magnetometer") })
        assertTrue(lowRangeAudit.missingSensorFallbacks.any { it.contains("No Cellular Radio") })
        assertTrue(lowRangeAudit.missingSensorFallbacks.any { it.contains("Low-RAM Guard (<6 GB)") })

        // 2. Mid-range Android device (6 GB RAM, API 33)
        val midRangeAudit = BatteryReliabilityPolicy.evaluateDeviceCompatibility(
            totalRamMb = 6_144L,
            availableRamMb = 2_800L,
            sdkInt = 33,
            powerProfile = PowerProfile.NORMAL,
            isSosActive = false,
            hasPlayServices = true,
            hasBarometer = false,
            hasCompass = true,
            hasTelephony = true,
            hasBluetoothLe = true,
            hasConnectedDevicePerms = true,
        )
        assertEquals(DeviceTier.TIER_B_6GB, midRangeAudit.deviceTier)
        assertFalse(midRangeAudit.isLowRamDevice)
        assertTrue(midRangeAudit.deviceClassLabel.contains("Mid-Range Tier B"))
        assertTrue(midRangeAudit.deviceClassLabel.contains("Gemma E2B"))

        // 3. Flagship Android device (12 GB RAM, API 35)
        val flagshipAudit = BatteryReliabilityPolicy.evaluateDeviceCompatibility(
            totalRamMb = 12_288L,
            availableRamMb = 6_900L,
            sdkInt = 35,
            powerProfile = PowerProfile.NORMAL,
            isSosActive = false,
            hasPlayServices = true,
            hasBarometer = true,
            hasCompass = true,
            hasTelephony = true,
            hasBluetoothLe = true,
            hasConnectedDevicePerms = true,
        )
        assertEquals(DeviceTier.TIER_A_8GB_PLUS, flagshipAudit.deviceTier)
        assertFalse(flagshipAudit.isLowRamDevice)
        assertTrue(flagshipAudit.deviceClassLabel.contains("Flagship Tier A"))
        assertTrue(flagshipAudit.missingSensorFallbacks.isEmpty())
    }
}
