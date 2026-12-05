package com.example.agent

import android.os.PowerManager
import com.example.data.GemmaModelCatalog
import com.example.ui.state.PowerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

class AdaptiveGemmaManagerTest {

    @Test
    fun `evaluateAdaptivePolicy selects E4B with GPU on 12GB nominal device and downgrades to E2B or CPU under RAM or thermal pressure`() {
        // 1. Flagship 12 GB RAM, 7 GB free, Nominal thermal, Normal power -> E4B + GPU
        val flagship = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 12_288L,
            availableRamMb = 7_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
        )
        assertTrue(flagship.aiAllowed)
        assertEquals(DeviceTier.TIER_A_8GB_PLUS, flagship.deviceTier)
        assertEquals(GemmaModelCatalog.E4B.id, flagship.recommendedModel?.id)
        assertEquals(InferenceBackend.GPU, flagship.preferredBackend)
        assertEquals("Nominal", flagship.thermalLabel)

        // 2. Flagship 12 GB RAM, but free RAM drops to 3.8 GB -> auto-downgrades from E4B to E2B
        val tightRam = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 12_288L,
            availableRamMb = 3_800L,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
            userSelectedModelId = GemmaModelCatalog.E4B.id,
        )
        assertTrue(tightRam.aiAllowed)
        assertEquals(GemmaModelCatalog.E2B.id, tightRam.recommendedModel?.id)
        assertTrue(tightRam.reasonSummary.contains("auto-selected E2B"))

        // 3. Moderate thermal status -> auto CPU fallback and E2B selection
        val moderateThermal = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 12_288L,
            availableRamMb = 7_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_MODERATE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
        )
        assertTrue(moderateThermal.aiAllowed)
        assertEquals(GemmaModelCatalog.E2B.id, moderateThermal.recommendedModel?.id)
        assertEquals(InferenceBackend.CPU, moderateThermal.preferredBackend)
        assertEquals(256, moderateThermal.thinkingTokenBudget)

        // 4. User backend override forces CPU or GPU explicitly
        val forcedCpu = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 12_288L,
            availableRamMb = 7_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
            backendOverride = InferenceBackend.CPU,
        )
        assertEquals(InferenceBackend.CPU, forcedCpu.preferredBackend)
    }

    @Test
    fun `evaluateAdaptivePolicy blocks LLM when disabled by user, on sub-6GB Tier C, in Survival profile, or under Severe thermal`() {
        // 1. User disabled AI
        val userDisabled = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = false,
            totalRamMb = 12_288L,
            availableRamMb = 7_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
        )
        assertFalse(userDisabled.aiAllowed)
        assertNull(userDisabled.recommendedModel)
        assertTrue(userDisabled.reasonSummary.contains("disabled by user"))

        // 2. Sub-6GB Tier C device (4 GB RAM)
        val tierC = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 4_096L,
            availableRamMb = 2_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
        )
        assertFalse(tierC.aiAllowed)
        assertEquals(DeviceTier.TIER_C_SUB_6GB, tierC.deviceTier)
        assertTrue(tierC.reasonSummary.contains("Tier C"))

        // 3. Survival power profile (<15% battery)
        val survival = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 8_192L,
            availableRamMb = 4_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            powerProfile = PowerProfile.SURVIVAL,
            isEmulator = false,
        )
        assertFalse(survival.aiAllowed)
        assertTrue(survival.reasonSummary.contains("Survival power profile"))

        // 4. Severe thermal throttling
        val severeThermal = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = true,
            totalRamMb = 8_192L,
            availableRamMb = 4_000L,
            thermalStatus = PowerManager.THERMAL_STATUS_SEVERE,
            powerProfile = PowerProfile.NORMAL,
            isEmulator = false,
        )
        assertFalse(severeThermal.aiAllowed)
        assertTrue(severeThermal.reasonSummary.contains("Thermal limit"))
    }

    @Test
    fun `checkModelCompatibility validates ABI, LITERTLM magic header, catalog size, verified marker, and RAM headroom`() {
        val tempDir = Files.createTempDirectory("aegis_model_compat").toFile()
        try {
            val spec = GemmaModelCatalog.E2B
            val modelFile = File(tempDir, spec.fileName)

            // 1. Unsupported ABI (x86_64 only)
            val badAbi = AdaptiveGemmaManager.checkModelCompatibility(
                file = modelFile,
                totalRamMb = 8_192L,
                availableRamMb = 4_000L,
                supportedAbis = arrayOf("x86_64"),
            )
            assertFalse(badAbi.compatible)
            assertFalse(badAbi.abiSupported)
            assertEquals(LlmFailureReason.UNSUPPORTED_ABI, badAbi.failureReason)

            // 2. Missing file
            val missing = AdaptiveGemmaManager.checkModelCompatibility(
                file = modelFile,
                totalRamMb = 8_192L,
                availableRamMb = 4_000L,
                supportedAbis = arrayOf("arm64-v8a"),
            )
            assertFalse(missing.compatible)
            assertEquals(LlmFailureReason.MODEL_MISSING, missing.failureReason)

            // 3. Sparse file with exact catalog size & LITERTLM header, but no .verified marker yet
            RandomAccessFile(modelFile, "rw").use { raf ->
                raf.write("LITERTLM".toByteArray(Charsets.US_ASCII))
                raf.setLength(spec.expectedBytes)
            }
            val unverified = AdaptiveGemmaManager.checkModelCompatibility(
                file = modelFile,
                totalRamMb = 8_192L,
                availableRamMb = 4_000L,
                supportedAbis = arrayOf("arm64-v8a"),
            )
            assertFalse(unverified.compatible)
            assertTrue(unverified.hasValidMagicHeader)
            assertTrue(unverified.sizeMatchesCatalog)
            assertFalse(unverified.sha256Verified)

            // 4. Write atomic .verified sidecar marker matching catalog version + SHA-256
            val markerFile = File(tempDir, "${spec.fileName}.verified")
            markerFile.writeText("${GemmaModelCatalog.VERSION}:${spec.sha256}")

            // 5. Insufficient RAM headroom (only 1,200 MB free)
            val lowRam = AdaptiveGemmaManager.checkModelCompatibility(
                file = modelFile,
                totalRamMb = 8_192L,
                availableRamMb = 1_200L,
                supportedAbis = arrayOf("arm64-v8a"),
            )
            assertFalse(lowRam.compatible)
            assertTrue(lowRam.sha256Verified)
            assertFalse(lowRam.ramHeadroomSufficient)
            assertEquals(LlmFailureReason.INSUFFICIENT_RAM, lowRam.failureReason)

            // 6. Sufficient RAM headroom (8 GB total, 3.5 GB free) -> 100% compatible
            val compatible = AdaptiveGemmaManager.checkModelCompatibility(
                file = modelFile,
                totalRamMb = 8_192L,
                availableRamMb = 3_500L,
                supportedAbis = arrayOf("arm64-v8a"),
            )
            assertTrue(compatible.compatible)
            assertNotNull(compatible.spec)
            assertNull(compatible.failureReason)
            assertTrue(compatible.summary.contains("verified compatible"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
