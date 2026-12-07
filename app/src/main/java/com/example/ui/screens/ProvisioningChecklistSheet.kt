package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GemmaModelCatalog
import com.example.data.GemmaModelSpec
import com.example.data.ModelDownloadStatus
import com.example.ui.components.AegisBackdrop
import com.example.ui.state.AssetCheckStatus
import com.example.ui.state.ProvisioningAssetItem
import com.example.ui.theme.AegisGradients
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvisioningChecklistSheet(
    assets: List<ProvisioningAssetItem>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onVerifySha256: (String) -> Unit,
    onPickAssetUri: (String, Uri) -> Unit,
    downloadStatus: ModelDownloadStatus = ModelDownloadStatus(),
    recommendedModel: GemmaModelSpec? = null,
    aiAvailable: Boolean = true,
    isAiUserEnabled: Boolean = true,
    thermalLabel: String = "Nominal",
    compatibilitySummary: String? = null,
    availableModelStorageBytes: Long = 0L,
    onStartModelDownload: (String, Boolean) -> Unit = { _, _ -> },
    onPauseModelDownload: () -> Unit = {},
    onToggleAiEnabled: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val clipboard = LocalClipboardManager.current
    var pendingPickAssetId by remember { mutableStateOf<String?>(null) }
    var showDownloadApproval by remember { mutableStateOf(false) }
    var allowMobileData by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var selectedModelId by remember(recommendedModel?.id) { mutableStateOf(recommendedModel?.id ?: GemmaModelCatalog.E2B.id) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingDownload?.let { (modelId, mobile) -> onStartModelDownload(modelId, mobile) }
        pendingDownload = null
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val id = pendingPickAssetId
        pendingPickAssetId = null
        if (uri != null && id != null) {
            onPickAssetUri(id, uri)
        }
    }

    if (showDownloadApproval && recommendedModel != null) {
        val options = if (recommendedModel.id == GemmaModelCatalog.E4B.id) {
            listOf(GemmaModelCatalog.E4B, GemmaModelCatalog.E2B)
        } else {
            listOf(GemmaModelCatalog.E2B)
        }
        AlertDialog(
            onDismissRequest = { showDownloadApproval = false },
            title = { Text("Download on-device AI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This is a one-time resumable download. Once SHA-256 verified, Gemma runs 100% locally without internet.", style = type.body, color = colors.textSecondary)
                    options.forEach { model ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(AegisShapes.BentoTile)
                                .background(if (selectedModelId == model.id) colors.primaryTint else colors.surfaceContainerLow)
                                .clickable { selectedModelId = model.id }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedModelId == model.id, onClick = { selectedModelId = model.id })
                            Column {
                                Text("${model.displayName}${if (model.id == recommendedModel.id) " • Recommended" else ""}", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                                Text("${model.sizeLabel} • >= ${model.minimumRamMb} MB RAM • arm64 Android", style = type.log, color = colors.textSecondary)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowMobileData, onCheckedChange = { allowMobileData = it })
                        Text("Allow mobile data (large download)", style = type.label, color = colors.textPrimary)
                    }
                    Text("Wi-Fi is used by default. Free now: ${formatBytes(availableModelStorageBytes)}. Keep the model size plus 256 MB available.", style = type.log, color = colors.textSecondary)
                }
            },
            confirmButton = {
                Button(onClick = {
                    showDownloadApproval = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pendingDownload = selectedModelId to allowMobileData
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onStartModelDownload(selectedModelId, allowMobileData)
                    }
                }) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { showDownloadApproval = false }) { Text("Cancel") } },
            containerColor = colors.surfaceContainerLow,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
        )
    }

    val strings = AegisTheme.strings

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("provisioning_checklist_screen"),
    ) {
        AegisBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(AegisGradients.rowSurface(colors))
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, CircleShape)
                        .testTag("provisioning_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.actionClose,
                        tint = colors.textPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.provisioningTitle,
                        style = type.heading,
                        color = colors.primary,
                    )
                    Text(
                        text = strings.provisioningSubtitle,
                        style = type.label,
                        color = colors.textSecondary,
                    )
                }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, CircleShape)
                    .testTag("provisioning_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Rescan offline storage",
                    tint = colors.primary,
                )
            }
        }

        if (isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = colors.primary)
                Text("Scanning offline asset directories…", style = type.body, color = colors.textPrimary)
            }
        }

        ModelDownloadCard(
            status = downloadStatus,
            recommendedModel = recommendedModel,
            aiAvailable = aiAvailable,
            isAiUserEnabled = isAiUserEnabled,
            thermalLabel = thermalLabel,
            compatibilitySummary = compatibilitySummary,
            availableStorageBytes = availableModelStorageBytes,
            onDownload = { showDownloadApproval = true },
            onPause = onPauseModelDownload,
            onToggleAiEnabled = onToggleAiEnabled,
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(assets, key = { it.id }) { item ->
                val (statusLabel, statusTint, statusBg) = when (item.status) {
                    AssetCheckStatus.PRESENT_VERIFIED ->
                        Triple("Verified", colors.secondary, colors.secondaryTint)
                    AssetCheckStatus.PRESENT_UNVERIFIED ->
                        Triple("Unverified", colors.primary, colors.primaryTint)
                    AssetCheckStatus.SIZE_INVALID ->
                        Triple("Invalid Size", colors.warning, colors.warningTint)
                    AssetCheckStatus.MISSING ->
                        Triple("Missing", colors.error, colors.errorTint)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.CardHero)
                        .background(colors.surfaceContainerLow)
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.CardHero)
                        .padding(14.dp)
                        .testTag("provisioning_item_${item.id}"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.title,
                            style = type.title,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier
                                .clip(AegisShapes.Capsule)
                                .background(statusBg)
                                .border(AegisShapes.BorderWidth, statusTint.copy(alpha = 0.45f), AegisShapes.Capsule)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (item.status == AssetCheckStatus.MISSING) {
                                    Icons.Filled.ErrorOutline
                                } else {
                                    Icons.Filled.CheckCircle
                                },
                                contentDescription = null,
                                tint = statusTint,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(statusLabel, style = type.log.copy(fontWeight = FontWeight.Bold), color = statusTint)
                        }
                    }

                    Text(
                        text = "Path: ${item.absolutePath}",
                        style = type.log,
                        color = colors.textSecondary,
                    )
                    if (item.actualBytes > 0L) {
                        Text(
                            text = "Size: ${formatBytes(item.actualBytes)}",
                            style = type.log,
                            color = colors.textPrimary,
                        )
                    }
                    if (item.computedSha256 != null) {
                        Text(
                            text = "SHA-256: ${item.computedSha256.take(16)}…${item.computedSha256.takeLast(8)}",
                            style = type.log,
                            color = colors.secondary,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.Pill)
                            .background(colors.surfaceBase)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                            .clickable { clipboard.setText(AnnotatedString(item.adbPushCommand)) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = item.adbPushCommand,
                            style = type.log,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy adb push command",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(AegisShapes.Capsule)
                                .background(colors.primary)
                                .clickable {
                                    pendingPickAssetId = item.id
                                    documentPicker.launch(arrayOf("*/*"))
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("pick_file_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                "Pick File",
                                style = type.label.copy(fontWeight = FontWeight.Bold),
                                color = colors.onPrimary,
                            )
                        }

                        if (item.status != AssetCheckStatus.MISSING) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(AegisShapes.Capsule)
                                    .background(colors.surfaceContainerHigh)
                                    .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.Capsule)
                                    .clickable(enabled = !item.isHashing) { onVerifySha256(item.id) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("verify_sha_${item.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (item.isHashing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.primary)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = colors.secondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    if (item.isHashing) "Hashing…" else "Verify SHA-256",
                                    style = type.label.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ModelDownloadCard(
    status: ModelDownloadStatus,
    recommendedModel: GemmaModelSpec?,
    aiAvailable: Boolean,
    isAiUserEnabled: Boolean,
    thermalLabel: String,
    compatibilitySummary: String?,
    availableStorageBytes: Long,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onToggleAiEnabled: (Boolean) -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val downloading = status.state == ModelDownloadStatus.DOWNLOADING || status.state == ModelDownloadStatus.VERIFYING
    val model = GemmaModelCatalog.byId(status.modelId.orEmpty()) ?: recommendedModel
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.CardHero)
            .background(
                Brush.verticalGradient(
                    listOf(colors.surfaceElevated, colors.surfaceContainerLow),
                ),
            )
            .border(
                AegisShapes.BorderWidth,
                if (downloading) colors.primary.copy(alpha = 0.65f) else colors.outlineHighlight,
                AegisShapes.CardHero,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (status.state == ModelDownloadStatus.COMPLETE && isAiUserEnabled) colors.secondaryTint else colors.primaryTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = if (status.state == ModelDownloadStatus.COMPLETE && isAiUserEnabled) colors.secondary else colors.primary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text("ON-DEVICE GEMMA • THERMAL: ${thermalLabel.uppercase()}", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                Text(
                    when {
                        !isAiUserEnabled -> "On-device AI disabled by user. Enable to download or run Gemma locally."
                        !aiAvailable -> "Optional AI unavailable on this memory tier; survival tools remain available."
                        status.state == ModelDownloadStatus.COMPLETE -> "${model?.displayName ?: "Gemma"} verified • ready for offline use"
                        downloading -> if (status.state == ModelDownloadStatus.VERIFYING) "Checking file integrity…" else "Downloading ${model?.displayName ?: "Gemma"}"
                        status.state == ModelDownloadStatus.PAUSED -> "Download paused • partial file is saved"
                        status.state == ModelDownloadStatus.FAILED -> status.message ?: "Download could not start."
                        else -> "${recommendedModel?.displayName ?: "Gemma 4 E2B"} • ${recommendedModel?.sizeLabel ?: "2.41 GB"} • ${formatBytes(availableStorageBytes)} free"
                    },
                    style = type.body,
                    color = colors.textPrimary,
                )
            }
            Switch(
                checked = isAiUserEnabled,
                onCheckedChange = onToggleAiEnabled,
                modifier = Modifier.testTag("provisioning_ai_enable_toggle"),
            )
        }
        if (!compatibilitySummary.isNullOrBlank()) {
            Text(
                text = compatibilitySummary,
                style = type.log,
                color = colors.textSecondary,
                modifier = Modifier.testTag("provisioning_ai_compatibility_summary"),
            )
        }
        if (downloading || status.state == ModelDownloadStatus.PAUSED) {
            LinearProgressIndicator(
                progress = { status.progress },
                modifier = Modifier.fillMaxWidth().clip(AegisShapes.Capsule),
                color = colors.primary,
                trackColor = colors.surfaceContainerHigh,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${(status.progress * 100).toInt()}% • ${formatBytes(status.downloadedBytes)} / ${formatBytes(status.totalBytes)}", style = type.log, color = colors.textSecondary)
                Text(if (status.bytesPerSecond > 0) "${formatBytes(status.bytesPerSecond)}/s" else "Resuming…", style = type.log, color = colors.primary)
            }
            if (status.remainingSeconds != null) Text("About ${formatDuration(status.remainingSeconds)} remaining", style = type.log, color = colors.textSecondary)
        }
        status.message?.takeIf { status.state == ModelDownloadStatus.FAILED || status.state == ModelDownloadStatus.PAUSED }?.let {
            Text(it, style = type.log, color = if (status.state == ModelDownloadStatus.FAILED) colors.error else colors.warning)
        }
        if (aiAvailable && isAiUserEnabled) {
            if (downloading) {
                TextButton(onClick = onPause) { Text("Pause download") }
            } else if (status.state != ModelDownloadStatus.COMPLETE || model == null) {
                Button(
                    onClick = onDownload,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("provisioning_choose_download_button"),
                ) {
                    Text(if (status.state == ModelDownloadStatus.PAUSED) "Resume download" else "Choose model & download", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun formatDuration(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
    seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
    else -> "${seconds}s"
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

@Preview(name = "Provisioning - Missing & Verified", showBackground = true)
@Composable
private fun PreviewProvisioningChecklist() {
    AegisTheme {
        ProvisioningChecklistSheet(
            assets = listOf(
                ProvisioningAssetItem(
                    id = "llm_model",
                    title = "Gemma 4 Model (gemma-4-E2B-it.litertlm)",
                    relativePath = "models/gemma-4-E2B-it.litertlm",
                    absolutePath = "/sdcard/Android/data/com.aistudio.aegis0/files/models/gemma-4-E2B-it.litertlm",
                    adbPushCommand = "adb push gemma-4-E2B-it.litertlm /sdcard/...",
                    requiredForAiOnly = true,
                    status = AssetCheckStatus.MISSING,
                ),
                ProvisioningAssetItem(
                    id = "pmtiles_map",
                    title = "Offline Vector Map (PMTiles)",
                    relativePath = "maps/region.pmtiles",
                    absolutePath = "/sdcard/Android/data/com.aistudio.aegis0/files/maps/region.pmtiles",
                    adbPushCommand = "adb push region.pmtiles /sdcard/...",
                    requiredForAiOnly = false,
                    status = AssetCheckStatus.PRESENT_VERIFIED,
                    actualBytes = 412L * 1024L * 1024L,
                    computedSha256 = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
                ),
            ),
            isLoading = false,
            onBack = {},
            onRefresh = {},
            onVerifySha256 = {},
            onPickAssetUri = { _, _ -> },
        )
    }
}

@Preview(name = "Provisioning - Night Red Loading", showBackground = true)
@Composable
private fun PreviewProvisioningNightRed() {
    AegisTheme(nightRedMode = true) {
        ProvisioningChecklistSheet(
            assets = emptyList(),
            isLoading = true,
            onBack = {},
            onRefresh = {},
            onVerifySha256 = {},
            onPickAssetUri = { _, _ -> },
        )
    }
}
