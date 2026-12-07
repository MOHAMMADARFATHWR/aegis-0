package com.example.agent

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.os.Build
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class InferenceBackend {
    GPU,
    CPU,
}

enum class DeviceTier(
    val recommendedModelName: String,
    val preferredBackend: InferenceBackend,
    val llmSupported: Boolean,
) {
    TIER_A_8GB_PLUS(
        recommendedModelName = "gemma-4-E4B-it.litertlm",
        preferredBackend = InferenceBackend.GPU,
        llmSupported = true,
    ),
    TIER_B_6GB(
        recommendedModelName = "gemma-4-E2B-it.litertlm",
        preferredBackend = InferenceBackend.GPU,
        llmSupported = true,
    ),
    TIER_C_SUB_6GB(
        recommendedModelName = "none (keyword FTS fallback)",
        preferredBackend = InferenceBackend.CPU,
        llmSupported = false,
    ),
}

enum class LlmFailureReason {
    USER_DISABLED,
    MODEL_MISSING,
    MODEL_CORRUPT_OR_SIZE_MISMATCH,
    INSUFFICIENT_RAM,
    TIER_C_UNSUPPORTED,
    INIT_ERROR,
    OOM_FALLBACK_FAILED,
    THERMAL_THROTTLED,
    UNSUPPORTED_ABI,
}

sealed class LlmEngineState {
    data object Unloaded : LlmEngineState()

    data class Loading(
        val modelPath: String,
        val backend: InferenceBackend,
    ) : LlmEngineState()

    data class Ready(
        val modelPath: String,
        val backend: InferenceBackend,
        val fellBackToCpu: Boolean = false,
    ) : LlmEngineState()

    data class Generating(
        val modelPath: String,
        val backend: InferenceBackend,
        val startedAtMs: Long,
    ) : LlmEngineState()

    data object Closing : LlmEngineState()

    data class Failed(
        val reason: LlmFailureReason,
        val message: String,
    ) : LlmEngineState()
}

data class AgentToolDefinition(
    val name: String,
    val description: String,
    val openApiSchemaJson: String,
)

data class LlmLoadConfig(
    val modelPath: String,
    val expectedMinBytes: Long = 64L * 1024L * 1024L,
    val expectedExactBytes: Long? = null,
    val preferredBackend: InferenceBackend = InferenceBackend.GPU,
    val systemPrompt: String,
    val thinkingTokenBudget: Int = 512,
    val maxContextTokens: Int = 4096,
    val cacheDir: String? = null,
    val tools: List<AgentToolDefinition> = emptyList(),
)

