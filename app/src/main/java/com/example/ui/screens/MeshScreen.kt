package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.db.MeshMessageEntity
import com.example.data.db.MeshPeerEntity
import com.example.mesh.DeliveryState
import com.example.mesh.DetectedSosAlert
import com.example.mesh.MeshChannel
import com.example.mesh.MeshForegroundService
import com.example.mesh.NearbySosBeaconState
import com.example.mesh.SosEmergencyType
import com.example.mesh.SosPayload
import com.example.mesh.SosState
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class MeshUiState(
    val localCallsign: String = "AEGIS-0000",
    val localQrPayload: String = "",
    val transportLabel: String = "BLE GATT / Nearby",
    val peers: List<MeshPeerEntity> = emptyList(),
    val messages: List<MeshMessageEntity> = emptyList(),
    val selectedChannel: MeshChannel = MeshChannel.PUBLIC,
    val selectedDirectPeerId: String? = null,
    val groupPassphrase: String = "",
    val composerText: String = "",
    val sendError: String? = null,
    val includeLocation: Boolean = true,
    val sosState: SosState = SosState.Idle,
    val sosEmergencyType: SosEmergencyType = SosEmergencyType.GENERAL_SOS,
    val sosNote: String = SosEmergencyType.GENERAL_SOS.defaultNote,
    val nearbyBeaconState: NearbySosBeaconState = NearbySosBeaconState(),
    val permissionsGranted: Boolean = true,
    val isBatteryOptimizationExempt: Boolean = true,
)

