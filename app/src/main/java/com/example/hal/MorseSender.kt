package com.example.hal

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.Locale

data class MorsePulse(
    val on: Boolean,
    val durationMs: Long,
)

/**
 * Offline ITU Morse Code Encoder & Flashlight/Screen Beacon (§6.14).
 * Always stays optical/screen-only — never emits RF signals, so safe when RF-Silent is ON.
 */
object MorseEncoder {
    private val table: Map<Char, String> = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
        'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
        'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
        'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
        'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
        'Z' to "--..",
        '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
        '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
    )

    fun encodeToSymbols(text: String): String {
        val clean = text.uppercase(Locale.US).trim()
        if (clean.isEmpty()) return ""
        return clean.split(Regex("\\s+")).joinToString(" / ") { word ->
            word.mapNotNull { ch -> table[ch] }.joinToString(" ")
        }
    }

    /**
     * Converts input text to standard 1:3:7 ITU dot/dash/gap schedule.
     */
    fun buildPulseSchedule(text: String, unitMs: Long = 160L): List<MorsePulse> {
        val words = text.uppercase(Locale.US).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()

        val pulses = mutableListOf<MorsePulse>()
        words.forEachIndexed { wIdx, word ->
            val validChars = word.mapNotNull { table[it] }
            validChars.forEachIndexed { cIdx, code ->
                code.forEachIndexed { sIdx, sym ->
                    pulses.add(MorsePulse(on = true, durationMs = if (sym == '-') unitMs * 3 else unitMs))
                    if (sIdx < code.lastIndex) {
                        pulses.add(MorsePulse(on = false, durationMs = unitMs))
                    }
                }
                if (cIdx < validChars.lastIndex) {
                    pulses.add(MorsePulse(on = false, durationMs = unitMs * 3))
                }
            }
            if (wIdx < words.lastIndex) {
                pulses.add(MorsePulse(on = false, durationMs = unitMs * 7))
            }
        }
        return pulses
    }
}

class FlashlightMorseController(context: Context) {
    private val appContext = runCatching { context.applicationContext }.getOrNull() ?: context
    private val cameraManager: CameraManager? = runCatching {
        appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    }.getOrNull()

    fun findFlashCameraId(): String? {
        val cm = cameraManager ?: return null
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    fun setTorchSafely(enabled: Boolean) {
        val id = findFlashCameraId() ?: return
        runCatching { cameraManager?.setTorchMode(id, enabled) }
    }

    fun streamMorse(text: String, useFlashlight: Boolean, unitMs: Long = 160L): Flow<Boolean> = flow {
        val schedule = MorseEncoder.buildPulseSchedule(text, unitMs)
        try {
            for (pulse in schedule) {
                if (useFlashlight) setTorchSafely(pulse.on)
                emit(pulse.on)
                delay(pulse.durationMs)
            }
        } finally {
            if (useFlashlight) setTorchSafely(false)
            emit(false)
        }
    }
}
