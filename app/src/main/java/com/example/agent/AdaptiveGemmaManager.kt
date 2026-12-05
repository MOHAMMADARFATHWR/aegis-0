package com.example.agent

import android.os.PowerManager
import com.example.data.GemmaModelCatalog
import com.example.data.GemmaModelSpec
import com.example.ui.state.PowerProfile
import java.io.File
import java.security.MessageDigest

/**
 * Phase 5 — Adaptive Offline AI Manager.
 *
 * Reference pattern: Google LiteRT Samples (`google-ai-edge/litert-samples`)
 * - Device-aware model selection (Gemma 4 E2B vs E4B vs FTS5-only on sub-6GB devices)
 * - Strict model bundle compatibility verification (8-byte `LITERTLM` magic header,
 *   pinned byte length, SHA-256 digest / `.verified` marker, ABI & RAM headroom check)
 * - Hardware backend selection with automatic GPU -> CPU fallback under thermal pressure,
 *   conserve power profile, emulator runtime, or user override
 * - User-controlled AI enable/disable gate that preserves 100% offline navigation, SOS,
 *   DTN mesh, and FTS5 manual search when AI is disabled.
 */
data class ModelCompatibilityReport(
    val compatible: Boolean,
    val spec: GemmaModelSpec?,
    val hasValidMagicHeader: Boolean,
    val sizeMatchesCatalog: Boolean,
    val sha256Verified: Boolean,
    val abiSupported: Boolean,
    val ramHeadroomSufficient: Boolean,
    val failureReason: LlmFailureReason? = null,
    val summary: String,
)

data class AdaptiveAiRecommendation(
    val aiAllowed: Boolean,
    val deviceTier: DeviceTier,
    val recommendedModel: GemmaModelSpec?,
    val preferredBackend: InferenceBackend,
    val thinkingTokenBudget: Int,
    val thermalStatus: Int,
    val thermalLabel: String,
    val reasonSummary: String,
)

object AdaptiveGemmaManager {

    private const val LITERT_MAGIC = "LITERTLM"
    private const val E4B_MIN_FREE_RAM_MB = 5_500L
    private const val E2B_MIN_FREE_RAM_MB = 2_200L

    fun formatThermalLabel(thermalStatus: Int): String {
        return when {
            thermalStatus <= PowerManager.THERMAL_STATUS_NONE -> "Nominal"
            thermalStatus == PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            thermalStatus == PowerManager.THERMAL_STATUS_MODERATE -> "Moderate (CPU Fallback)"
            thermalStatus == PowerManager.THERMAL_STATUS_SEVERE -> "Severe (AI Throttled)"
            else -> "Critical (AI Unloaded)"
        }
    }