@Composable
fun MeshScreen(
    meshState: MeshUiState,
    isRfSilent: Boolean,
    dockVisible: Boolean,
    emergencyDialAvailable: Boolean,
    onBackToCommand: () -> Unit,
    onSelectChannel: (MeshChannel) -> Unit,
    onUpdateGroupPassphrase: (String) -> Unit,
    onSelectDirectPeer: (String?) -> Unit,
    onToggleIncludeLocation: () -> Unit,
    onComposerChanged: (String) -> Unit,
    onSendMessage: () -> Unit,
    onVerifyPeer: (peerId: String, verified: Boolean) -> Unit,
    onRangeTestPeer: (peerId: String) -> Unit,
    onArmSos: (note: String) -> Unit,
    onCancelSos: () -> Unit,
    onSelectSosEmergencyType: (SosEmergencyType) -> Unit = {},
    onUpdateSosNote: (String) -> Unit = {},
    onDismissSosAlert: (String) -> Unit = {},
    onPermissionsUpdated: () -> Unit,
    computeSasForPeer: (publicKeyHex: String) -> String?,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackToCommand() }

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val context = LocalContext.current

    var inspectingPeer by remember { mutableStateOf<MeshPeerEntity?>(null) }
    var showGroupKeyDialog by remember { mutableStateOf(false) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onPermissionsUpdated()
    }

    val hasBlePerms = remember(meshState.permissionsGranted) {
        runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(meshState.permissionsGranted)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .padding(bottom = if (dockVisible) 88.dp else 8.dp)
            .testTag("mesh_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 1. Honest status / RF-Silent / Permission / Doze banners
        if (isRfSilent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(colors.errorTint)
                    .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("mesh_rf_silent_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.BluetoothDisabled, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                Text(
                    text = "RF-SILENT ACTIVE: Mesh radio & SOS transmit hardware-blocked.",
                    style = type.label.copy(fontWeight = FontWeight.Bold),
                    color = colors.error,
                )
            }
        } else if (!hasBlePerms) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.errorTint)
                    .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                    .clickable {
                        blePermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.BLUETOOTH_SCAN,
                                Manifest.permission.BLUETOOTH_ADVERTISE,
                                Manifest.permission.BLUETOOTH_CONNECT,
                            ),
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("mesh_permission_fix"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Bluetooth permissions needed for mesh relay",
                    style = type.label,
                    color = colors.error,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Grant",
                    style = type.label.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
            }
        } else if (!meshState.isBatteryOptimizationExempt) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.primaryTint)
                    .border(AegisShapes.BorderWidth, colors.primary, AegisShapes.Pill)
                    .clickable {
                        runCatching {
                            context.startActivity(MeshForegroundService.batteryExemptionIntent(context))
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Doze may pause background relay. Tap to allow battery exemption.",
                    style = type.log,
                    color = colors.primary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 2. Peer Radar + List Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.BentoTile)
                .background(colors.surfaceContainerLow)
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PeerRadarCanvas(
                    peers = meshState.peers,
                    modifier = Modifier.size(84.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${meshState.localCallsign} • ${meshState.transportLabel}",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meshState.peers.isEmpty()) {
                        Text(
                            text = if (isRfSilent) "Radios silenced." else "No peers heard yet. Packets queue in DTN store.",
                            style = type.log,
                            color = colors.textSecondary,
                        )
                    } else {
                        meshState.peers.take(2).forEach { peer ->
                            PeerCompactRow(
                                peer = peer,
                                onClick = { inspectingPeer = peer },
                            )
                        }
                        if (meshState.peers.size > 2) {
                            Text(
                                text = "+${meshState.peers.size - 2} more peers",
                                style = type.log,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("nearby_sos_status_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val beacon = meshState.nearbyBeaconState
                Icon(
                    imageVector = Icons.Filled.CellTower,
                    contentDescription = "Nearby Messages SOS status",
                    tint = when {
                        isRfSilent -> colors.error
                        beacon.isPublishingNearby -> colors.error
                        beacon.isBackgroundScanArmed -> colors.secondary
                        else -> colors.primary
                    },
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (isRfSilent) {
                        "RF-Silent ON — Nearby Messages & Bluetooth stopped"
                    } else {
                        beacon.statusMessage
                    },
                    style = type.log,
                    color = if (isRfSilent) colors.error else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 3. Channel Selector Bar (Public / Group / Direct)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MeshChannel.entries.forEach { ch ->
                val selected = meshState.selectedChannel == ch
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(if (selected) AegisShapes.MorphedActive else AegisShapes.Pill)
                        .background(if (selected) colors.primaryTint else colors.surfaceContainerLow)
                        .border(
                            AegisShapes.BorderWidth,
                            if (selected) colors.primary else colors.outlineSubtle,
                            if (selected) AegisShapes.MorphedActive else AegisShapes.Pill,
                        )
                        .clickable {
                            onSelectChannel(ch)
                            if (ch == MeshChannel.GROUP && meshState.groupPassphrase.isBlank()) {
                                showGroupKeyDialog = true
                            }
                        }
                        .padding(horizontal = 8.dp)
                        .testTag("mesh_channel_${ch.wireName}"),
                    contentAlignment = Alignment.Center,
                ) {
                    val suffix = when {
                        ch == MeshChannel.GROUP && meshState.groupPassphrase.isNotBlank() -> " 🔒"
                        ch == MeshChannel.DIRECT && meshState.selectedDirectPeerId != null -> " →${meshState.selectedDirectPeerId.takeLast(4)}"
                        else -> ""
                    }
                    Text(
                        text = "${ch.label}$suffix",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) colors.primary else colors.textPrimary,
                        maxLines = 1,
                    )
                }
            }
            if (meshState.selectedChannel == MeshChannel.GROUP) {
                IconButton(
                    onClick = { showGroupKeyDialog = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Key, contentDescription = "Set group passphrase", tint = colors.primary)
                }
            }
        }
        val channelProtection = when (meshState.selectedChannel) {
            MeshChannel.PUBLIC -> "PUBLIC CHANNEL • NOT ENCRYPTED"
            MeshChannel.GROUP -> if (meshState.groupPassphrase.length >= 12) "GROUP CHANNEL • ENCRYPTED" else "GROUP LOCKED • SET A 12+ CHARACTER PASSPHRASE"
            MeshChannel.DIRECT -> {
                val peer = meshState.peers.firstOrNull { it.peerId == meshState.selectedDirectPeerId }
                when {
                    peer == null -> "DIRECT • SELECT A PEER"
                    !peer.verified -> "DIRECT LOCKED • VERIFY PEER IDENTITY"
                    else -> "DIRECT • ENCRYPTED TO VERIFIED PEER"
                }
            }
        }
        Text(
            text = channelProtection,
            style = type.log.copy(fontWeight = FontWeight.Bold),
            color = if (meshState.selectedChannel == MeshChannel.PUBLIC) colors.warning else colors.secondary,
            modifier = Modifier.testTag("mesh_channel_security_status"),
        )

        // 4. Detected Nearby SOS Alerts + DTN Message Feed
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("mesh_message_feed"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (meshState.nearbyBeaconState.detectedAlerts.isNotEmpty()) {
                items(
                    items = meshState.nearbyBeaconState.detectedAlerts,
                    key = { "nearby_alert_${it.msgIdHex}" },
                ) { alert ->
                    DetectedSosAlertCard(
                        alert = alert,
                        onDismiss = { onDismissSosAlert(alert.msgIdHex) },
                    )
                }
            }

            if (meshState.messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "Zero-Net DTN Feed empty. Messages stay encrypted and automatically hop via nearby AEGIS-0 nodes (Spray-and-Wait TTL max 5).",
                            style = type.label,
                            color = colors.textSecondary,
                        )
                    }
                }
            } else {
                items(meshState.messages, key = { it.msgId }) { msg ->
                    MeshMessageCard(msg = msg, localNodeIdHex = meshState.localCallsign)
                }
            }
        }

        // 5. Active SOS Panel OR Pre-defined Packet Broadcast SOS Controls
        val sos = meshState.sosState
        if (sos !is SosState.Idle && sos !is SosState.Stopped) {
            ActiveSosControlBanner(
                sosState = sos,
                emergencyType = meshState.sosEmergencyType,
                nearbyStatus = meshState.nearbyBeaconState.statusMessage,
                emergencyDialAvailable = emergencyDialAvailable,
                onCancel = onCancelSos,
                onCallEmergency = {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))
                    runCatching { context.startActivity(intent) }
                },
            )
        } else {
            SosBroadcastLauncherCard(
                enabled = !isRfSilent,
                selectedType = meshState.sosEmergencyType,
                sosNote = meshState.sosNote,
                onSelectType = onSelectSosEmergencyType,
                onNoteChanged = onUpdateSosNote,
                onBroadcastConfirmed = { onArmSos(meshState.sosNote) },
            )
        }

        // 6. Message Composer Bar
        meshState.sendError?.let { error ->
            Text(error, style = type.log, color = colors.error, modifier = Modifier.testTag("mesh_send_error"))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onToggleIncludeLocation,
                modifier = Modifier
                    .size(56.dp)
                    .clip(AegisShapes.Pill)
                    .background(if (meshState.includeLocation) colors.secondaryTint else colors.surfaceContainerLow)
                    .border(
                        AegisShapes.BorderWidth,
                        if (meshState.includeLocation) colors.secondary else colors.outlineSubtle,
                        AegisShapes.Pill,
                    )
                    .testTag("mesh_share_loc_toggle"),
            ) {
                Icon(
                    imageVector = Icons.Filled.ShareLocation,
                    contentDescription = "Attach GNSS location",
                    tint = if (meshState.includeLocation) colors.secondary else colors.textSecondary,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (meshState.composerText.isEmpty()) {
                    Text("DTN broadcast (max 240 chars)…", style = type.label, color = colors.textSecondary)
                }
                BasicTextField(
                    value = meshState.composerText,
                    onValueChange = { onComposerChanged(it.take(240)) },
                    textStyle = type.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mesh_composer_input"),
                )
            }

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(AegisShapes.Pill)
                    .background(if (!isRfSilent && meshState.composerText.isNotBlank()) colors.primary else colors.surfaceContainerHigh)
                    .clickable(enabled = !isRfSilent && meshState.composerText.isNotBlank()) {
                        onSendMessage()
                    }
                    .testTag("mesh_send_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Queue DTN message",
                    tint = if (!isRfSilent && meshState.composerText.isNotBlank()) colors.onPrimary else colors.textSecondary,
                )
            }
        }
    }

    inspectingPeer?.let { peer ->
        val sas = computeSasForPeer(peer.publicKeyHex)
        PeerVerificationDialog(
            peer = peer,
            sasCode = sas,
            onDismiss = { inspectingPeer = null },
            onToggleVerified = { next ->
                onVerifyPeer(peer.peerId, next)
                inspectingPeer = null
            },
            onSelectDirect = {
                onSelectDirectPeer(peer.peerId)
                onSelectChannel(MeshChannel.DIRECT)
                inspectingPeer = null
            },
            onRangeTest = {
                onRangeTestPeer(peer.peerId)
                inspectingPeer = null
            },
        )
    }

    if (showGroupKeyDialog) {
        GroupPassphraseDialog(
            initial = meshState.groupPassphrase,
            onDismiss = { showGroupKeyDialog = false },
            onSave = {
                onUpdateGroupPassphrase(it)
                showGroupKeyDialog = false
            },
        )
    }
}

