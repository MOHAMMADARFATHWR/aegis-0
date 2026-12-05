package com.example.ui.state

import com.example.agent.DeviceTier
import com.example.agent.InferenceBackend
import com.example.agent.LlmEngineState
import com.example.data.ModelDownloadStatus
import com.example.i18n.AegisLanguage
import com.example.i18n.AegisStringCatalog

enum class AppOperatingMode(
    val title: String,
    val badgeLabel: String,
    val subtitle: String,
) {
    EVERYDAY(
        title = "Everyday Mode",
        badgeLabel = "EVERYDAY",
        subtitle = "Simple offline navigation, trip safety, check-ins, SOS & assistant",
    ),
    FIELD(
        title = "Field Mode",
        badgeLabel = "FIELD",
        subtitle = "Full tactical HUD, true-north compass, DTN mesh, RF OSINT & field tools",
    ),
}

enum class AegisDestination(
    val label: String,
    val everydayLabel: String,
) {
    COMMAND(label = "Command", everydayLabel = "Assistant"),
    NAV(label = "Nav", everydayLabel = "Maps"),
    MESH(label = "Mesh", everydayLabel = "SOS & Circle"),
    INTEL(label = "Intel", everydayLabel = "Guides & Safety"),
    ;

    fun labelForMode(mode: AppOperatingMode): String =
        if (mode == AppOperatingMode.EVERYDAY) everydayLabel else label

    fun labelForModeAndLanguage(
        mode: AppOperatingMode,
        language: AegisLanguage,
    ): String {
        val s = AegisStringCatalog.forLanguage(language)
        return when (this) {
            COMMAND -> if (mode == AppOperatingMode.EVERYDAY) s.navCommandEveryday else s.navCommandField
            NAV -> if (mode == AppOperatingMode.EVERYDAY) s.navMapEveryday else s.navMapField
            MESH -> if (mode == AppOperatingMode.EVERYDAY) s.navMeshEveryday else s.navMeshField
            INTEL -> if (mode == AppOperatingMode.EVERYDAY) s.navIntelEveryday else s.navIntelField
        }
    }
}

enum class PowerProfile(
    val label: String,
    val description: String,
    val gnssIntervalLabel: String,
    val thinkingBudget: Int,
) {
    NORMAL(
        label = "Normal",
        description = "1 Hz GNSS • GPU Gemma 4 • Balanced BLE scan",
        gnssIntervalLabel = "1 Hz",
        thinkingBudget = 512,
    ),
    CONSERVE(
        label = "Conserve (<30%)",
        description = "0.2 Hz GNSS • CPU short ctx (256 thinking) • Low-power BLE",
        gnssIntervalLabel = "0.2 Hz",
        thinkingBudget = 256,
    ),
    SURVIVAL(
        label = "Survival (<15%)",
        description = "On-demand GNSS • Gemma 4 unloaded • Duty-cycled BLE • OLED black",
        gnssIntervalLabel = "On-demand",
        thinkingBudget = 0,
    ),
}

enum class StatusSheetKind {
    GNSS,
    AI_ENGINE,
    MESH_PEERS,
    POWER_PROFILE,
}

enum class TelemetryMode {
    GNSS,
    ESTIMATED,
    NO_FIX,
    PERMISSION_DENIED,
}

data class TelemetrySnapshot(
    val headingDeg: Double? = null,
    val headingCardinal: String? = null,
    val headingTrueNorth: Boolean = true,
    val compassCalNeeded: Boolean = false,
    val compassUnavailable: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val satsUsed: Int = 0,
    val satsInView: Int = 0,
    val fixAgeSeconds: Long? = null,
    val mode: TelemetryMode = TelemetryMode.NO_FIX,
    val barometerAvailable: Boolean = true,
    val pressureHpa: Float? = null,
    val pressureTrend3hHpa: Float? = null,
    val stormDropWarning: Boolean = false,
)

data class GlassBoxToolCall(
    val id: String,
    val toolName: String,
    val argsJson: String,
    val resultJson: String = "",
    val summary: String = "Running…",
    val latencyMs: Long? = null,
    val isComplete: Boolean = false,
    val ok: Boolean = true,
    val errorCode: String? = null,
    val fixAction: String? = null,
)

data class RagCitation(
    val source: String,
    val section: String,
    val page: Int,
)

sealed interface ChatItem {
    val id: String

