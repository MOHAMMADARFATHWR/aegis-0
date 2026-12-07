package com.example.i18n

import com.example.ui.state.AegisDestination
import com.example.ui.state.AppOperatingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class AegisLocalizationTest {

    @Test
    fun `all 10 required languages are registered with accurate RTL metadata and string bundles`() {
        val codes = AegisLanguage.entries.map { it.code }
        assertEquals(
            listOf("en", "hi", "kn", "bn", "ta", "ar", "fr", "de", "es", "ja"),
            codes,
        )

        // Only Arabic is RTL among the 10 starter languages
        assertTrue(AegisLanguage.AR.isRtl)
        AegisLanguage.entries.filter { it != AegisLanguage.AR }.forEach { lang ->
            assertFalse("Expected ${lang.code} to be LTR", lang.isRtl)
        }

        // Every language has distinct non-blank Everyday and Field navigation labels
        AegisLanguage.entries.forEach { lang ->
            val bundle = AegisStringCatalog.forLanguage(lang)
            assertEquals(lang, bundle.language)
            assertTrue(bundle.navCommandField.isNotBlank())
            assertTrue(bundle.navCommandEveryday.isNotBlank())
            assertTrue(bundle.safetyDisclaimer.isNotBlank())

            AegisDestination.entries.forEach { dest ->
                val everydayLabel = dest.labelForModeAndLanguage(AppOperatingMode.EVERYDAY, lang)
                val fieldLabel = dest.labelForModeAndLanguage(AppOperatingMode.FIELD, lang)
                assertTrue(everydayLabel.isNotBlank())
                assertTrue(fieldLabel.isNotBlank())
            }
        }
    }

    @Test
    fun `all 10 languages localize settings, command, nav, mesh, and intel UI strings`() {
        val en = AegisStringCatalog.forLanguage(AegisLanguage.EN)

        AegisLanguage.entries.forEach { lang ->
            val s = AegisStringCatalog.forLanguage(lang)
            val criticalFields = listOf(
                s.systemConfigKicker,
                s.settingsTitle,
                s.sectionOperatingProfile,
                s.sectionUnitsNavLocalization,
                s.sectionOpticsPower,
                s.sectionOfflinePacksAi,
                s.sectionSecurityVault,
                s.measurementUnitsTitle,
                s.coordinateFormatTitle,
                s.nightRedTitle,
                s.aiAssistantTitle,
                s.screenShieldTitle,
                s.vaultPinTitle,
                s.panicWipeButton,
                s.commandInputHint,
                s.navSearchPoiHint,
                s.meshComposerHint,
                s.intelTabRfScanner,
                s.intelTabVault,
                s.intelTabFieldTools,
                s.telemetryCompass,
                s.telemetryPosition,
                s.telemetryAltitude,
                s.telemetryBarometer,
            )
            criticalFields.forEach { value ->
                assertTrue("Expected non-blank localized string for ${lang.code}", value.isNotBlank())
            }

            if (lang != AegisLanguage.EN) {
                assertTrue(
                    "Expected ${lang.code} settingsTitle to be translated",
                    s.settingsTitle != en.settingsTitle,
                )
                assertTrue(
                    "Expected ${lang.code} sectionOperatingProfile to be translated",
                    s.sectionOperatingProfile != en.sectionOperatingProfile,
                )
                assertTrue(
                    "Expected ${lang.code} measurementUnitsTitle to be translated",
                    s.measurementUnitsTitle != en.measurementUnitsTitle,
                )
                assertTrue(
                    "Expected ${lang.code} nightRedTitle to be translated",
                    s.nightRedTitle != en.nightRedTitle,
                )
                assertTrue(
                    "Expected ${lang.code} navSearchPoiHint to be translated",
                    s.navSearchPoiHint != en.navSearchPoiHint,
                )
                assertTrue(
                    "Expected ${lang.code} meshComposerHint to be translated",
                    s.meshComposerHint != en.meshComposerHint,
                )
            }
        }
    }

    @Test
    fun `EmergencyInstructionGuard blocks unreviewed emergency instruction translations and permits human-reviewed ones`() {
        val canonicalTourniquetStep =
            "Apply CoTCCC limb tourniquet 2-3 inches proximal to the bleeding site; tighten windlass until bright red bleeding stops."

        // 1. Canonical English returns CANONICAL_ENGLISH
        val enResolved = EmergencyInstructionGuard.resolveInstruction(
            instructionId = "tourniquet_step_1",
            canonicalEnglishText = canonicalTourniquetStep,
            targetLanguage = AegisLanguage.EN,
        )
        assertEquals(EmergencyTranslationStatus.CANONICAL_ENGLISH, enResolved.status)
        assertEquals(canonicalTourniquetStep, enResolved.text)

        // 2. Unreviewed Hindi or Arabic translation is blocked and falls back to canonical verified English
        val hiUnreviewed = EmergencyInstructionGuard.resolveInstruction(
            instructionId = "tourniquet_step_1",
            canonicalEnglishText = canonicalTourniquetStep,
            targetLanguage = AegisLanguage.HI,
            approvedTranslations = emptyMap(),
        )
        assertEquals(EmergencyTranslationStatus.UNREVIEWED_FALLBACK_TO_CANONICAL, hiUnreviewed.status)
        assertEquals(canonicalTourniquetStep, hiUnreviewed.text)
        assertTrue(hiUnreviewed.reviewBadge.contains("LOCKED TO CANONICAL ENGLISH"))

        // 3. Human-reviewed translation with valid reviewer signature and version is permitted
        val reviewedFrench = "Appliquer un garrot CoTCCC 5 à 7 cm en amont de la plaie ; serrer le treuil jusqu’à l’arrêt du saignement artériel."
        val frApproved = EmergencyInstructionGuard.resolveInstruction(
            instructionId = "tourniquet_step_1",
            canonicalEnglishText = canonicalTourniquetStep,
            targetLanguage = AegisLanguage.FR,
            approvedTranslations = mapOf(
                AegisLanguage.FR to EmergencyReviewApproval(
                    instructionId = "tourniquet_step_1",
                    language = AegisLanguage.FR,
                    translatedText = reviewedFrench,
                    reviewerId = "MED-REV-FR-2026-04",
                    reviewVersion = 1,
                ),
            ),
        )
        assertEquals(EmergencyTranslationStatus.HUMAN_REVIEWED, frApproved.status)
        assertEquals(reviewedFrench, frApproved.text)
        assertEquals("MED-REV-FR-2026-04", frApproved.reviewerId)
    }

    @Test
    fun `AegisLocaleFormatter formats numbers, dates, and metric or imperial measurements per locale`() {
        // German uses comma as decimal separator (e.g. "1,42 km")
        val deKm = AegisLocaleFormatter.formatDistanceMeters(
            meters = 1420.0,
            imperial = false,
            language = AegisLanguage.DE,
        )
        assertTrue("Expected German decimal comma in '$deKm'", deKm.contains("1,42") && deKm.endsWith("km"))

        // English metric & imperial
        val enKm = AegisLocaleFormatter.formatDistanceMeters(
            meters = 1420.0,
            imperial = false,
            language = AegisLanguage.EN,
        )
        assertEquals("1.42 km", enKm)

        val enImperial = AegisLocaleFormatter.formatDistanceMeters(
            meters = 1609.344,
            imperial = true,
            language = AegisLanguage.EN,
        )
        assertEquals("1.00 mi", enImperial)

        val pressureMetric = AegisLocaleFormatter.formatPressureHpa(
            hpa = 1013.2f,
            imperial = false,
            language = AegisLanguage.EN,
        )
        assertEquals("1,013.2 hPa", pressureMetric)

        val formattedDate = AegisLocaleFormatter.formatDateTime(
            epochMs = 1_765_000_000_000L,
            language = AegisLanguage.JA,
            zoneId = ZoneId.of("UTC"),
        )
        assertTrue(formattedDate.isNotBlank())
    }
}
