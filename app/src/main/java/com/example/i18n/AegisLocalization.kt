package com.example.i18n

import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Supported AEGIS-0 application languages for runtime localization.
 * Modeled after Jetpack Compose Localization (`hoc081098/Jetpack-Compose-Localization`):
 * combines runtime CompositionLocal state with locale-wrapped Android Context resources
 * and explicit RTL layout direction support.
 */
enum class AegisLanguage(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val isRtl: Boolean,
) {
    EN(code = "en", nativeName = "English", englishName = "English", isRtl = false),
    HI(code = "hi", nativeName = "हिन्दी", englishName = "Hindi", isRtl = false),
    KN(code = "kn", nativeName = "ಕನ್ನಡ", englishName = "Kannada", isRtl = false),
    BN(code = "bn", nativeName = "বাংলা", englishName = "Bengali", isRtl = false),
    TA(code = "ta", nativeName = "தமிழ்", englishName = "Tamil", isRtl = false),
    AR(code = "ar", nativeName = "العربية", englishName = "Arabic", isRtl = true),
    FR(code = "fr", nativeName = "Français", englishName = "French", isRtl = false),
    DE(code = "de", nativeName = "Deutsch", englishName = "German", isRtl = false),
    ES(code = "es", nativeName = "Español", englishName = "Spanish", isRtl = false),
    JA(code = "ja", nativeName = "日本語", englishName = "Japanese", isRtl = false),
    ;

    fun toLocale(): Locale = Locale.forLanguageTag(code)

    companion object {
        fun fromCode(code: String?): AegisLanguage {
            if (code.isNullOrBlank()) return EN
            val normalized = code.trim().lowercase(Locale.US)
            return entries.firstOrNull { it.code == normalized } ?: EN
        }
    }
}

/**
 * Localized UI string bundle for runtime Compose switching across all 10 languages.
 */