@Composable
private fun PeerRadarCanvas(
    peers: List<MeshPeerEntity>,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = size.minDimension / 2f - 4f

        listOf(1f, 0.66f, 0.33f).forEach { ratio ->
            drawCircle(
                color = colors.outlineSubtle,
                radius = maxR * ratio,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        // Self node center dot
        drawCircle(color = colors.primary, radius = 4.dp.toPx(), center = Offset(cx, cy))

        val now = System.currentTimeMillis()
        peers.forEachIndexed { idx, peer ->
            val stale = (now - peer.lastSeenMs) > 10 * 60 * 1000L
            // Map RSSI (-40 dBm near -> -100 dBm outer edge) to radar radius
            val normDist = (((-peer.lastRssi) - 40f) / 60f).coerceIn(0.18f, 0.92f)
            val angleRad = (idx * 137.5) * Math.PI / 180.0
            val px = cx + (maxR * normDist * cos(angleRad)).toFloat()
            val py = cy + (maxR * normDist * sin(angleRad)).toFloat()
            drawCircle(
                color = when {
                    stale -> colors.textSecondary
                    peer.verified -> colors.secondary
                    else -> colors.primary
                },
                radius = 4.5.dp.toPx(),
                center = Offset(px, py),
            )
        }
    }
}

@Composable
private fun PeerCompactRow(
    peer: MeshPeerEntity,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val ageSec = ((System.currentTimeMillis() - peer.lastSeenMs) / 1000L).coerceAtLeast(0L)
    val stale = ageSec > 600L

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(AegisShapes.Pill)
            .background(colors.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (peer.verified) Icons.Filled.VerifiedUser else Icons.Filled.Warning,
                contentDescription = if (peer.verified) "Verified key" else "Unverified key",
                tint = when {
                    stale -> colors.textSecondary
                    peer.verified -> colors.secondary
                    else -> colors.primary
                },
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = peer.displayName,
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = if (stale) colors.textSecondary else colors.textPrimary,
            )
        }
        Text(
            text = "${peer.lastRssi} dBm • ${ageSec}s",
            style = type.log,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun MeshMessageCard(
    msg: MeshMessageEntity,
    localNodeIdHex: String,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val isSos = msg.payloadText.startsWith("[SOS")
    val stateEnum = DeliveryState.entries.firstOrNull { it.label == msg.state } ?: DeliveryState.QUEUED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(if (isSos) colors.errorTint else colors.surfaceContainerLow)
            .border(
                AegisShapes.BorderWidth,
                if (isSos) colors.error else colors.outlineSubtle,
                AegisShapes.BentoTile,
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${msg.channel.uppercase()} • SRC ${msg.srcId.takeLast(4)} • TTL ${msg.ttl}/5",
                style = type.log,
                color = if (isSos) colors.error else colors.primary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val (icon, tint) = when (stateEnum) {
                    DeliveryState.QUEUED -> Icons.Filled.Schedule to colors.textSecondary
                    DeliveryState.RELAYED -> Icons.Filled.Sync to colors.primary
                    DeliveryState.DELIVERED -> Icons.Filled.CheckCircle to colors.secondary
                    DeliveryState.EXPIRED -> Icons.Filled.Close to colors.error
                }
                Icon(icon, contentDescription = msg.state, tint = tint, modifier = Modifier.size(14.dp))
                Text(
                    text = if (stateEnum == DeliveryState.RELAYED) "Relayed (${msg.hopCount}h)" else msg.state,
                    style = type.log,
                    color = tint,
                )
            }
        }

        Text(
            text = msg.payloadText,
            style = type.body,
            color = colors.textPrimary,
        )

        if (msg.includeLocation && msg.lat != null && msg.lon != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(14.dp))
                Text(
                    text = "%.5f, %.5f".format(java.util.Locale.US, msg.lat, msg.lon),
                    style = type.log,
                    color = colors.secondary,
                )
            }
        }
    }
}

