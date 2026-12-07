package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.agent.InferenceBackend
import com.example.agent.LlmEngineState
import com.example.agent.LlmFailureReason
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.GlassBoxToolCard
import com.example.ui.components.TelemetryBentoGrid
import com.example.ui.components.TransmitConfirmationCard
import com.example.ui.state.AegisShellState
import com.example.ui.state.AppOperatingMode
import com.example.ui.state.ChatItem
import com.example.ui.state.GlassBoxToolCall
import com.example.ui.state.PowerProfile
import com.example.ui.state.RagCitation
import com.example.ui.state.StatusSheetKind
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import java.io.ByteArrayOutputStream
import java.util.Locale

private data class QuickPromptChip(val label: String, val prompt: String)

private val FIELD_QUICK_CHIPS = listOf(
    QuickPromptChip("Find Water", "Find nearest water source using offline map and compass bearing."),
    QuickPromptChip("SOS Draft", "Check my current GNSS telemetry and draft a compact SOS message."),
    QuickPromptChip("ID Plant/Wound", "I want to capture a photo for plant or wound assessment with safety caveats."),
    QuickPromptChip("RF Sweep", "Summarize nearby RF emitters using local BLE/cell awareness."),
    QuickPromptChip("Check-in", "Give me a quick shelter, water, and weather pressure check-in."),
)