data class AegisLocalizedStrings(
    val language: AegisLanguage,
    val navCommandField: String,
    val navCommandEveryday: String,
    val navMapField: String,
    val navMapEveryday: String,
    val navMeshField: String,
    val navMeshEveryday: String,
    val navIntelField: String,
    val navIntelEveryday: String,
    val everydayModeTitle: String,
    val everydayModeSubtitle: String,
    val fieldModeTitle: String,
    val fieldModeSubtitle: String,
    val everydayBadge: String,
    val fieldBadge: String,
    val settingsTitle: String,
    val systemConfigKicker: String,
    val languageSettingTitle: String,
    val languageSettingSubtitle: String,
    val rfSilentLabel: String,
    val rfSilentBanner: String,
    val rfOnLabel: String,
    val rfOffLabel: String,
    val holdLabel: String,
    val safetyDisclaimer: String,
    val sectionOperatingProfile: String,
    val reviewModeGuideTitle: String,
    val reviewModeGuideSubtitle: String,
    val actionCompare: String,
    val sectionUnitsNavLocalization: String,
    val sampleLabel: String,
    val measurementUnitsTitle: String,
    val unitsMetricDesc: String,
    val unitsImperialDesc: String,
    val unitsMetricBadge: String,
    val unitsImperialBadge: String,
    val coordinateFormatTitle: String,
    val coordinateFormatActivePrefix: String,
    val coordinateFormatCycleHint: String,
    val sectionOpticsPower: String,
    val nightRedTitle: String,
    val nightRedSubtitle: String,
    val powerNormal: String,
    val powerConserve: String,
    val powerSurvival: String,
    val powerOnDemand: String,
    val sectionOfflinePacksAi: String,
    val aiAssistantTitle: String,
    val aiEnabledSubtitle: String,
    val aiDisabledSubtitle: String,
    val badgeOn: String,
    val badgeOff: String,
    val provisioningTitle: String,
    val provisioningSubtitle: String,
    val actionOpen: String,
    val sectionSecurityVault: String,
    val screenShieldTitle: String,
    val screenShieldSubtitle: String,
    val vaultPinTitle: String,
    val vaultPinDuressActive: String,
    val vaultPinArmed: String,
    val vaultPinNotConfigured: String,
    val actionManage: String,
    val actionSetPin: String,
    val panicWipeButton: String,
    val selectLanguageDialogTitle: String,
    val selectLanguageSafetyNote: String,
    val actionClose: String,
    val actionCancel: String,
    val actionDisable: String,
    val pinDialogTitle: String,
    val pinDialogDesc: String,
    val normalPinLabel: String,
    val duressPinLabel: String,
    val savePinButton: String,
    val panicDialogTitle: String,
    val panicDialogDesc: String,
    val panicDeleteAssetsLabel: String,
    val wipeNowButton: String,
    val commandHeaderKickerField: String,
    val commandHeaderKickerEveryday: String,
    val commandHeaderTitleEveryday: String,
    val gemmaReadyBadge: String,
    val offlineToolsBadge: String,
    val commandHeroBadgeField: String,
    val commandHeroBadgeEveryday: String,
    val commandHeroTitleField: String,
    val commandHeroTitleEveryday: String,
    val commandHeroDescField: String,
    val commandHeroDescEveryday: String,
    val commandInputHint: String,
    val lowLightPrompt: String,
    val actionEnable: String,
    val actionSetup: String,
    val actionStop: String,
    val chipFindWater: String,
    val chipSosDraft: String,
    val chipIdPlantWound: String,
    val chipRfSweep: String,
    val chipCheckIn: String,
    val chipNearbyHelp: String,
    val chipShareLocation: String,
    val chipFirstAid: String,
    val chipWeatherBaro: String,
    val telemetryCompass: String,
    val telemetryPosition: String,
    val telemetryEstimated: String,
    val telemetryAltitude: String,
    val telemetryBarometer: String,
    val telemetryStormDrop: String,
    val telemetryNoFix: String,
    val navFollow: String,
    val navCenter: String,
    val navTools: String,
    val navHide: String,
    val navTiles: String,
    val navWalkRoute: String,
    val navTapRoute: String,
    val navBacktrack: String,
    val navSearchPoiHint: String,
    val navOsmOnlineHint: String,
    val navOsmOfflineLabel: String,
    val navCacheTilesHint: String,
    val catAll: String,
    val catWater: String,
    val catHospital: String,
    val catShelter: String,
    val catHamRpt: String,
    val catPharmacy: String,
    val catWaypoints: String,
    val actionNav: String,
    val meshRfSilentBanner: String,
    val meshQrId: String,
    val meshScanQr: String,
    val meshListeningHint: String,
    val meshRadiosSilenced: String,
    val meshChannelPublic: String,
    val meshChannelGroup: String,
    val meshChannelDirect: String,
    val meshComposerHint: String,
    val meshFeedEmpty: String,
    val intelTabRfScanner: String,
    val intelTabVault: String,
    val intelTabFieldTools: String,
    val intelRfLegalTitle: String,
    val intelRfLegalDesc: String,
    val modeOverlayKicker: String,
    val modeOverlayHeading: String,
    val modeOverlayDesc: String,
    val modeContinuePrefix: String,
    val pinLockKicker: String,
    val pinLockTitle: String,
    val pinLockDesc: String,
    val pinLockLabel: String,
    val pinUnlockButton: String,
    val offlinePacksTitle: String,
    val offlinePacksSubtitle: String,
    val aiDisabledPill: String,
    val aiIdlePill: String,
    val aiLoadPill: String,
    val aiGenPill: String,
    val aiOffPill: String,
    val gnssSheetKicker: String,
    val gnssSheetTitle: String,
    val openNavMapButton: String,
    val aiSheetKicker: String,
    val aiSheetTitle: String,
    val openProvisioningButton: String,
    val meshSheetKicker: String,
    val meshSheetTitle: String,
    val openMeshButton: String,
    val powerSheetKicker: String,
    val powerSheetTitle: String,
    val openFullSettingsButton: String,
)

object AegisStringCatalog {
    fun forLanguage(language: AegisLanguage): AegisLocalizedStrings =
        AegisUiStringBundles.all[language] ?: AegisUiStringBundles.all.getValue(AegisLanguage.EN)
}

/**
 * Safety-critical guard enforcing Phase 4 Non-Negotiable Rule:
 * "Never translate emergency instructions without appropriate review."
 *
 * Clinical triage steps, tourniquet/hemorrhage protocols, and emergency instructions
 * are locked to their canonical verified English text unless an explicit human-reviewed
 * translation record with a reviewer signature ID is registered for that instruction and locale.
 */
enum class EmergencyTranslationStatus {
    CANONICAL_ENGLISH,
    HUMAN_REVIEWED,
    UNREVIEWED_FALLBACK_TO_CANONICAL,
}

data class EmergencyReviewApproval(
    val instructionId: String,
    val language: AegisLanguage,
    val translatedText: String,
    val reviewerId: String,
    val reviewVersion: Int,
)

data class ResolvedEmergencyInstruction(
    val instructionId: String,
    val text: String,
    val language: AegisLanguage,
    val status: EmergencyTranslationStatus,
    val reviewBadge: String,
    val reviewerId: String? = null,
)