    /**
     * Computes the optimal model, hardware delegate backend (GPU vs CPU), and thinking token budget
     * given live device memory, thermal status, power profile, and user preferences.
     */
    fun evaluateAdaptivePolicy(
        isAiUserEnabled: Boolean,
        totalRamMb: Long,
        availableRamMb: Long,
        thermalStatus: Int,
        powerProfile: PowerProfile,
        isEmulator: Boolean = DeviceCapabilityInspector.isEmulator(),
        userSelectedModelId: String? = null,
        backendOverride: InferenceBackend? = null,
    ): AdaptiveAiRecommendation {
        val tier = DeviceCapabilityInspector.classifyTier(totalRamMb * 1024L * 1024L)
        val thermalLabel = formatThermalLabel(thermalStatus)

        if (!isAiUserEnabled) {
            return AdaptiveAiRecommendation(
                aiAllowed = false,
                deviceTier = tier,
                recommendedModel = null,
                preferredBackend = InferenceBackend.CPU,
                thinkingTokenBudget = 0,
                thermalStatus = thermalStatus,
                thermalLabel = thermalLabel,
                reasonSummary = "On-device AI disabled by user. Offline maps, SOS, mesh, and manuals remain active.",
            )
        }

        if (!tier.llmSupported) {
            return AdaptiveAiRecommendation(
                aiAllowed = false,
                deviceTier = tier,
                recommendedModel = null,
                preferredBackend = InferenceBackend.CPU,
                thinkingTokenBudget = 0,
                thermalStatus = thermalStatus,
                thermalLabel = thermalLabel,
                reasonSummary = "Device RAM (${totalRamMb} MB) is Tier C (<6 GB). Using fast FTS5 keyword search instead of LLM.",
            )
        }

        if (powerProfile == PowerProfile.SURVIVAL) {
            return AdaptiveAiRecommendation(
                aiAllowed = false,
                deviceTier = tier,
                recommendedModel = GemmaModelCatalog.E2B,
                preferredBackend = InferenceBackend.CPU,
                thinkingTokenBudget = 0,
                thermalStatus = thermalStatus,
                thermalLabel = thermalLabel,
                reasonSummary = "Survival power profile (<15%): Gemma unloaded to preserve emergency battery.",
            )
        }

        if (thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            return AdaptiveAiRecommendation(
                aiAllowed = false,
                deviceTier = tier,
                recommendedModel = GemmaModelCatalog.E2B,
                preferredBackend = InferenceBackend.CPU,
                thinkingTokenBudget = 0,
                thermalStatus = thermalStatus,
                thermalLabel = thermalLabel,
                reasonSummary = "Thermal limit ($thermalLabel): Gemma paused until device cools.",
            )
        }

        val hardwareRecommended = GemmaModelCatalog.recommended(
            tier = tier,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            thermalStatus = thermalStatus,
        ) ?: GemmaModelCatalog.E2B

        val requestedSpec = userSelectedModelId?.let { GemmaModelCatalog.byId(it) }
        val chosenModel = when {
            requestedSpec == null -> hardwareRecommended
            requestedSpec.id == GemmaModelCatalog.E4B.id &&
                !DeviceCapabilityInspector.shouldUseE4B(totalRamMb, availableRamMb, thermalStatus) ->
                GemmaModelCatalog.E2B
            else -> requestedSpec
        }

        val effectiveBackend = when {
            backendOverride != null -> backendOverride
            isEmulator -> InferenceBackend.CPU
            powerProfile == PowerProfile.CONSERVE -> InferenceBackend.CPU
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> InferenceBackend.CPU
            else -> tier.preferredBackend
        }

        val effectiveBudget = when {
            powerProfile == PowerProfile.CONSERVE -> 256
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 256
            else -> powerProfile.thinkingBudget.coerceAtLeast(128)
        }

        val downgradedFromE4b = requestedSpec?.id == GemmaModelCatalog.E4B.id &&
            chosenModel.id == GemmaModelCatalog.E2B.id

        val summary = buildString {
            append("${chosenModel.displayName} • ${effectiveBackend.name} delegate")
            if (downgradedFromE4b) {
                append(" (auto-selected E2B for RAM/thermal headroom)")
            } else if (effectiveBackend == InferenceBackend.CPU && backendOverride == null && !isEmulator) {
                append(" (CPU fallback for thermal/power conservation)")
            }
        }

        return AdaptiveAiRecommendation(
            aiAllowed = true,
            deviceTier = tier,
            recommendedModel = chosenModel,
            preferredBackend = effectiveBackend,
            thinkingTokenBudget = effectiveBudget,
            thermalStatus = thermalStatus,
            thermalLabel = thermalLabel,
            reasonSummary = summary,
        )
    }