    data class UserMessage(
        override val id: String,
        val text: String,
        val hasImageAttachment: Boolean = false,
        val timestampMs: Long = System.currentTimeMillis(),
    ) : ChatItem

    data class ToolCard(
        override val id: String,
        val call: GlassBoxToolCall,
    ) : ChatItem

    data class AssistantMessage(
        override val id: String,
        val text: String,
        val isStreaming: Boolean = false,
        val isThinking: Boolean = false,
        val thinkingElapsedSec: Float = 0f,
        val tokensPerSec: Float? = null,
        val backendUsed: InferenceBackend? = null,
        val citations: List<RagCitation> = emptyList(),
        val showUnverifiedVaultTag: Boolean = false,
        val showPlantCaveat: Boolean = false,
        val errorMessage: String? = null,
        val fixAction: String? = null,
    ) : ChatItem
}

data class PendingTransmitConfirmation(
    val channel: String,
    val text: String,
    val priority: String,
    val onDecision: (Boolean) -> Unit,
)

enum class AssetCheckStatus {
    PRESENT_VERIFIED,
    PRESENT_UNVERIFIED,
    MISSING,
    SIZE_INVALID,
}

data class ProvisioningAssetItem(
    val id: String,
    val title: String,
    val relativePath: String,
    val absolutePath: String,
    val adbPushCommand: String,
    val requiredForAiOnly: Boolean,
    val status: AssetCheckStatus,
    val actualBytes: Long = 0L,
    val expectedSha256Prefix: String? = null,
    val computedSha256: String? = null,
    val isHashing: Boolean = false,
)

data class AegisShellState(
    val currentDestination: AegisDestination = AegisDestination.COMMAND,
    val isRfSilent: Boolean = false,
    val nightRedMode: Boolean = false,
    val suggestNightRedLowLight: Boolean = false,
    val isSosArmed: Boolean = false,
    val batteryPct: Int = 100,
    val estimatedDrainPctPerHour: Float? = null,
    val powerProfile: PowerProfile = PowerProfile.NORMAL,
    val deviceTier: DeviceTier = DeviceTier.TIER_B_6GB,
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val thermalStatus: Int = 0,
    val thermalLabel: String = "Nominal",
    val isAiUserEnabled: Boolean = true,
    val preferredBackendOverride: InferenceBackend? = null,
    val selectedModelId: String? = null,
    val modelCompatibilitySummary: String? = null,
    val llmState: LlmEngineState = LlmEngineState.Unloaded,
    val modelBannerMessage: String? = null,
    val modelDownloadStatus: ModelDownloadStatus = ModelDownloadStatus(),
    val recommendedModelId: String? = null,
    val availableModelStorageBytes: Long = 0L,
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
    val meshPeerCount: Int = 0,
    val chatItems: List<ChatItem> = emptyList(),
    val composerText: String = "",
    val pendingImageBytes: ByteArray? = null,
    val isOnDeviceSpeechAvailable: Boolean = false,
    val isVoiceListening: Boolean = false,
    val activeToolStatusSheet: StatusSheetKind? = null,
    val showProvisioningChecklist: Boolean = false,
    val provisioningAssets: List<ProvisioningAssetItem> = emptyList(),
    val pendingTransmitConfirmation: PendingTransmitConfirmation? = null,
    val emergencyDialAvailable: Boolean = false,
    val showSafetyBanner: Boolean = true,
    val dockVisible: Boolean = true,
    val isLoadingAssets: Boolean = false,
    val permissionRationaleBanner: String? = null,
    val flagSecureEnabled: Boolean = false,
    val hasLockPinConfigured: Boolean = false,
    val isLockedWithPin: Boolean = false,
    val isDuressMode: Boolean = false,
    val pinUnlockError: String? = null,
    val useImperialUnits: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val appOperatingMode: AppOperatingMode = AppOperatingMode.FIELD,
    val hasCompletedModeOnboarding: Boolean = true,
    val appLanguage: AegisLanguage = AegisLanguage.EN,
    val isSystemBatterySaver: Boolean = false,
    val gpsSamplingSummary: String = "High Accuracy • 1s interval • 1m displacement",
    val bleDutyCycleSummary: String = "Normal: 12s scan / 18s rest • 2s DTN relay (<=4 scans/30s)",
    val deviceCompatibilitySummary: String? = null,
)