object EmergencyInstructionGuard {
    /**
     * Resolves an emergency/triage instruction for [targetLanguage].
     * Never returns an unreviewed translation: if no [EmergencyReviewApproval] with a valid
     * non-blank [EmergencyReviewApproval.reviewerId] exists for [targetLanguage], the canonical
     * verified English instruction is returned with [EmergencyTranslationStatus.UNREVIEWED_FALLBACK_TO_CANONICAL].
     */
    fun resolveInstruction(
        instructionId: String,
        canonicalEnglishText: String,
        targetLanguage: AegisLanguage,
        approvedTranslations: Map<AegisLanguage, EmergencyReviewApproval> = emptyMap(),
    ): ResolvedEmergencyInstruction {
        if (targetLanguage == AegisLanguage.EN) {
            return ResolvedEmergencyInstruction(
                instructionId = instructionId,
                text = canonicalEnglishText,
                language = AegisLanguage.EN,
                status = EmergencyTranslationStatus.CANONICAL_ENGLISH,
                reviewBadge = "VERIFIED CANONICAL (EN)",
                reviewerId = "CANONICAL-CLINICAL-EN",
            )
        }
        val approval = approvedTranslations[targetLanguage]
        if (approval != null &&
            approval.instructionId == instructionId &&
            approval.reviewerId.isNotBlank() &&
            approval.translatedText.isNotBlank() &&
            approval.reviewVersion > 0
        ) {
            return ResolvedEmergencyInstruction(
                instructionId = instructionId,
                text = approval.translatedText,
                language = targetLanguage,
                status = EmergencyTranslationStatus.HUMAN_REVIEWED,
                reviewBadge = "HUMAN-REVIEWED (${targetLanguage.code.uppercase(Locale.US)} • ${approval.reviewerId})",
                reviewerId = approval.reviewerId,
            )
        }
        return ResolvedEmergencyInstruction(
            instructionId = instructionId,
            text = canonicalEnglishText,
            language = AegisLanguage.EN,
            status = EmergencyTranslationStatus.UNREVIEWED_FALLBACK_TO_CANONICAL,
            reviewBadge = "UNREVIEWED IN ${targetLanguage.code.uppercase(Locale.US)} • LOCKED TO CANONICAL ENGLISH",
            reviewerId = null,
        )
    }
}

/**
 * Locale-aware formatter for dates, numbers, distances, altitudes, and atmospheric pressure.
 */
object AegisLocaleFormatter {
    fun formatNumber(
        value: Double,
        decimals: Int = 1,
        language: AegisLanguage = AegisLanguage.EN,
    ): String {
        val formatter = NumberFormat.getNumberInstance(language.toLocale()).apply {
            minimumFractionDigits = decimals.coerceAtLeast(0)
            maximumFractionDigits = decimals.coerceAtLeast(0)
        }
        return formatter.format(value)
    }

    fun formatInteger(
        value: Long,
        language: AegisLanguage = AegisLanguage.EN,
    ): String {
        return NumberFormat.getIntegerInstance(language.toLocale()).format(value)
    }

    fun formatDateTime(
        epochMs: Long,
        language: AegisLanguage = AegisLanguage.EN,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val formatter = DateTimeFormatter
            .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(language.toLocale())
            .withZone(zoneId)
        return formatter.format(Instant.ofEpochMilli(epochMs))
    }

    fun formatDistanceMeters(
        meters: Double,
        imperial: Boolean,
        language: AegisLanguage = AegisLanguage.EN,
    ): String {
        return if (imperial) {
            val feet = meters * 3.28084
            if (feet >= 5280.0) {
                val miles = feet / 5280.0
                "${formatNumber(miles, decimals = 2, language = language)} mi"
            } else {
                "${formatInteger(feet.toLong(), language = language)} ft"
            }
        } else {
            if (meters >= 1000.0) {
                val km = meters / 1000.0
                "${formatNumber(km, decimals = 2, language = language)} km"
            } else {
                "${formatInteger(meters.toLong(), language = language)} m"
            }
        }
    }

    fun formatAltitudeMeters(
        meters: Double,
        imperial: Boolean,
        language: AegisLanguage = AegisLanguage.EN,
    ): String {
        return if (imperial) {
            val feet = meters * 3.28084
            "${formatInteger(feet.toLong(), language = language)} ft"
        } else {
            "${formatInteger(meters.toLong(), language = language)} m"
        }
    }

    fun formatPressureHpa(
        hpa: Float,
        imperial: Boolean,
        language: AegisLanguage = AegisLanguage.EN,
    ): String {
        return if (imperial) {
            val inHg = hpa * 0.02953f
            "${formatNumber(inHg.toDouble(), decimals = 2, language = language)} inHg"
        } else {
            "${formatNumber(hpa.toDouble(), decimals = 1, language = language)} hPa"
        }
    }
}