data class ToolCallRequest(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

data class ToolCallResultMessage(
    val toolCallId: String,
    val toolName: String,
    val resultJson: String,
)

sealed interface LlmStreamEvent {
    data class ThinkingToken(
        val text: String,
        val elapsedMs: Long,
    ) : LlmStreamEvent

    data class TextToken(
        val text: String,
    ) : LlmStreamEvent

    data class ToolCallsRequested(
        val calls: List<ToolCallRequest>,
    ) : LlmStreamEvent

    data class Completed(
        val finishReason: String,
        val tokensPerSec: Float? = null,
    ) : LlmStreamEvent

    data class Error(
        val throwable: Throwable,
        val message: String,
    ) : LlmStreamEvent
}

data class PreFlightReport(
    val ok: Boolean,
    val failureReason: LlmFailureReason? = null,
    val message: String,
    val deviceTier: DeviceTier,
    val totalRamMb: Long,
    val availableRamMb: Long,
)

/**
 * Abstraction isolating LiteRT-LM's Kotlin API surface so only LiteRtLlmEngine.kt
 * changes if upstream SDK signatures evolve, and enabling deterministic unit tests.
 */
interface LlmEngine {
    val state: StateFlow<LlmEngineState>

    suspend fun initialize(config: LlmLoadConfig): Result<InferenceBackend>

    fun startUserTurn(
        userText: String,
        imageBytes: ByteArray? = null,
    ): Flow<LlmStreamEvent>

    fun submitToolResults(
        results: List<ToolCallResultMessage>,
    ): Flow<LlmStreamEvent>

    suspend fun resetSession(
        systemPrompt: String,
        tools: List<AgentToolDefinition>,
        thinkingTokenBudget: Int,
    ): Result<Unit>

    suspend fun cancelGeneration()

    /**
     * Idempotent, application-scoped safe teardown:
     * - Never closes twice
     * - Never closes if initialize() failed
     * - Cancels and awaits active generation before closing native handles
     */
    suspend fun closeSafely()
}

object DeviceCapabilityInspector {
    private const val GB_BYTES = 1024L * 1024L * 1024L
    private const val MB_BYTES = 1024L * 1024L

    fun classifyTier(totalRamBytes: Long): DeviceTier {
        return when {
            totalRamBytes >= (7.5 * GB_BYTES).toLong() -> DeviceTier.TIER_A_8GB_PLUS
            totalRamBytes >= (5.5 * GB_BYTES).toLong() -> DeviceTier.TIER_B_6GB
            else -> DeviceTier.TIER_C_SUB_6GB
        }
    }

    fun isEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.orEmpty().lowercase()
        val model = Build.MODEL.orEmpty().lowercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val device = Build.DEVICE.orEmpty().lowercase()
        val product = Build.PRODUCT.orEmpty().lowercase()
        val hardware = Build.HARDWARE.orEmpty().lowercase()
        return fingerprint.startsWith("generic") ||
            fingerprint.startsWith("unknown") ||
            fingerprint.contains("emulator") ||
            model.contains("google_sdk") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            manufacturer.contains("genymotion") ||
            (brand.startsWith("generic") && device.startsWith("generic")) ||
            product.contains("sdk_gphone") ||
            product.contains("emulator") ||
            product.contains("simulator") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            hardware.contains("cuttlefish") ||
            hardware.contains("vsoc")
    }

    /**
     * Checks whether a hardware DRM/GPU render node (e.g. `/dev/dri/renderD128` on Mesa/emulator
     * or `/dev/kgsl-3d0` / `/dev/mali0` on physical SoCs) is present.
     * On headless container emulators without `/dev/dri/renderD128`, attempting to initialize
     * Mesa EGL (`ThreadedRenderer` or MapLibre `EGLBackend`) logs
     * `E/platform: Failed to open rendernode: No such file or directory`.
     */
    fun hasHardwareRenderNode(): Boolean {
        return runCatching {
            if (isEmulator()) {
                File("/dev/dri/renderD128").exists()
            } else {
                // Physical Android phones restrict unprivileged stat() on /dev GPU nodes via SELinux,
                // while providing standard GLES3 hardware drivers through libEGL.
                true
            }
        }.getOrDefault(false)
    }

    /** E4B needs substantial runtime headroom beyond the model file itself. */
    fun shouldUseE4B(totalRamMb: Long, availableRamMb: Long, thermalStatus: Int): Boolean =
        totalRamMb >= 10_000L && availableRamMb >= 5_500L &&
            thermalStatus < PowerManager.THERMAL_STATUS_MODERATE

    fun inspectPreFlight(
        context: Context,
        modelPath: String,
        expectedMinBytes: Long = 64L * MB_BYTES,
        expectedExactBytes: Long? = null,
        minAvailableRamMb: Long = 2_200L,
    ): PreFlightReport {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalMb = memInfo.totalMem / MB_BYTES
        val availMb = memInfo.availMem / MB_BYTES
        val tier = classifyTier(memInfo.totalMem)

        if (Build.SUPPORTED_ABIS.none { it == "arm64-v8a" }) {
            return PreFlightReport(false, LlmFailureReason.UNSUPPORTED_ABI,
                "On-device Gemma requires a compatible arm64 runtime. Offline maps, navigation, mesh, and manuals remain available.",
                tier, totalMb, availMb)
        }

        if (!tier.llmSupported) {
            return PreFlightReport(
                ok = false,
                failureReason = LlmFailureReason.TIER_C_UNSUPPORTED,
                message = "Device has ${totalMb}MB RAM (<6GB Tier C). Gemma 4 disabled; maps, compass, mesh, and FTS5 manuals remain active.",
                deviceTier = tier,
                totalRamMb = totalMb,
                availableRamMb = availMb,
            )
        }

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalStatus = powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        if (thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            return PreFlightReport(
                ok = false,
                failureReason = LlmFailureReason.THERMAL_THROTTLED,
                message = "Thermal throttling active (status=$thermalStatus). Unloading local LLM to protect device.",
                deviceTier = tier,
                totalRamMb = totalMb,
                availableRamMb = availMb,
            )
        }

        val file = File(modelPath)
        if (!file.exists() || !file.isFile) {
            return PreFlightReport(
                ok = false,
                failureReason = LlmFailureReason.MODEL_MISSING,
                message = "Model file missing at $modelPath. Open Provisioning Checklist.",
                deviceTier = tier,
                totalRamMb = totalMb,
                availableRamMb = availMb,
            )
        }

        val fileBytes = file.length()
        if (fileBytes < expectedMinBytes || (expectedExactBytes != null && fileBytes != expectedExactBytes)) {
            return PreFlightReport(
                ok = false,
                failureReason = LlmFailureReason.MODEL_CORRUPT_OR_SIZE_MISMATCH,
                message = "Model file size invalid (${fileBytes / MB_BYTES}MB). Verify SHA-256 or re-push .litertlm.",
                deviceTier = tier,
                totalRamMb = totalMb,
                availableRamMb = availMb,
            )
        }

        val adaptiveMinimum = if (File(modelPath).name.contains("E4B", ignoreCase = true)) 5_500L else minAvailableRamMb
        if (availMb < adaptiveMinimum) {
            return PreFlightReport(
                ok = false,
                failureReason = LlmFailureReason.INSUFFICIENT_RAM,
                message = "Insufficient free RAM (${availMb}MB available, ${adaptiveMinimum}MB required for this model).",
                deviceTier = tier,
                totalRamMb = totalMb,
                availableRamMb = availMb,
            )
        }

        return PreFlightReport(
            ok = true,
            message = "Pre-flight passed ($tier, ${availMb}MB free).",
            deviceTier = tier,
            totalRamMb = totalMb,
            availableRamMb = availMb,
        )
    }
}