private val EVERYDAY_QUICK_CHIPS = listOf(
    QuickPromptChip("Nearby Help", "Find nearest hospital, pharmacy, or water source using offline maps."),
    QuickPromptChip("Share Location", "Read my current GPS coordinates and draft a clear safety check-in message."),
    QuickPromptChip("First-Aid Guide", "Search offline survival manuals for emergency first-aid steps."),
    QuickPromptChip("Weather & Baro", "Check barometric pressure and let me know if weather is changing."),
    QuickPromptChip("SOS Draft", "Check my current GNSS telemetry and draft a compact SOS message."),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandScreen(
    state: AegisShellState,
    onOpenStatusSheet: (StatusSheetKind) -> Unit,
    onOpenProvisioning: () -> Unit,
    onEnableNightRed: () -> Unit,
    onDismissNightRedSuggestion: () -> Unit,
    onDismissSafetyBanner: () -> Unit,
    onComposerChanged: (String) -> Unit,
    onSubmitMessage: () -> Unit,
    onQuickChipClick: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onAttachImage: (ByteArray?) -> Unit,
    onVoiceTranscript: (String) -> Unit,
    onVoiceListeningChanged: (Boolean) -> Unit,
    onDockVisibilityChange: (Boolean) -> Unit,
    dockVisible: Boolean = state.dockVisible,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings
    val context = LocalContext.current
    val listState = rememberLazyListState()

    // Scroll direction detection for floating dock auto-hide (side-effect free via snapshotFlow)
    LaunchedEffect(listState) {
        var previousIndex = listState.firstVisibleItemIndex
        var previousOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (idx, off) ->
                val delta = if (idx != previousIndex) (idx - previousIndex) * 100 else off - previousOffset
                previousIndex = idx
                previousOffset = off
                if (delta > 16) onDockVisibilityChange(false)
                else if (delta < -16) onDockVisibilityChange(true)
            }
    }

    // Camera capture launcher (CAMERA permission gated just-in-time)
    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview(),
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
            onAttachImage(stream.toByteArray())
        }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) cameraCaptureLauncher.launch(null)
    }

    // On-device SpeechRecognizer (strictly offline check)
    val speechRecognizer = remember(context) {
        if (state.isOnDeviceSpeechAvailable) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
        } else {
            null
        }
    }
    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = onVoiceListeningChanged(true)
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = onVoiceListeningChanged(false)
                override fun onError(error: Int) = onVoiceListeningChanged(false)
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    matches?.firstOrNull()?.let(onVoiceTranscript)
                    onVoiceListeningChanged(false)
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            },
        )
        onDispose {
            speechRecognizer?.destroy()
        }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && speechRecognizer != null) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            speechRecognizer.startListening(intent)
        }
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        runCatching { context.startActivity(intent) }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 12.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Compact Tactical Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val isEveryday = state.appOperatingMode == AppOperatingMode.EVERYDAY
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = if (isEveryday) strings.commandHeaderKickerEveryday else strings.commandHeaderKickerField,
                        style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                        color = if (isEveryday) colors.secondary else colors.primary,
                    )
                    Text(
                        text = if (isEveryday) strings.commandHeaderTitleEveryday else strings.navCommandField,
                        style = type.heading,
                        color = colors.textPrimary,
                    )
                }
                Spacer(Modifier.weight(1f))
                val aiReady = state.llmState is LlmEngineState.Ready
                Row(
                    modifier = Modifier
                        .clip(AegisShapes.Capsule)
                        .background(if (aiReady) colors.secondaryTint else colors.surfaceContainerHigh)
                        .border(
                            AegisShapes.BorderWidth,
                            if (aiReady) colors.secondary.copy(alpha = 0.55f) else colors.outlineSubtle,
                            AegisShapes.Capsule,
                        )
                        .clickable { onOpenStatusSheet(StatusSheetKind.AI_ENGINE) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (aiReady) colors.secondary else colors.primary),
                    )
                    Text(
                        text = if (aiReady) strings.gemmaReadyBadge else strings.offlineToolsBadge,
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (aiReady) colors.secondary else colors.textSecondary,
                    )
                }
            }

            // 1. Compact Expandable Telemetry Ribbon (frees ~120dp vertical viewport for chat)
            TelemetryBentoGrid(
                telemetry = state.telemetry,
                onTileClick = { onOpenStatusSheet(StatusSheetKind.GNSS) },
                onFixPermissionClick = { openAppSettings() },
                useImperialUnits = state.useImperialUnits,
                compactExpandable = true,
            )

            // 2. Single Consolidated Priority Banner (replaces stacking 3 separate banners)
            when {
                state.suggestNightRedLowLight && !state.nightRedMode -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.Pill)
                            .background(colors.primaryTint)
                            .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.65f), AegisShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("low_light_night_red_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.NightsStay, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Text(
                            strings.lowLightPrompt,
                            style = type.label,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            strings.actionEnable,
                            style = type.label.copy(fontWeight = FontWeight.Bold),
                            color = colors.primary,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onEnableNightRed() }
                                .padding(horizontal = 8.dp, vertical = 14.dp)
                                .testTag("enable_night_red_suggestion"),
                        )
                        IconButton(onClick = onDismissNightRedSuggestion, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = strings.actionClose, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                state.modelBannerMessage != null -> {
                    val isError = state.llmState is LlmEngineState.Failed
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.Pill)
                            .background(if (isError) colors.errorTint else colors.primaryTint)
                            .border(
                                AegisShapes.BorderWidth,
                                if (isError) colors.error.copy(alpha = 0.7f) else colors.primary.copy(alpha = 0.6f),
                                AegisShapes.Pill,
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("model_state_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = state.modelBannerMessage,
                            style = type.label,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        if (isError) {
                            Text(
                                text = strings.actionSetup,
                                style = type.label.copy(fontWeight = FontWeight.Bold),
                                color = colors.primary,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(onClick = onOpenProvisioning)
                                    .padding(horizontal = 8.dp, vertical = 14.dp)
                                    .testTag("banner_open_provisioning"),
                            )
                        }
                    }
                }

                state.showSafetyBanner -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.Pill)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("safety_framing_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = strings.safetyDisclaimer,
                            style = type.log,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.emergencyDialAvailable) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(AegisShapes.Capsule)
                                    .background(colors.errorTint)
                                    .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Capsule)
                                    .clickable {
                                        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))
                                        runCatching { context.startActivity(dial) }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("emergency_dial_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Filled.PhoneInTalk, contentDescription = "Emergency dial", tint = colors.error, modifier = Modifier.size(15.dp))
                                Text("112", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                            }
                        }
                        IconButton(onClick = onDismissSafetyBanner, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss notice", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // 3. Explicit Radio Transmit Confirmation Gate
            state.pendingTransmitConfirmation?.let { pending ->
                TransmitConfirmationCard(pending = pending)
            }

            // 4. Streaming Chat + Glass-Box Tool Cards + Tactical Hero Empty State
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("command_chat_list"),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.chatItems.isEmpty()) {
                    item(key = "empty_state") {
                        CommandHeroEmptyCard(
                            llmFailed = state.llmState is LlmEngineState.Failed,
                            nightRedMode = state.nightRedMode,
                            operatingMode = state.appOperatingMode,
                            onOpenProvisioning = onOpenProvisioning,
                        )
                    }
                }

                items(state.chatItems, key = { it.id }) { item ->
                    when (item) {
                        is ChatItem.UserMessage -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth(0.84f)
                                        .clip(AegisShapes.BentoTile)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    colors.surfaceElevated,
                                                    colors.surfaceContainerHigh,
                                                ),
                                            ),
                                        )
                                        .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.45f), AegisShapes.BentoTile)
                                        .padding(13.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (item.hasImageAttachment) {
                                        Text("[Photo attached]", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                                    }
                                    Text(item.text, style = type.body, color = colors.textPrimary)
                                }
                            }
                        }

                        is ChatItem.ToolCard -> {
                            GlassBoxToolCard(
                                call = item.call,
                                onFixAction = { errorCode, _ ->
                                    if (errorCode == "permission_denied") openAppSettings()
                                    else onOpenProvisioning()
                                },
                            )
                        }

                        is ChatItem.AssistantMessage -> {
                            AssistantMessageBubble(
                                msg = item,
                                availableRamMb = state.availableRamMb,
                                onStop = onStopGeneration,
                                onOpenProvisioning = onOpenProvisioning,
                            )
                        }
                    }
                }
            }

            // 5. Quick-Action Chips
            val activeChips = if (state.appOperatingMode == AppOperatingMode.EVERYDAY) {
                EVERYDAY_QUICK_CHIPS
            } else {
                FIELD_QUICK_CHIPS
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                activeChips.forEach { chip ->
                    val localizedChipLabel = when (chip.label) {
                        "Find Water" -> strings.chipFindWater
                        "SOS Draft" -> strings.chipSosDraft
                        "ID Plant/Wound" -> strings.chipIdPlantWound
                        "RF Sweep" -> strings.chipRfSweep
                        "Check-in" -> strings.chipCheckIn
                        "Nearby Help" -> strings.chipNearbyHelp
                        "Share Location" -> strings.chipShareLocation
                        "First-Aid Guide" -> strings.chipFirstAid
                        "Weather & Baro" -> strings.chipWeatherBaro
                        else -> chip.label
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AegisShapes.Capsule)
                            .background(colors.surfaceContainerHigh.copy(alpha = 0.92f))
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                            .clickable { onQuickChipClick(chip.prompt) }
                            .padding(horizontal = 13.dp, vertical = 10.dp)
                            .testTag("quick_chip_${chip.label.lowercase().replace(" ", "_").replace("/", "_")}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = localizedChipLabel,
                            style = type.label.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                        )
                    }
                }
            }

            if (state.pendingImageBytes != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.Pill)
                        .background(colors.primaryTint)
                        .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.45f), AegisShapes.Pill)
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Photo attached (${state.pendingImageBytes.size / 1024} KB) — safety caveat active",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                    )
                    IconButton(onClick = { onAttachImage(null) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove image", tint = colors.primary)
                    }
                }
            }

            // 6. Floating Expressive Multimodal Composer (clears dock + nav bar cleanly)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (dockVisible) Modifier.padding(bottom = FloatingDockReservedHeight) else Modifier.navigationBarsPadding().padding(bottom = 10.dp))
                    .clip(AegisShapes.CardHero)
                    .background(colors.surfaceContainerLow.copy(alpha = 0.96f))
                    .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = {
                        val hasCam = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasCam) cameraCaptureLauncher.launch(null)
                        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceContainerHigh)
                        .testTag("composer_camera_button"),
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "Capture photo for assessment", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                !state.isOnDeviceSpeechAvailable -> colors.surfaceContainerLow
                                state.isVoiceListening -> colors.primaryTint
                                else -> colors.surfaceContainerHigh
                            },
                        )
                        .border(
                            AegisShapes.BorderWidth,
                            if (state.isVoiceListening) colors.primary else Color.Transparent,
                            CircleShape,
                        )
                        .pointerInput(state.isOnDeviceSpeechAvailable) {
                            if (!state.isOnDeviceSpeechAvailable) return@pointerInput
                            detectTapGestures(
                                onPress = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasMic) {
                                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else if (speechRecognizer != null) {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                                        }
                                        speechRecognizer.startListening(intent)
                                        tryAwaitRelease()
                                        speechRecognizer.stopListening()
                                    }
                                },
                            )
                        }
                        .testTag("composer_mic_hold_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isOnDeviceSpeechAvailable) Icons.Filled.Mic else Icons.Filled.MicOff,
                        contentDescription = if (state.isOnDeviceSpeechAvailable) {
                            "Hold to speak (offline)"
                        } else {
                            "Offline speech recognition unavailable on device"
                        },
                        tint = if (state.isOnDeviceSpeechAvailable) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.composerText.isEmpty()) {
                        Text(
                            text = strings.commandInputHint,
                            style = type.body,
                            color = colors.textSecondary,
                        )
                    }
                    BasicTextField(
                        value = state.composerText,
                        onValueChange = onComposerChanged,
                        textStyle = type.body.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("composer_text_input"),
                    )
                }

                IconButton(
                    onClick = onSubmitMessage,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                        .testTag("composer_send_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send command", tint = colors.onPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun CommandHeroEmptyCard(
    llmFailed: Boolean,
    nightRedMode: Boolean,
    operatingMode: AppOperatingMode = AppOperatingMode.FIELD,
    onOpenProvisioning: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings
    val isEveryday = operatingMode == AppOperatingMode.EVERYDAY

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.CardHero)
            .background(colors.surfaceContainerLow)
            .border(
                AegisShapes.BorderWidth,
                Brush.horizontalGradient(
                    listOf(
                        colors.primary.copy(alpha = 0.45f),
                        colors.outlineSubtle,
                        colors.secondary.copy(alpha = 0.35f),
                    ),
                ),
                AegisShapes.CardHero,
            )
            .testTag("command_empty_state"),
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_aegis_command_hero_1796380246470),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = if (nightRedMode) {
                ColorFilter.colorMatrix(
                    ColorMatrix(
                        floatArrayOf(
                            0.55f, 0f, 0f, 0f, 0f,
                            0f, 0.0f, 0f, 0f, 0f,
                            0f, 0f, 0.0f, 0f, 0f,
                            0f, 0f, 0f, 0.68f, 0f,
                        ),
                    ),
                )
            } else {
                null
            },
            modifier = Modifier
                .matchParentSize(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to colors.gradientMid.copy(alpha = 0.90f),
                        0.55f to colors.gradientTop.copy(alpha = 0.72f),
                        1.0f to colors.surfaceBase.copy(alpha = 0.28f),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(AegisShapes.Capsule)
                    .background(if (isEveryday) colors.secondaryTint else colors.primaryTint)
                    .border(
                        AegisShapes.BorderWidth,
                        (if (isEveryday) colors.secondary else colors.primary).copy(alpha = 0.5f),
                        AegisShapes.Capsule,
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = if (isEveryday) colors.secondary else colors.primary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = if (isEveryday) strings.commandHeroBadgeEveryday else strings.commandHeroBadgeField,
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = if (isEveryday) colors.secondary else colors.primary,
                )
            }

            Text(
                text = if (isEveryday) strings.commandHeroTitleEveryday else strings.commandHeroTitleField,
                style = type.heading,
                color = colors.textPrimary,
            )

            Text(
                text = if (isEveryday) {
                    strings.commandHeroDescEveryday
                } else {
                    strings.commandHeroDescField
                },
                style = type.body,
                color = colors.textSecondary,
                modifier = Modifier.fillMaxWidth(0.84f),
            )

            if (llmFailed) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(AegisShapes.Pill)
                        .background(colors.primary)
                        .clickable(onClick = onOpenProvisioning)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("empty_open_provisioning"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        strings.openProvisioningButton,
                        style = type.label.copy(fontWeight = FontWeight.Bold),
                        color = colors.onPrimary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantMessageBubble(
    msg: ChatItem.AssistantMessage,
    availableRamMb: Long,
    onStop: () -> Unit,
    onOpenProvisioning: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(colors.surfaceContainerLow)
            .border(
                AegisShapes.BorderWidth,
                if (msg.errorMessage != null) colors.error else colors.outlineSubtle,
                AegisShapes.BentoTile,
            )
            .padding(14.dp)
            .testTag("assistant_message_${msg.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (msg.showUnverifiedVaultTag) {
            Row(
                modifier = Modifier
                    .clip(AegisShapes.Capsule)
                    .background(colors.warningTint)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(14.dp))
                Text(stringResource(id = R.string.unverified_vault_tag), style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.warning)
            }
        }

        if (msg.showPlantCaveat) {
            Text(
                text = stringResource(id = R.string.plant_id_caveat),
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = colors.error,
            )
        }

        if (msg.isThinking) {
            Text(
                text = String.format(Locale.US, "thinking… %.1fs", msg.thinkingElapsedSec),
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = colors.primary,
            )
        }

        if (msg.text.isNotEmpty()) {
            Text(
                text = msg.text,
                style = type.body,
                color = colors.textPrimary,
            )
        }

        if (msg.errorMessage != null) {
            Text(
                text = msg.errorMessage,
                style = type.label,
                color = colors.error,
            )
            if (msg.fixAction != null) {
                Text(
                    text = msg.fixAction,
                    style = type.label.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(onClick = onOpenProvisioning)
                        .padding(vertical = 8.dp),
                )
            }
        }

        if (msg.citations.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                msg.citations.forEach { cite ->
                    Row(
                        modifier = Modifier
                            .clip(AegisShapes.Capsule)
                            .background(colors.secondaryTint)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(13.dp))
                        Text(
                            text = "[${cite.source} §${cite.section} p.${cite.page}]",
                            style = type.log,
                            color = colors.secondary,
                        )
                    }
                }
            }
        }

        if (msg.isStreaming || msg.tokensPerSec != null || msg.backendUsed != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val stats = buildString {
                    msg.tokensPerSec?.let { append(String.format(Locale.US, "%.1f tok/s", it)) }
                    if (availableRamMb > 0) {
                        if (isNotEmpty()) append(" • ")
                        append("${availableRamMb}MB free")
                    }
                    msg.backendUsed?.let {
                        if (isNotEmpty()) append(" • ")
                        append(it.name)
                    }
                }
                Text(text = stats, style = type.log, color = colors.textSecondary)

                if (msg.isStreaming) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AegisShapes.Capsule)
                            .background(colors.errorTint)
                            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Capsule)
                            .clickable(onClick = onStop)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("stop_generation_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop generation", tint = colors.error, modifier = Modifier.size(16.dp))
                        Text("Stop", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandPreviewHarness(state: AegisShellState) {
    AegisTheme(nightRedMode = state.nightRedMode) {
        Box(modifier = Modifier.fillMaxSize().background(AegisTheme.colors.surfaceBase)) {
            CommandScreen(
                state = state,
                onOpenStatusSheet = {},
                onOpenProvisioning = {},
                onEnableNightRed = {},
                onDismissNightRedSuggestion = {},
                onDismissSafetyBanner = {},
                onComposerChanged = {},
                onSubmitMessage = {},
                onQuickChipClick = {},
                onStopGeneration = {},
                onAttachImage = {},
                onVoiceTranscript = {},
                onVoiceListeningChanged = {},
                onDockVisibilityChange = {},
            )
        }
    }
}

@Preview(name = "Command - Empty Hero", showBackground = true)
@Composable
private fun PreviewCommandEmpty() {
    CommandPreviewHarness(
        AegisShellState(
            llmState = LlmEngineState.Failed(LlmFailureReason.MODEL_MISSING, "Model file missing. Open Provisioning."),
            modelBannerMessage = "Model file missing. Open Provisioning.",
            emergencyDialAvailable = true,
        ),
    )
}

@Preview(name = "Command - Error + GlassBox + Citations", showBackground = true)
@Composable
private fun PreviewCommandErrorAndTools() {
    CommandPreviewHarness(
        AegisShellState(
            llmState = LlmEngineState.Ready("model", InferenceBackend.GPU),
            availableRamMb = 3420,
            telemetry = TelemetrySnapshot(
                headingDeg = 245.0,
                headingCardinal = "WSW",
                latitude = 12.9716,
                longitude = 77.5946,
                altitudeMeters = 912.0,
                satsUsed = 9,
                mode = TelemetryMode.GNSS,
                pressureHpa = 1008.4f,
                pressureTrend3hHpa = -2.1f,
            ),
            chatItems = listOf(
                ChatItem.UserMessage("u1", "Nearest water & purification steps?"),
                ChatItem.ToolCard(
                    "t1",
                    GlassBoxToolCall(
                        id = "t1",
                        toolName = "query_offline_map",
                        argsJson = """{"category":"water","radius_m":5000}""",
                        summary = "Error: no_data_pack",
                        latencyMs = 8,
                        isComplete = true,
                        ok = false,
                        errorCode = "no_data_pack",
                        fixAction = "Push aegis_intel.db",
                    ),
                ),
                ChatItem.AssistantMessage(
                    id = "a1",
                    text = "Boil clear water at a rolling boil for 1 minute before drinking.",
                    tokensPerSec = 18.4f,
                    backendUsed = InferenceBackend.GPU,
                    citations = listOf(RagCitation("FM 21-76", "4.2", 113)),
                ),
            ),
        ),
    )
}
