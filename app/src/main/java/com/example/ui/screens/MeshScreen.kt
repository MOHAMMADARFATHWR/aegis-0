package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.db.MeshMessageEntity
import com.example.data.db.MeshPeerEntity
import com.example.hal.CheckInTimerState
import com.example.mesh.DeliveryState
import com.example.mesh.DetectedSosAlert
import com.example.mesh.FieldOperationsCodec
import com.example.mesh.HazardKind
import com.example.mesh.HazardSeverity
import com.example.mesh.MeshChannel
import com.example.mesh.MeshForegroundService
import com.example.mesh.NearbySosBeaconState
import com.example.mesh.SosEmergencyType
import com.example.mesh.SosState
import com.example.mesh.TripSafetySession
import com.example.mesh.TrustedContact
import com.example.ui.components.AegisQrScannerPanel
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.QrMatrixCanvas
import com.example.ui.components.TrustedCircleTripCard
import com.example.ui.theme.AegisGradients
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class MeshUiState(
    val localCallsign: String = "AEGIS-0000",
    val localQrPayload: String = "",
    val localInviteUri: String = "",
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
    val trustedContacts: List<TrustedContact> = emptyList(),
    val tripSession: TripSafetySession = TripSafetySession(),
    val checkInState: CheckInTimerState = CheckInTimerState.Inactive,
    val allowFieldReports: Boolean = true,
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
    onAddTrustedContactByInvite: (inviteUri: String, customName: String?, role: String) -> Unit = { _, _, _ -> },
    onRemoveTrustedContact: (peerIdHex: String) -> Unit = {},
    onToggleTrustedContactLocation: (peerIdHex: String) -> Unit = {},
    onStartTripSharing: (destination: String, etaMinutes: Int, checkInMinutes: Int) -> Unit = { _, _, _ -> },
    onCheckInTripOk: () -> Unit = {},
    onEndTripSharing: () -> Unit = {},
    onDispatchCircleAlert: (note: String) -> Unit = {},
    onSendHazardReport: (HazardKind, HazardSeverity, String) -> Unit = { _, _, _ -> },
    onSendRescueTask: (String, String, String) -> Unit = { _, _, _ -> },
    initiallyExpandTrustedCircle: Boolean = true,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackToCommand() }

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings
    val context = LocalContext.current

    var inspectingPeer by remember { mutableStateOf<MeshPeerEntity?>(null) }
    var showGroupKeyDialog by remember { mutableStateOf(false) }
    var showQrIdentitySheet by remember { mutableStateOf(false) }
    var qrSheetInitialScanMode by remember { mutableStateOf(false) }
    var fieldDialog by remember { mutableStateOf<String?>(null) }
    var hazardKind by remember { mutableStateOf(HazardKind.FLOOD) }
    var hazardSeverity by remember { mutableStateOf(HazardSeverity.WARNING) }
    var fieldDetail by remember { mutableStateOf("") }
    var rescueZone by remember { mutableStateOf("") }
    val hazards = remember(meshState.messages) { FieldOperationsCodec.parseHazards(meshState.messages) }
    val rescueTasks = remember(meshState.messages) { FieldOperationsCodec.parseRescueTasks(meshState.messages) }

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
            .background(Color.Transparent)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .padding(bottom = if (dockVisible) FloatingDockReservedHeight else 10.dp)
            .testTag("mesh_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 1. Single-Priority Status Banner (RF-Silent > BLE Permissions > Battery Doze)
        if (isRfSilent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(colors.errorTint)
                    .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("mesh_rf_silent_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.BluetoothDisabled, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                Text(
                    text = strings.meshRfSilentBanner,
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
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.primaryTint)
                    .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.55f), AegisShapes.Pill)
                    .clickable {
                        runCatching {
                            context.startActivity(MeshForegroundService.batteryExemptionIntent(context))
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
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

        // 2. Sonar Peer Radar + QR Identity Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.CardHero)
                .background(AegisGradients.elevatedCard(colors))
                .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PeerRadarCanvas(
                    peers = meshState.peers,
                    isRfSilent = isRfSilent,
                    modifier = Modifier.size(82.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = meshState.localCallsign,
                                style = type.title.copy(fontWeight = FontWeight.Bold),
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = meshState.transportLabel,
                                style = type.log,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(AegisShapes.Capsule)
                                    .background(colors.primaryTint)
                                    .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.55f), AegisShapes.Capsule)
                                    .clickable {
                                        qrSheetInitialScanMode = false
                                        showQrIdentitySheet = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("mesh_open_qr_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCode2,
                                    contentDescription = "Show peer identity QR code",
                                    tint = colors.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = strings.meshQrId,
                                    style = type.log.copy(fontWeight = FontWeight.Bold),
                                    color = colors.primary,
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(AegisShapes.Capsule)
                                    .background(colors.secondaryTint)
                                    .border(AegisShapes.BorderWidth, colors.secondary.copy(alpha = 0.65f), AegisShapes.Capsule)
                                    .clickable {
                                        qrSheetInitialScanMode = true
                                        showQrIdentitySheet = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("mesh_scan_qr_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = strings.meshScanQr,
                                    tint = colors.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = strings.meshScanQr,
                                    style = type.log.copy(fontWeight = FontWeight.Bold),
                                    color = colors.secondary,
                                )
                            }
                        }
                    }

                    if (meshState.peers.isEmpty()) {
                        Text(
                            text = if (isRfSilent) strings.meshRadiosSilenced else strings.meshListeningHint,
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
                                text = "+${meshState.peers.size - 2} more nearby peers",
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
                    .clip(AegisShapes.Capsule)
                    .background(colors.surfaceBase.copy(alpha = 0.72f))
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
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
                    modifier = Modifier.size(14.dp),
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

        // 3. Segmented Channel Selector Bar (Public / Group / Direct)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.Capsule)
                .background(colors.surfaceContainerLow)
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MeshChannel.entries.forEach { ch ->
                val selected = meshState.selectedChannel == ch
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(AegisShapes.Capsule)
                        .background(if (selected) colors.primaryTint else Color.Transparent)
                        .then(
                            if (selected) Modifier.border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.55f), AegisShapes.Capsule)
                            else Modifier,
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
                        ch == MeshChannel.GROUP && meshState.groupPassphrase.isNotBlank() -> " • KEY"
                        ch == MeshChannel.DIRECT && meshState.selectedDirectPeerId != null -> " →${meshState.selectedDirectPeerId.takeLast(4)}"
                        else -> ""
                    }
                    val channelLabel = when (ch) {
                        MeshChannel.PUBLIC -> strings.meshChannelPublic
                        MeshChannel.GROUP -> strings.meshChannelGroup
                        MeshChannel.DIRECT -> strings.meshChannelDirect
                    }
                    Text(
                        text = "$channelLabel$suffix",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) colors.primary else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (meshState.selectedChannel == MeshChannel.GROUP) {
                IconButton(
                    onClick = { showGroupKeyDialog = true },
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(Icons.Filled.Key, contentDescription = "Set group passphrase", tint = colors.primary, modifier = Modifier.size(18.dp))
                }
            }
        }

        val channelProtection = when (meshState.selectedChannel) {
            MeshChannel.PUBLIC -> "PUBLIC CHANNEL • UNENCRYPTED BROADCAST"
            MeshChannel.GROUP -> if (meshState.groupPassphrase.length >= 12) "GROUP CHANNEL • CHACHA20 ENCRYPTED" else "GROUP LOCKED • SET 12+ CHAR PASSPHRASE"
            MeshChannel.DIRECT -> {
                val peer = meshState.peers.firstOrNull { it.peerId == meshState.selectedDirectPeerId }
                when {
                    peer == null -> "DIRECT • TAP A PEER TO SELECT"
                    !peer.verified -> "DIRECT LOCKED • VERIFY PEER SAS CODE"
                    else -> "DIRECT • E2EE TO VERIFIED PEER"
                }
            }
        }
        Text(
            text = channelProtection,
            style = type.log.copy(fontWeight = FontWeight.Bold),
            color = if (meshState.selectedChannel == MeshChannel.PUBLIC) colors.warning else colors.secondary,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .testTag("mesh_channel_security_status"),
        )

        // 4. Trusted Circle & Trip Safety + Detected Nearby SOS Alerts + DTN Message Feed
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("mesh_message_feed"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "field_operations") {
                FieldOperationsCard(
                    hazardCount = hazards.size,
                    rescueCount = rescueTasks.size,
                    enabled = meshState.allowFieldReports && !isRfSilent,
                    onReportHazard = {
                        fieldDialog = "hazard"
                        fieldDetail = ""
                    },
                    onCreateRescue = {
                        fieldDialog = "rescue"
                        fieldDetail = ""
                        rescueZone = ""
                    },
                )
            }
            if (hazards.isNotEmpty()) {
                item(key = "hazard_heading") { FieldOpsSectionHeading("LIVE HAZARDS", "${hazards.size} mesh reports") }
                items(hazards.take(12), key = { "hazard_${it.messageId}" }) { report ->
                    FieldOpsReportCard(
                        title = report.kind.label,
                        subtitle = "${report.severity.label} • ${report.senderId.takeLast(6).uppercase()} • ${if (report.latitude != null) "LOCATION" else "NO LOCATION"}",
                        detail = report.detail,
                        accent = when (report.severity) {
                            HazardSeverity.DANGER -> colors.error
                            HazardSeverity.WARNING -> colors.warning
                            HazardSeverity.INFO -> colors.secondary
                        },
                    )
                }
            }
            if (rescueTasks.isNotEmpty()) {
                item(key = "rescue_heading") { FieldOpsSectionHeading("SEARCH & RESCUE", "${rescueTasks.size} updates") }
                items(rescueTasks.take(8), key = { "rescue_${it.messageId}" }) { report ->
                    RescueTaskCard(report) { status ->
                        onSendRescueTask(status, report.zone, report.detail)
                    }
                }
            }
            item(key = "trusted_circle_trip_card") {
                TrustedCircleTripCard(
                    contacts = meshState.trustedContacts,
                    tripSession = meshState.tripSession,
                    checkInState = meshState.checkInState,
                    localInviteUri = meshState.localInviteUri.ifBlank {
                        meshState.localQrPayload.ifBlank { "aegis0://invite?callsign=${meshState.localCallsign}" }
                    },
                    isRfSilent = isRfSilent,
                    initiallyExpanded = initiallyExpandTrustedCircle,
                    onAddContactByInvite = onAddTrustedContactByInvite,
                    onRemoveContact = onRemoveTrustedContact,
                    onToggleContactLocationShare = onToggleTrustedContactLocation,
                    onStartTripSharing = onStartTripSharing,
                    onCheckInTripOk = onCheckInTripOk,
                    onEndTripSharing = onEndTripSharing,
                    onDispatchCircleAlert = onDispatchCircleAlert,
                    onLocationPermissionResult = { onPermissionsUpdated() },
                )
            }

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
                            text = strings.meshFeedEmpty,
                            style = type.label,
                            color = colors.textSecondary,
                        )
                    }
                }
            } else {
                items(meshState.messages, key = { it.msgId }) { msg ->
                    MeshMessageCard(msg = msg)
                }
            }
        }

        // 5. Unified SOS Control Card (Single Slide-to-Confirm Beacon — No Duplicate Button Stack)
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

        // 6. Floating DTN Message Composer Bar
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
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (meshState.includeLocation) colors.secondaryTint else colors.surfaceContainerLow)
                    .border(
                        AegisShapes.BorderWidth,
                        if (meshState.includeLocation) colors.secondary else colors.outlineSubtle,
                        CircleShape,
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
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(AegisShapes.Capsule)
                    .background(colors.surfaceElevated)
                    .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.Capsule)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (meshState.composerText.isEmpty()) {
                    Text(strings.meshComposerHint, style = type.label, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    .size(52.dp)
                    .clip(CircleShape)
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

    if (showQrIdentitySheet) {
        PeerQrIdentitySheet(
            callsign = meshState.localCallsign,
            transportLabel = meshState.transportLabel,
            qrPayload = meshState.localQrPayload.ifBlank {
                meshState.localInviteUri.ifBlank { "aegis0://peer?callsign=${meshState.localCallsign}" }
            },
            initialScanMode = qrSheetInitialScanMode,
            computeSasForPeer = computeSasForPeer,
            onFriendVerifiedAndAdded = { uri, name, role ->
                onAddTrustedContactByInvite(uri, name, role)
            },
            onDismiss = { showQrIdentitySheet = false },
        )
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

    fieldDialog?.let { dialog ->
        val isHazard = dialog == "hazard"
        AlertDialog(
            onDismissRequest = { fieldDialog = null },
            title = { Text(if (isHazard) "REPORT A HAZARD" else "SEARCH & RESCUE TASK") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isHazard) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HazardKind.entries.forEach { kind ->
                                TextButton(onClick = { hazardKind = kind }) {
                                    Text(if (hazardKind == kind) "• ${kind.label}" else kind.label, maxLines = 1)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HazardSeverity.entries.forEach { severity ->
                                TextButton(onClick = { hazardSeverity = severity }) {
                                    Text(if (hazardSeverity == severity) "• ${severity.label}" else severity.label)
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = rescueZone,
                            onValueChange = { rescueZone = it.take(48) },
                            label = { Text("Search zone / callsign") },
                            singleLine = true,
                        )
                    }
                    OutlinedTextField(
                        value = fieldDetail,
                        onValueChange = { fieldDetail = it.take(110) },
                        label = { Text(if (isHazard) "What is happening?" else "Task update / safe description") },
                        minLines = 2,
                    )
                    Text(
                        if (isHazard) "Broadcast via mesh with your latest GNSS fix when available. Reports are observations, not verified ground truth."
                        else "Sent to the configured encrypted group. Avoid names or sensitive personal details.",
                        style = type.log,
                        color = colors.textSecondary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = fieldDetail.isNotBlank() && (isHazard || rescueZone.isNotBlank()),
                    onClick = {
                        if (isHazard) onSendHazardReport(hazardKind, hazardSeverity, fieldDetail.trim())
                        else onSendRescueTask("OPEN", rescueZone.trim(), fieldDetail.trim())
                        fieldDialog = null
                    },
                ) { Text(if (isHazard) "QUEUE REPORT" else "QUEUE TASK") }
            },
            dismissButton = { TextButton(onClick = { fieldDialog = null }) { Text("CANCEL") } },
        )
    }
}

@Composable
private fun FieldOperationsCard(
    hazardCount: Int,
    rescueCount: Int,
    enabled: Boolean,
    onReportHazard: () -> Unit,
    onCreateRescue: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Column(
        modifier = Modifier.fillMaxWidth().clip(AegisShapes.CardHero)
            .background(Brush.horizontalGradient(listOf(colors.surfaceContainerHigh, colors.surfaceContainerLow)))
            .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning)
            Column(modifier = Modifier.weight(1f)) {
                Text("COMMUNITY DISASTER MESH", style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                Text("$hazardCount hazards • $rescueCount rescue updates", style = type.log, color = colors.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReportHazard, enabled = enabled, modifier = Modifier.weight(1f)) { Text("REPORT HAZARD") }
            OutlinedButton(onClick = onCreateRescue, enabled = enabled, modifier = Modifier.weight(1f)) { Text("RESCUE TASK") }
        }
        if (!enabled) Text("Enable radio and configure mesh to send field reports.", style = type.log, color = colors.textSecondary)
    }
}

@Composable
private fun FieldOpsSectionHeading(title: String, count: String) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = colors.primary)
        Text(count, style = type.log, color = colors.textSecondary)
    }
}