@Composable
private fun SosSlideToConfirmBar(
    enabled: Boolean,
    onConfirmed: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var offsetX by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(AegisShapes.Pill)
            .background(if (enabled) colors.errorTint else colors.surfaceContainerHigh)
            .border(
                AegisShapes.BorderWidth,
                if (enabled) colors.error else colors.outlineSubtle,
                AegisShapes.Pill,
            )
            .testTag("sos_slide_track"),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val thumbSizePx = with(density) { 64.dp.toPx() }
        val maxDragPx = (with(density) { maxWidth.toPx() } - thumbSizePx - with(density) { 8.dp.toPx() }).coerceAtLeast(1f)

        Text(
            text = if (enabled) "SLIDE → SOS BEACON" else "SOS BLOCKED (RF-SILENT ON)",
            style = type.body.copy(fontWeight = FontWeight.Bold),
            color = if (enabled) colors.error else colors.textSecondary,
            modifier = Modifier.align(Alignment.Center),
        )

        Box(
            modifier = Modifier
                .padding(start = 4.dp)
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .size(64.dp)
                .clip(AegisShapes.Pill)
                .background(if (enabled) colors.error else colors.outlineSubtle)
                .pointerInput(enabled, maxDragPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (offsetX >= maxDragPx * 0.82f) {
                                onConfirmed()
                            }
                            offsetX = 0f
                        },
                        onDragCancel = { offsetX = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            offsetX = (offsetX + dragAmount).coerceIn(0f, maxDragPx)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Slide to arm SOS beacon",
                tint = colors.onPrimary,
            )
        }
    }
}