    /**
     * Performs a deterministic offline compatibility & integrity audit of a local `.litertlm` model file.
     * If [verifyFullSha256IfNoMarker] is false, uses the atomic `.verified` marker written by [com.example.data.GemmaDownloadService]
     * for fast startup checks, falling back to full SHA-256 when requested.
     */
    fun checkModelCompatibility(
        file: File,
        totalRamMb: Long,
        availableRamMb: Long,
        supportedAbis: Array<String> = android.os.Build.SUPPORTED_ABIS,
        verifyFullSha256IfNoMarker: Boolean = false,
    ): ModelCompatibilityReport {
        val abiOk = supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val spec = listOf(GemmaModelCatalog.E2B, GemmaModelCatalog.E4B).firstOrNull { it.fileName == file.name }

        if (!abiOk) {
            return ModelCompatibilityReport(
                compatible = false,
                spec = spec,
                hasValidMagicHeader = false,
                sizeMatchesCatalog = false,
                sha256Verified = false,
                abiSupported = false,
                ramHeadroomSufficient = false,
                failureReason = LlmFailureReason.UNSUPPORTED_ABI,
                summary = "Unsupported CPU ABI (${supportedAbis.joinToString()}). LiteRT-LM requires arm64-v8a.",
            )
        }

        if (spec == null) {
            return ModelCompatibilityReport(
                compatible = false,
                spec = null,
                hasValidMagicHeader = false,
                sizeMatchesCatalog = false,
                sha256Verified = false,
                abiSupported = true,
                ramHeadroomSufficient = false,
                failureReason = LlmFailureReason.MODEL_CORRUPT_OR_SIZE_MISMATCH,
                summary = "File '${file.name}' is not in the pinned AEGIS Gemma 4 catalog.",
            )
        }

        if (!file.exists() || !file.isFile) {
            return ModelCompatibilityReport(
                compatible = false,
                spec = spec,
                hasValidMagicHeader = false,
                sizeMatchesCatalog = false,
                sha256Verified = false,
                abiSupported = true,
                ramHeadroomSufficient = false,
                failureReason = LlmFailureReason.MODEL_MISSING,
                summary = "${spec.displayName} is not downloaded yet.",
            )
        }

        val sizeOk = file.length() == spec.expectedBytes
        val headerOk = runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(8)
                input.read(header) == 8 && String(header, Charsets.US_ASCII) == LITERT_MAGIC
            }
        }.getOrDefault(false)

        if (!headerOk || !sizeOk) {
            return ModelCompatibilityReport(
                compatible = false,
                spec = spec,
                hasValidMagicHeader = headerOk,
                sizeMatchesCatalog = sizeOk,
                sha256Verified = false,
                abiSupported = true,
                ramHeadroomSufficient = false,
                failureReason = LlmFailureReason.MODEL_CORRUPT_OR_SIZE_MISMATCH,
                summary = when {
                    !headerOk -> "Invalid LiteRT-LM header (expected '$LITERT_MAGIC')."
                    else -> "File size mismatch (${file.length()} bytes vs expected ${spec.expectedBytes} bytes)."
                },
            )
        }

        val markerFile = File(file.parentFile, "${file.name}.verified")
        val markerValid = runCatching {
            markerFile.isFile && markerFile.readText().trim().equals("${GemmaModelCatalog.VERSION}:${spec.sha256}", ignoreCase = true)
        }.getOrDefault(false)

        val shaOk = when {
            markerValid -> true
            verifyFullSha256IfNoMarker -> runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().buffered().use { input ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                    }
                }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                hex.equals(spec.sha256, ignoreCase = true)
            }.getOrDefault(false)
            else -> false
        }

        if (!shaOk) {
            return ModelCompatibilityReport(
                compatible = false,
                spec = spec,
                hasValidMagicHeader = true,
                sizeMatchesCatalog = true,
                sha256Verified = false,
                abiSupported = true,
                ramHeadroomSufficient = false,
                failureReason = LlmFailureReason.MODEL_CORRUPT_OR_SIZE_MISMATCH,
                summary = "${spec.displayName} SHA-256 verification marker missing or invalid.",
            )
        }

        val requiredFreeMb = if (spec.id == GemmaModelCatalog.E4B.id) E4B_MIN_FREE_RAM_MB else E2B_MIN_FREE_RAM_MB
        val ramOk = totalRamMb >= spec.minimumRamMb && availableRamMb >= requiredFreeMb
        if (!ramOk) {
            return ModelCompatibilityReport(
                compatible = false,
                spec = spec,
                hasValidMagicHeader = true,
                sizeMatchesCatalog = true,
                sha256Verified = true,
                abiSupported = true,
                ramHeadroomSufficient = false,
                failureReason = LlmFailureReason.INSUFFICIENT_RAM,
                summary = "Insufficient RAM headroom for ${spec.displayName} (${availableRamMb} MB free / ${totalRamMb} MB total; need >= ${requiredFreeMb} MB free / ${spec.minimumRamMb} MB total).",
            )
        }

        return ModelCompatibilityReport(
            compatible = true,
            spec = spec,
            hasValidMagicHeader = true,
            sizeMatchesCatalog = true,
            sha256Verified = true,
            abiSupported = true,
            ramHeadroomSufficient = true,
            failureReason = null,
            summary = "${spec.displayName} verified compatible (LITERTLM header + SHA-256 + ${availableRamMb} MB RAM headroom).",
        )
    }
}