@Composable
private fun FieldOpsReportCard(title: String, subtitle: String, detail: String, accent: Color) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Column(
        Modifier.fillMaxWidth().clip(AegisShapes.BentoTile).background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, accent.copy(alpha = 0.55f), AegisShapes.BentoTile).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = type.label.copy(fontWeight = FontWeight.Bold), color = accent)
        Text(subtitle, style = type.log, color = colors.textSecondary)
        Text(detail, style = type.body, color = colors.textPrimary)
    }
}

@Composable
private fun RescueTaskCard(report: com.example.mesh.RescueTaskReport, onUpdate: (String) -> Unit) {
    val colors = AegisTheme.colors
    Column(
        Modifier.fillMaxWidth().clip(AegisShapes.BentoTile).background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.55f), AegisShapes.BentoTile).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("${report.status} • ${report.zone.ifBlank { "FIELD TASK" }}", style = AegisTheme.typography.label.copy(fontWeight = FontWeight.Bold), color = colors.primary)
        Text("${report.senderId.takeLast(6).uppercase()} • ${if (report.latitude != null) "LOCATION ATTACHED" else "NO LOCATION"}", style = AegisTheme.typography.log, color = colors.textSecondary)
        Text(report.detail, style = AegisTheme.typography.body, color = colors.textPrimary)
        if (!report.status.equals("RESOLVED", ignoreCase = true)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onUpdate("ACTIVE") }, modifier = Modifier.weight(1f)) { Text("TAKE TASK") }
                OutlinedButton(onClick = { onUpdate("RESOLVED") }, modifier = Modifier.weight(1f)) { Text("RESOLVED") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeerQrIdentitySheet(
    callsign: String,
    transportLabel: String,
    qrPayload: String,
    initialScanMode: Boolean = false,
    computeSasForPeer: (publicKeyHex: String) -> String? = { null },
    onFriendVerifiedAndAdded: (inviteUri: String, customName: String?, role: String) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var copied by remember { mutableStateOf(false) }
    var isScanMode by remember(initialScanMode) { mutableStateOf(initialScanMode) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.textPrimary,
        shape = AegisShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag("mesh_qr_identity_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "OFFLINE IDENTITY EXCHANGE",
                style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                color = colors.primary,
            )
            Text(
                text = if (isScanMode) "Scan Friend's QR ID" else stringResource(id = R.string.peer_qr_title),
                style = type.heading,
                color = colors.textPrimary,
            )
            Text(
                text = "$callsign • $transportLabel",
                style = type.log,
                color = colors.secondary,
            )

            // Segmented Switcher: MY QR ID vs SCAN FRIEND QR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Capsule)
                    .background(colors.surfaceBase)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(AegisShapes.Capsule)
                        .background(if (!isScanMode) colors.primaryTint else Color.Transparent)
                        .clickable { isScanMode = false }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("qr_sheet_tab_my_qr"),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCode2,
                            contentDescription = null,
                            tint = if (!isScanMode) colors.primary else colors.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "MY QR ID",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = if (!isScanMode) colors.primary else colors.textSecondary,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(AegisShapes.Capsule)
                        .background(if (isScanMode) colors.secondaryTint else Color.Transparent)
                        .clickable { isScanMode = true }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("qr_sheet_tab_scan_qr"),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = null,
                            tint = if (isScanMode) colors.secondary else colors.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "SCAN FRIEND QR",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = if (isScanMode) colors.secondary else colors.textSecondary,
                        )
                    }
                }
            }

            if (!isScanMode) {
                QrMatrixCanvas(
                    payload = qrPayload,
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .widthIn(max = 260.dp),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.Pill)
                        .background(colors.surfaceBase)
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                        .padding(10.dp),
                ) {
                    Text(
                        text = qrPayload,
                        style = type.log,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(qrPayload))
                            copied = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                        shape = AegisShapes.Capsule,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("mesh_copy_qr_payload_button"),
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (copied) "  Copied!" else "  Copy Identity URI",
                            style = type.label.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    Button(
                        onClick = { isScanMode = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.secondary,
                            contentColor = colors.onPrimary,
                        ),
                        shape = AegisShapes.Capsule,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("mesh_switch_to_scan_qr_button"),
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = "  Scan Friend QR",
                            style = type.label.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            } else {
                AegisQrScannerPanel(
                    computeSasForPeer = computeSasForPeer,
                    onFriendVerifiedAndAdded = { uri, customName, role ->
                        onFriendVerifiedAndAdded(uri, customName, role)
                    },
                )
            }

            OutlinedButton(
                onClick = onDismiss,
                shape = AegisShapes.Capsule,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("mesh_qr_sheet_close_button"),
            ) {
                Text("Close", style = type.label.copy(fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun PeerRadarCanvas(
    peers: List<MeshPeerEntity>,
    isRfSilent: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val reducedMotion = AegisTheme.reducedMotion
    val infinite = rememberInfiniteTransition(label = "radar_sweep")
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "radar_angle",
    )

    Canvas(modifier = modifier) {
        if (size.minDimension <= 6f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = (size.minDimension / 2f - 3f).coerceAtLeast(1f)

        // Subtle radar backdrop disc
        drawCircle(
            color = colors.surfaceBase.copy(alpha = 0.85f),
            radius = maxR,
            center = Offset(cx, cy),
        )
        // Crosshairs
        drawLine(colors.outlineSubtle.copy(alpha = 0.45f), Offset(cx - maxR, cy), Offset(cx + maxR, cy), 1f)
        drawLine(colors.outlineSubtle.copy(alpha = 0.45f), Offset(cx, cy - maxR), Offset(cx, cy + maxR), 1f)

        listOf(1f, 0.66f, 0.33f).forEach { ratio ->
            drawCircle(
                color = colors.outlineHighlight.copy(alpha = 0.65f),
                radius = maxR * ratio,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // Animated sonar sweep line when radios are active
        if (!isRfSilent && !reducedMotion) {
            rotate(degrees = sweepAngle, pivot = Offset(cx, cy)) {
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(colors.primary.copy(alpha = 0.75f), Color.Transparent),
                        start = Offset(cx, cy - maxR),
                        end = Offset(cx, cy),
                    ),
                    start = Offset(cx, cy),
                    end = Offset(cx, cy - maxR),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }

        // Self node center dot
        drawCircle(color = colors.primary.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = colors.primary, radius = 3.5.dp.toPx(), center = Offset(cx, cy))

        val now = System.currentTimeMillis()
        peers.forEachIndexed { idx, peer ->
            val stale = (now - peer.lastSeenMs) > 10 * 60 * 1000L
            val normDist = (((-peer.lastRssi) - 40f) / 60f).coerceIn(0.18f, 0.90f)
            val angleRad = (idx * 137.5) * Math.PI / 180.0
            val px = cx + (maxR * normDist * cos(angleRad)).toFloat()
            val py = cy + (maxR * normDist * sin(angleRad)).toFloat()
            val peerColor = when {
                stale -> colors.textSecondary
                peer.verified -> colors.secondary
                else -> colors.primary
            }
            drawCircle(color = peerColor.copy(alpha = 0.26f), radius = 7.dp.toPx(), center = Offset(px, py))
            drawCircle(color = peerColor, radius = 4.dp.toPx(), center = Offset(px, py))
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
            .defaultMinSize(minHeight = 42.dp)
            .clip(AegisShapes.Pill)
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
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
                modifier = Modifier.size(15.dp),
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
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val isSos = msg.payloadText.startsWith("[SOS")
    val displayText = FieldOperationsCodec.displayText(msg.payloadText)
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
                style = type.log.copy(fontWeight = FontWeight.Bold),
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
            text = displayText,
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
    val reducedMotion = AegisTheme.reducedMotion
    var rawOffsetX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val animatedOffsetX by animateFloatAsState(
        targetValue = rawOffsetX,
        animationSpec = AegisMotion.spatialSpring(reducedMotion),
        label = "sos_slider_offset",
    )
    val displayOffset = if (dragging) rawOffsetX else animatedOffsetX

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(AegisShapes.Capsule)
            .background(if (enabled) colors.errorTint else colors.surfaceContainerHigh)
            .border(
                1.2.dp,
                if (enabled) colors.error else colors.outlineSubtle,
                AegisShapes.Capsule,
            )
            .testTag("sos_slide_track"),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val thumbSizePx = with(density) { 54.dp.toPx() }
        val maxDragPx = (with(density) { maxWidth.toPx() } - thumbSizePx - with(density) { 8.dp.toPx() }).coerceAtLeast(1f)
        val fraction = (displayOffset / maxDragPx).coerceIn(0f, 1f)

        // Progressive crimson fill trail behind thumb
        if (enabled && fraction > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((fraction + 0.14f).coerceAtMost(1f))
                    .height(62.dp)
                    .background(colors.error.copy(alpha = 0.25f)),
            )
        }

        Text(
            text = if (enabled) "SLIDE → BROADCAST SOS" else "SOS BLOCKED (RF-SILENT ON)",
            style = type.label.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
            color = if (enabled) colors.error else colors.textSecondary,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(start = 28.dp),
        )

        Box(
            modifier = Modifier
                .padding(start = 4.dp)
                .offset { IntOffset(displayOffset.roundToInt(), 0) }
                .size(54.dp)
                .clip(CircleShape)
                .background(if (enabled) colors.error else colors.outlineSubtle)
                .pointerInput(enabled, maxDragPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            if (rawOffsetX >= maxDragPx * 0.80f) {
                                onConfirmed()
                            }
                            rawOffsetX = 0f
                        },
                        onDragCancel = {
                            dragging = false
                            rawOffsetX = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            rawOffsetX = (rawOffsetX + dragAmount).coerceIn(0f, maxDragPx)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Slide to arm SOS beacon",
                tint = colors.onPrimary,
                modifier = Modifier.size(22.dp),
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
                if (enabled) colors.error.copy(alpha = 0.50f) else colors.outlineSubtle,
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
                        .clip(AegisShapes.Capsule)
                        .background(if (isSelected) colors.errorTint else colors.surfaceContainerHigh)
                        .border(
                            AegisShapes.BorderWidth,
                            if (isSelected) colors.error else colors.outlineSubtle,
                            AegisShapes.Capsule,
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
                .background(colors.surfaceBase)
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
            .border(1.5.dp, colors.error, AegisShapes.BentoTile)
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
                shape = AegisShapes.Capsule,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("cancel_sos_button"),
            ) {
                Text("CANCEL SOS", fontWeight = FontWeight.Bold)
            }
            if (emergencyDialAvailable) {
                OutlinedButton(
                    onClick = onCallEmergency,
                    shape = AegisShapes.Capsule,
                    modifier = Modifier.defaultMinSize(minHeight = 52.dp),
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
                localQrPayload = "aegis0://peer?id=9f2a&pub=0123456789abcdef",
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