@Composable
private fun DetectedSosAlertCard(
    alert: DetectedSosAlert,
    onDismiss: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(colors.errorTint)
            .border(1.5.dp, colors.error, AegisShapes.BentoTile)
            .padding(10.dp)
            .testTag("detected_sos_alerts_banner"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = "Detected nearby SOS",
                    tint = colors.error,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "INCOMING SOS • ${alert.callsign} (${alert.emergencyType.label})",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss SOS alert",
                    tint = colors.error,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = alert.note,
            style = type.label.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
        )
        val locPart = if (alert.lat != null && alert.lon != null) {
            "%.5f, %.5f • ".format(java.util.Locale.US, alert.lat, alert.lon)
        } else {
            ""
        }
        Text(
            text = "${locPart}BAT ${alert.batteryPct}% • ${alert.sourceTransport}",
            style = type.log,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun SosBroadcastLauncherCard(
    enabled: Boolean,
    selectedType: SosEmergencyType,
    sosNote: String,
    onSelectType: (SosEmergencyType) -> Unit,
    onNoteChanged: (String) -> Unit,
    onBroadcastConfirmed: () -> Unit,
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
                if (enabled) colors.error.copy(alpha = 0.55f) else colors.outlineSubtle,
                AegisShapes.BentoTile,
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SosEmergencyType.entries.forEach { et ->
                val isSelected = et == selectedType
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(AegisShapes.Pill)
                        .background(if (isSelected) colors.errorTint else colors.surfaceContainerHigh)
                        .border(
                            AegisShapes.BorderWidth,
                            if (isSelected) colors.error else colors.outlineSubtle,
                            AegisShapes.Pill,
                        )
                        .clickable(enabled = enabled) { onSelectType(et) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("sos_type_${et.wireCode}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = et.label,
                        style = type.log.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal),
                        color = if (isSelected) colors.error else colors.textSecondary,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.Pill)
                .background(colors.surfaceContainerHigh)
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            BasicTextField(
                value = sosNote,
                onValueChange = { onNoteChanged(it.take(120)) },
                enabled = enabled,
                singleLine = true,
                textStyle = type.log.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sos_note_input"),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onBroadcastConfirmed,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.error,
                    contentColor = colors.onPrimary,
                    disabledContainerColor = colors.surfaceContainerHigh,
                    disabledContentColor = colors.textSecondary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("broadcast_sos_button"),
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = if (enabled) " BROADCAST SOS" else " SOS BLOCKED",
                    style = type.label.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }

        SosSlideToConfirmBar(
            enabled = enabled,
            onConfirmed = onBroadcastConfirmed,
        )
    }
}

@Composable
private fun ActiveSosControlBanner(
    sosState: SosState,
    emergencyType: SosEmergencyType,
    nearbyStatus: String,
    emergencyDialAvailable: Boolean,
    onCancel: () -> Unit,
    onCallEmergency: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(colors.errorTint)
            .border(2.dp, colors.error, AegisShapes.BentoTile)
            .padding(12.dp)
            .testTag("active_sos_banner"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val headline = when (sosState) {
            is SosState.Countdown -> "SOS [${emergencyType.label}] TRANSMITTING IN ${sosState.secondsRemaining}s"
            is SosState.Broadcasting -> "SOS [${emergencyType.label}] BROADCASTING (#${sosState.attempt} • ${sosState.peersReached} mesh peers)"
            is SosState.Retrying -> "SOS [${emergencyType.label}] ACTIVE — Next retry in ${sosState.nextRetryInSec}s"
            is SosState.Acked -> "SOS ACKNOWLEDGED BY ${sosState.ackedByPeerIds.size} PEER(S)"
            is SosState.BlockedRfSilent -> sosState.reason
            is SosState.Armed -> "ARMING SOS BEACON…"
            else -> "SOS ACTIVE"
        }
        Text(
            text = headline,
            style = type.body.copy(fontWeight = FontWeight.Bold),
            color = colors.error,
        )
        Text(
            text = nearbyStatus,
            style = type.log,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onCancel,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onPrimary),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .testTag("cancel_sos_button"),
            ) {
                Text("CANCEL SOS")
            }
            if (emergencyDialAvailable) {
                OutlinedButton(
                    onClick = onCallEmergency,
                    modifier = Modifier.defaultMinSize(minHeight = 56.dp),
                ) {
                    Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Call 112", style = type.label)
                }
            }
        }
    }
}

