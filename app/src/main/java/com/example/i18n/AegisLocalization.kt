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
    val fieldModeTitle: String,
    val settingsTitle: String,
    val languageSettingTitle: String,
    val languageSettingSubtitle: String,
    val rfSilentLabel: String,
    val safetyDisclaimer: String,
)

object AegisStringCatalog {
    private val bundles: Map<AegisLanguage, AegisLocalizedStrings> = mapOf(
        AegisLanguage.EN to AegisLocalizedStrings(
            language = AegisLanguage.EN,
            navCommandField = "Command",
            navCommandEveryday = "Assistant",
            navMapField = "Nav",
            navMapEveryday = "Maps",
            navMeshField = "Mesh",
            navMeshEveryday = "SOS & Circle",
            navIntelField = "Intel",
            navIntelEveryday = "Guides & Safety",
            everydayModeTitle = "Everyday Mode",
            fieldModeTitle = "Field Mode",
            settingsTitle = "Field Settings",
            languageSettingTitle = "App Language",
            languageSettingSubtitle = "Runtime language & RTL layout • Emergency protocols remain review-guarded",
            rfSilentLabel = "NO TRANSMIT",
            safetyDisclaimer = "AEGIS-0 is an offline decision aid, not a replacement for emergency services or medical care. If cellular or satellite emergency calling is available, use it first.",
        ),
        AegisLanguage.HI to AegisLocalizedStrings(
            language = AegisLanguage.HI,
            navCommandField = "कमांड",
            navCommandEveryday = "सहायक",
            navMapField = "नेविगेशन",
            navMapEveryday = "नक्शे",
            navMeshField = "मेश",
            navMeshEveryday = "SOS व सर्कल",
            navIntelField = "इंटेल",
            navIntelEveryday = "गाइड व सुरक्षा",
            everydayModeTitle = "दैनिक मोड",
            fieldModeTitle = "फ़ील्ड मोड",
            settingsTitle = "फ़ील्ड सेटिंग्स",
            languageSettingTitle = "ऐप भाषा (Language)",
            languageSettingSubtitle = "तत्काल भाषा बदलाव • आपातकालीन निर्देश समीक्षा-सुरक्षित हैं",
            rfSilentLabel = "प्रसारण बंद",
            safetyDisclaimer = "AEGIS-0 एक ऑफ़लाइन निर्णय सहायक है, आपातकालीन सेवाओं या चिकित्सा देखभाल का विकल्प नहीं। यदि सेलुलर या सैटेलाइट आपातकालीन कॉल उपलब्ध है, तो पहले उसका उपयोग करें।",
        ),
        AegisLanguage.KN to AegisLocalizedStrings(
            language = AegisLanguage.KN,
            navCommandField = "ಕಮಾಂಡ್",
            navCommandEveryday = "ಸಹಾಯಕ",
            navMapField = "ನ್ಯಾವ್",
            navMapEveryday = "ನಕ್ಷೆಗಳು",
            navMeshField = "ಮೆಶ್",
            navMeshEveryday = "SOS ಮತ್ತು ವೃತ್ತ",
            navIntelField = "ಇಂಟೆಲ್",
            navIntelEveryday = "ಮಾರ್ಗದರ್ಶಿ ಮತ್ತು ಸುರಕ್ಷತೆ",
            everydayModeTitle = "ದೈನಂದಿನ ಮೋಡ್",
            fieldModeTitle = "ಫೀಲ್ಡ್ ಮೋಡ್",
            settingsTitle = "ಫೀಲ್ಡ್ ಸೆಟ್ಟಿಂಗ್‌ಗಳು",
            languageSettingTitle = "ಅಪ್ಲಿಕೇಶನ್ ಭಾಷೆ",
            languageSettingSubtitle = "ತಕ್ಷಣದ ಭಾಷೆ ಬದಲಾವಣೆ • ತುರ್ತು ಸೂಚನೆಗಳು ಪರಿಶೀಲನೆಗೆ ಒಳಪಟ್ಟಿವೆ",
            rfSilentLabel = "ಪ್ರಸಾರ ನಿಷೇಧ",
            safetyDisclaimer = "AEGIS-0 ಆಫ್‌ಲೈನ್ ನಿರ್ಧಾರ ಸಹಾಯಕವಾಗಿದೆ, ತುರ್ತು ಸೇವೆಗಳು ಅಥವಾ ವೈದ್ಯಕೀಯ ಆರೈಕೆಗೆ ಪರ್ಯಾಯವಲ್ಲ. ಸೆಲ್ಯುಲರ್ ಅಥವಾ ಉಪಗ್ರಹ ತುರ್ತು ಕರೆ ಲಭ್ಯವಿದ್ದರೆ ಮೊದಲು ಅದನ್ನು ಬಳಸಿ.",
        ),
        AegisLanguage.BN to AegisLocalizedStrings(
            language = AegisLanguage.BN,
            navCommandField = "কমান্ড",
            navCommandEveryday = "সহায়িকা",
            navMapField = "ন্যাভ",
            navMapEveryday = "মানচিত্র",
            navMeshField = "মেশ",
            navMeshEveryday = "SOS ও সার্কেল",
            navIntelField = "ইনটেল",
            navIntelEveryday = "গাইড ও নিরাপত্তা",
            everydayModeTitle = "দৈনন্দিন মোড",
            fieldModeTitle = "ফিল্ড মোড",
            settingsTitle = "ফিল্ড সেটিংস",
            languageSettingTitle = "অ্যাপের ভাষা",
            languageSettingSubtitle = "তাৎক্ষণিক ভাষা পরিবর্তন • জরুরি নির্দেশাবলী পর্যালোচনা-সুরক্ষিত",
            rfSilentLabel = "সম্প্রচার বন্ধ",
            safetyDisclaimer = "AEGIS-0 একটি অফলাইন সিদ্ধান্ত সহায়ক, জরুরি পরিষেবা বা চিকিৎসা সেবার বিকল্প নয়। সেলুলার বা স্যাটেলাইট জরুরি কল উপলব্ধ থাকলে প্রথমে সেটি ব্যবহার করুন।",
        ),
        AegisLanguage.TA to AegisLocalizedStrings(
            language = AegisLanguage.TA,
            navCommandField = "கட்டளை",
            navCommandEveryday = "உதவியாளர்",
            navMapField = "வழிசெலுத்தல்",
            navMapEveryday = "வரைபடங்கள்",
            navMeshField = "மெஷ்",
            navMeshEveryday = "SOS & வட்டம்",
            navIntelField = "இன்டெல்",
            navIntelEveryday = "வழிகாட்டி & பாதுகாப்பு",
            everydayModeTitle = "அன்றாட பயன்முறை",
            fieldModeTitle = "கள பயன்முறை",
            settingsTitle = "கள அமைப்புகள்",
            languageSettingTitle = "செயலி மொழி",
            languageSettingSubtitle = "உடனடி மொழி மாற்றம் • அவசர வழிமுறைகள் மதிப்பாய்வு-பாதுகாக்கப்பட்டவை",
            rfSilentLabel = "ஒளிபரப்பு இல்லை",
            safetyDisclaimer = "AEGIS-0 என்பது ஆஃப்லைன் முடிவு உதவியாகும், அவசர சேவைகள் அல்லது மருத்துவ பராமரிப்புக்கு மாற்றாகாது. செல்லுலார் அல்லது செயற்கைக்கோள் அவசர அழைப்பு இருந்தால் முதலில் அதைப் பயன்படுத்தவும்.",
        ),
        AegisLanguage.AR to AegisLocalizedStrings(
            language = AegisLanguage.AR,
            navCommandField = "القيادة",
            navCommandEveryday = "المساعد",
            navMapField = "الملاحة",
            navMapEveryday = "الخرائط",
            navMeshField = "الشبكة",
            navMeshEveryday = "طوارئ والدائرة",
            navIntelField = "الاستخبارات",
            navIntelEveryday = "الأدلة والسلامة",
            everydayModeTitle = "الوضع اليومي",
            fieldModeTitle = "الوضع الميداني",
            settingsTitle = "الإعدادات الميدانية",
            languageSettingTitle = "لغة التطبيق",
            languageSettingSubtitle = "تبديل فوري ودعم RTL • تعليمات الطوارئ محمية بالمراجعة",
            rfSilentLabel = "صمت لاسلكي",
            safetyDisclaimer = "AEGIS-0 أداة مساعدة للقرار دون اتصال، وليست بديلاً عن خدمات الطوارئ أو الرعاية الطبية. إذا توفر اتصال طوارئ خلوي أو عبر الأقمار الصناعية فاستخدمه أولاً.",
        ),
        AegisLanguage.FR to AegisLocalizedStrings(
            language = AegisLanguage.FR,
            navCommandField = "Commande",
            navCommandEveryday = "Assistant",
            navMapField = "Nav",
            navMapEveryday = "Cartes",
            navMeshField = "Maillage",
            navMeshEveryday = "SOS & Cercle",
            navIntelField = "Intel",
            navIntelEveryday = "Guides & Sécurité",
            everydayModeTitle = "Mode Quotidien",
            fieldModeTitle = "Mode Terrain",
            settingsTitle = "Paramètres Terrain",
            languageSettingTitle = "Langue de l’application",
            languageSettingSubtitle = "Changement immédiat • Protocoles d’urgence soumis à révision",
            rfSilentLabel = "SILENCE RF",
            safetyDisclaimer = "AEGIS-0 est une aide à la décision hors ligne et ne remplace pas les services d’urgence ou les soins médicaux. Si un appel d’urgence cellulaire ou satellite est disponible, utilisez-le en priorité.",
        ),
        AegisLanguage.DE to AegisLocalizedStrings(
            language = AegisLanguage.DE,
            navCommandField = "Kommando",
            navCommandEveryday = "Assistent",
            navMapField = "Nav",
            navMapEveryday = "Karten",
            navMeshField = "Mesh",
            navMeshEveryday = "SOS & Kreis",
            navIntelField = "Intel",
            navIntelEveryday = "Leitfäden & Schutz",
            everydayModeTitle = "Alltagsmodus",
            fieldModeTitle = "Feldmodus",
            settingsTitle = "Feldeinstellungen",
            languageSettingTitle = "App-Sprache",
            languageSettingSubtitle = "Sofortige Sprachwahl • Notfallprotokolle sind prüfgeschützt",
            rfSilentLabel = "FUNKSTILLE",
            safetyDisclaimer = "AEGIS-0 ist eine Offline-Entscheidungshilfe und kein Ersatz für Rettungsdienste oder medizinische Versorgung. Nutzen Sie bei Verfügbarkeit zuerst Mobilfunk- oder Satelliten-Notrufe.",
        ),
        AegisLanguage.ES to AegisLocalizedStrings(
            language = AegisLanguage.ES,
            navCommandField = "Comando",
            navCommandEveryday = "Asistente",
            navMapField = "Nav",
            navMapEveryday = "Mapas",
            navMeshField = "Malla",
            navMeshEveryday = "SOS y Círculo",
            navIntelField = "Intel",
            navIntelEveryday = "Guías y Seguridad",
            everydayModeTitle = "Modo Cotidiano",
            fieldModeTitle = "Modo de Campo",
            settingsTitle = "Ajustes de Campo",
            languageSettingTitle = "Idioma de la aplicación",
            languageSettingSubtitle = "Cambio instantáneo • Instrucciones de emergencia protegidas por revisión",
            rfSilentLabel = "SIN TRANSMISIÓN",
            safetyDisclaimer = "AEGIS-0 es una ayuda de decisión sin conexión, no un sustituto de los servicios de emergencia ni de la atención médica. Si hay llamadas de emergencia celulares o satelitales disponibles, úselas primero.",
        ),
        AegisLanguage.JA to AegisLocalizedStrings(
            language = AegisLanguage.JA,
            navCommandField = "コマンド",
            navCommandEveryday = "アシスタント",
            navMapField = "ナビ",
            navMapEveryday = "マップ",
            navMeshField = "メッシュ",
            navMeshEveryday = "SOS・サークル",
            navIntelField = "インテル",
            navIntelEveryday = "ガイド・安全",
            everydayModeTitle = "日常モード",
            fieldModeTitle = "フィールドモード",
            settingsTitle = "フィールド設定",
            languageSettingTitle = "アプリの言語",
            languageSettingSubtitle = "即時切り替え • 緊急手順はレビュー承認済みのみ翻訳",
            rfSilentLabel = "送信停止",
            safetyDisclaimer = "AEGIS-0はオフライン意思決定支援ツールであり、緊急通報サービスや医療行為の代替ではありません。携帯電話や衛星による緊急通報が利用可能な場合は、そちらを優先してください。",
        ),
    )

    fun forLanguage(language: AegisLanguage): AegisLocalizedStrings =
        bundles[language] ?: bundles.getValue(AegisLanguage.EN)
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
