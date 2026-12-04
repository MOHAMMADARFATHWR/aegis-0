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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.example.ui.components.GlassBoxToolCard
import com.example.ui.components.TelemetryBentoGrid
import com.example.ui.components.TransmitConfirmationCard
import com.example.ui.state.AegisShellState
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

private val QUICK_CHIPS = listOf(
    QuickPromptChip("Find Water", "Find nearest water source using offline map and compass bearing."),
    QuickPromptChip("SOS Draft", "Check my current GNSS telemetry and draft a compact SOS message."),
    QuickPromptChip("ID Plant/Wound", "I want to capture a photo for plant or wound assessment with safety caveats."),
    QuickPromptChip("RF Sweep", "Summarize nearby RF emitters using local BLE/cell awareness."),
    QuickPromptChip("Check-in", "Give me a quick shelter, water, and weather pressure check-in."),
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
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val context = LocalContext.current
    val listState = rememberLazyListState()

    // Scroll direction detection for floating dock auto-hide (§5.1)
    var previousIndex by remember { mutableIntStateOf(0) }
    var previousOffset by remember { mutableIntStateOf(0) }
    val scrollDelta by remember {
        derivedStateOf {
            val idx = listState.firstVisibleItemIndex
            val off = listState.firstVisibleItemScrollOffset
            val delta = if (idx != previousIndex) idx - previousIndex else off - previousOffset
            previousIndex = idx
            previousOffset = off
            delta
        }
    }
    LaunchedEffect(scrollDelta) {
        if (scrollDelta > 16) onDockVisibilityChange(false)
        else if (scrollDelta < -16) onDockVisibilityChange(true)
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "AEGIS-0  /  FIELD SYSTEM",
                    style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.25.sp),
                    color = colors.primary,
                )
                Text("Command", style = type.heading.copy(fontSize = 22.sp), color = colors.textPrimary)
            }
            Spacer(Modifier.weight(1f))
            val aiReady = state.llmState is LlmEngineState.Ready
            Row(
                modifier = Modifier
                    .clip(AegisShapes.Pill)
                    .background(if (aiReady) colors.secondaryTint else colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, if (aiReady) colors.secondary.copy(alpha = 0.5f) else colors.outlineSubtle, AegisShapes.Pill)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    Modifier.size(7.dp).clip(CircleShape).background(if (aiReady) colors.secondary else colors.primary),
                )
                Text(
                    if (aiReady) "AI READY" else "OFFLINE",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = if (aiReady) colors.secondary else colors.textSecondary,
                )
            }
        }

        // 1. Compact 2x2 Bento Telemetry Strip
        TelemetryBentoGrid(
            telemetry = state.telemetry,
            onTileClick = { onOpenStatusSheet(StatusSheetKind.GNSS) },
            onFixPermissionClick = { openAppSettings() },
            modifier = Modifier.padding(top = 8.dp),
        )

        // 2. Non-intrusive Model / Safety / Low-light Banners
        if (state.showSafetyBanner) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("safety_framing_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.safety_disclaimer),
                    style = type.log,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (state.emergencyDialAvailable) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AegisShapes.Pill)
                            .background(colors.errorTint)
                            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                            .clickable {
                                val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))
                                runCatching { context.startActivity(dial) }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("emergency_dial_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.PhoneInTalk, contentDescription = "Emergency dial", tint = colors.error, modifier = Modifier.size(16.dp))
                        Text("SOS Call", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                    }
                }
                IconButton(onClick = onDismissSafetyBanner, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss notice", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (state.suggestNightRedLowLight && !state.nightRedMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(colors.primaryTint)
                    .border(AegisShapes.BorderWidth, colors.primary, AegisShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("low_light_night_red_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.NightsStay, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                Text(
                    "Low light (<5 lux). Enable Night-Red mode?",
                    style = type.label,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Enable",
                    style = type.label.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onEnableNightRed() }
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                        .testTag("enable_night_red_suggestion"),
                )
                IconButton(onClick = onDismissNightRedSuggestion, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss low light prompt", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        state.modelBannerMessage?.let { bannerMsg ->
            val isError = state.llmState is LlmEngineState.Failed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(if (isError) colors.errorTint else colors.primaryTint)
                    .border(
                        AegisShapes.BorderWidth,
                        if (isError) colors.error else colors.primary,
                        AegisShapes.Pill,
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("model_state_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = bannerMsg,
                    style = type.label,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (isError) {
                    Text(
                        text = "Provisioning",
                        style = type.label.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(onClick = onOpenProvisioning)
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .testTag("banner_open_provisioning"),
                    )
                }
            }
        }

        // 3. Explicit Radio Transmit Confirmation Gate (§8)
        state.pendingTransmitConfirmation?.let { pending ->
            TransmitConfirmationCard(pending = pending)
        }

        // 4. Streaming Chat + Glass-Box Tool Cards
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(16.dp)
                            .testTag("command_empty_state"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "OFFLINE COMMAND READY",
                            style = type.label.copy(fontWeight = FontWeight.Bold),
                            color = colors.primary,
                        )
                        Text(
                            text = "Ask Gemma 4 about water, bearings, first-aid procedures, or radio check-ins. Hardware tool calls appear transparently inline.",
                            style = type.body,
                            color = colors.textPrimary,
                        )
                        if (state.llmState is LlmEngineState.Failed) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(AegisShapes.Pill)
                                    .background(colors.primary)
                                    .clickable(onClick = onOpenProvisioning)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("empty_open_provisioning"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "Open Offline Provisioning Checklist",
                                    style = type.label.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onPrimary,
                                )
                            }
                        }
                    }
                }
            }

            items(state.chatItems, key = { it.id }) { item ->
                when (item) {
                    is ChatItem.UserMessage -> {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .clip(AegisShapes.BentoTile)
                                    .background(colors.surfaceContainerHigh)
                                    .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.45f), AegisShapes.BentoTile)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (item.hasImageAttachment) {
                                    Text("[Image attached]", style = type.log, color = colors.primary)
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

        // 5. Quick-Action Chips + Multimodal Composer (Bottom thumb zone)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QUICK_CHIPS.forEach { chip ->
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(AegisShapes.Pill)
                        .background(colors.surfaceContainerHigh)
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                        .clickable { onQuickChipClick(chip.prompt) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("quick_chip_${chip.label.lowercase().replace(" ", "_").replace("/", "_")}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = chip.label,
                        style = type.label.copy(fontWeight = FontWeight.Medium),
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
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Photo ready (${state.pendingImageBytes.size / 1024} KB) — ID with safety caveat",
                    style = type.log,
                    color = colors.primary,
                )
                IconButton(onClick = { onAttachImage(null) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove image", tint = colors.primary)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (state.dockVisible) 92.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .testTag("composer_camera_button"),
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = "Capture photo for assessment", tint = colors.textPrimary)
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(
                        if (!state.isOnDeviceSpeechAvailable) colors.surfaceContainerLow
                        else if (state.isVoiceListening) colors.primaryTint
                        else colors.surfaceContainerHigh,
                    )
                    .border(
                        AegisShapes.BorderWidth,
                        if (state.isVoiceListening) colors.primary else colors.outlineSubtle,
                        AegisShapes.Pill,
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
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.composerText.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.command_input_hint),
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
                    .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.primary)
                    .testTag("composer_send_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send command", tint = colors.onPrimary)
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
                    .clip(AegisShapes.Pill)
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
                style = type.log,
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
                            .clip(AegisShapes.Pill)
                            .background(colors.secondaryTint)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(14.dp))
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
                        append("backend: ${it.name}")
                    }
                }
                Text(text = stats, style = type.log, color = colors.textSecondary)

                if (msg.isStreaming) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AegisShapes.Pill)
                            .background(colors.errorTint)
                            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                            .clickable(onClick = onStop)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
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

