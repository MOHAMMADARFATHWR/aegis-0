package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.state.AssetCheckStatus
import com.example.ui.state.ProvisioningAssetItem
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
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val clipboard = LocalClipboardManager.current
    var pendingPickAssetId by remember { mutableStateOf<String?>(null) }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val id = pendingPickAssetId
        pendingPickAssetId = null
        if (uri != null && id != null) {
            onPickAssetUri(id, uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("provisioning_checklist_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                    .testTag("provisioning_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.provisioning_title),
                    style = type.heading,
                    color = colors.primary,
                )
                Text(
                    text = stringResource(id = R.string.provisioning_subtitle),
                    style = type.label,
                    color = colors.textSecondary,
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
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
                    .background(colors.surfaceContainerLow, AegisShapes.BentoTile)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = colors.primary)
                Text("Scanning offline asset directories…", style = type.body, color = colors.textPrimary)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(assets, key = { it.id }) { item ->
                val (statusLabel, statusTint, statusBg) = when (item.status) {
                    AssetCheckStatus.PRESENT_VERIFIED ->
                        Triple("✔ Verified", colors.secondary, colors.secondaryTint)
                    AssetCheckStatus.PRESENT_UNVERIFIED ->
                        Triple("● Present (unverified)", colors.primary, colors.primaryTint)
                    AssetCheckStatus.SIZE_INVALID ->
                        Triple("⚠ Invalid Size", colors.warning, colors.warningTint)
                    AssetCheckStatus.MISSING ->
                        Triple("✖ Missing", colors.error, colors.errorTint)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.BentoTile)
                        .background(colors.surfaceContainerLow)
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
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
                            style = type.body.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier
                                .clip(AegisShapes.Pill)
                                .background(statusBg)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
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
                            Text(statusLabel, style = type.log, color = statusTint)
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 56.dp)
                                .clip(AegisShapes.Pill)
                                .background(colors.primary)
                                .clickable {
                                    pendingPickAssetId = item.id
                                    documentPicker.launch(arrayOf("*/*"))
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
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
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(AegisShapes.Pill)
                                    .background(colors.surfaceContainerHigh)
                                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                                    .clickable(enabled = !item.isHashing) { onVerifySha256(item.id) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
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