@Composable
private fun PeerVerificationDialog(
    peer: MeshPeerEntity,
    sasCode: String?,
    onDismiss: () -> Unit,
    onToggleVerified: (Boolean) -> Unit,
    onSelectDirect: () -> Unit,
    onRangeTest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Peer: ${peer.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ID: ${peer.peerId}", style = AegisTheme.typography.log)
                Text("RSSI: ${peer.lastRssi} dBm", style = AegisTheme.typography.log)
                Text(
                    text = if (sasCode != null) "6-Digit SAS Verification Code: $sasCode" else "Key exchange pending",
                    style = AegisTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = if (peer.verified) "Status: Verified out-of-band" else "Status: Unverified peer — compare SAS code in person before sharing sensitive coords.",
                    style = AegisTheme.typography.label,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onToggleVerified(!peer.verified) }) {
                Text(if (peer.verified) "Unverify" else "Mark Verified")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onRangeTest) { Text("Ping") }
                TextButton(onClick = onSelectDirect) { Text("Direct DM") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@Composable
private fun GroupPassphraseDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var phrase by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Group Channel Key (HKDF + ChaCha20)") },
        text = {
            OutlinedTextField(
                value = phrase,
                onValueChange = { phrase = it },
                label = { Text("Shared Passphrase") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(phrase.trim()) }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Preview(name = "Mesh - Populated Feed & Radar", showBackground = true)
@Composable
private fun PreviewMeshPopulated() {
    AegisTheme {
        MeshScreen(
            meshState = MeshUiState(
                localCallsign = "AEGIS-9F2A",
                peers = listOf(
                    MeshPeerEntity("p1", "Alex-3F", "abcd", verified = true, lastRssi = -58, lastSeenMs = System.currentTimeMillis() - 4000L),
                    MeshPeerEntity("p2", "Node-B4", "ef01", verified = false, lastRssi = -82, lastSeenMs = System.currentTimeMillis() - 45000L),
                ),
                messages = listOf(
                    MeshMessageEntity("m1", "public", "p1", "0000000000000000", "Bridge out at km 4, use north footbridge.", 4, 1, "Relayed", true, 12.9716, 77.5946, System.currentTimeMillis(), System.currentTimeMillis() + 86400000),
                ),
            ),
            isRfSilent = false,
            dockVisible = true,
            emergencyDialAvailable = true,
            onBackToCommand = {},
            onSelectChannel = {},
            onUpdateGroupPassphrase = {},
            onSelectDirectPeer = {},
            onToggleIncludeLocation = {},
            onComposerChanged = {},
            onSendMessage = {},
            onVerifyPeer = { _, _ -> },
            onRangeTestPeer = {},
            onArmSos = {},
            onCancelSos = {},
            onPermissionsUpdated = {},
            computeSasForPeer = { "482910" },
        )
    }
}

@Preview(name = "Mesh - RF Silent + Night Red SOS", showBackground = true)
@Composable
private fun PreviewMeshRfSilentNightRed() {
    AegisTheme(nightRedMode = true) {
        MeshScreen(
            meshState = MeshUiState(
                sosState = SosState.Countdown(3, 5, "Hiker injured"),
            ),
            isRfSilent = true,
            dockVisible = true,
            emergencyDialAvailable = false,
            onBackToCommand = {},
            onSelectChannel = {},
            onUpdateGroupPassphrase = {},
            onSelectDirectPeer = {},
            onToggleIncludeLocation = {},
            onComposerChanged = {},
            onSendMessage = {},
            onVerifyPeer = { _, _ -> },
            onRangeTestPeer = {},
            onArmSos = {},
            onCancelSos = {},
            onPermissionsUpdated = {},
            computeSasForPeer = { null },
        )
    }
}