@Preview(name = "Command - Loading", showBackground = true)
@Composable
private fun PreviewCommandLoading() {
    CommandPreviewHarness(
        AegisShellState(
            llmState = LlmEngineState.Loading("gemma-4-E2B-it.litertlm", InferenceBackend.GPU),
            modelBannerMessage = "Loading Gemma 4 (GPU)…",
            chatItems = listOf(
                ChatItem.UserMessage("u1", "Where is nearest water?"),
                ChatItem.AssistantMessage("a1", "", isStreaming = true, isThinking = true, thinkingElapsedSec = 1.4f),
            ),
        ),
    )
}

@Preview(name = "Command - Empty", showBackground = true)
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

@Preview(name = "Command - RF-Silent + Low Battery + Night Red", showBackground = true)
@Composable
private fun PreviewCommandRfSilentLowBatteryNightRed() {
    CommandPreviewHarness(
        AegisShellState(
            isRfSilent = true,
            nightRedMode = true,
            batteryPct = 11,
            powerProfile = PowerProfile.SURVIVAL,
            telemetry = TelemetrySnapshot(mode = TelemetryMode.PERMISSION_DENIED, barometerAvailable = false),
            chatItems = listOf(
                ChatItem.AssistantMessage(
                    id = "a2",
                    text = "Apply direct pressure with clean gauze.",
                    showUnverifiedVaultTag = true,
                ),
            ),
        ),
    )
}

@Preview(name = "Command - 200% Font Scale", showBackground = true, fontScale = 2.0f)
@Composable
private fun PreviewCommandLargeFont() {
    CommandPreviewHarness(
        AegisShellState(
            llmState = LlmEngineState.Ready("model", InferenceBackend.CPU),
            modelBannerMessage = "Fell back to CPU (slower)",
        ),
    )
}
