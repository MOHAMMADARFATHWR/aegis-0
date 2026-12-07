package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddModerator
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.VerifiedUser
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.hal.CheckInTimerState
import com.example.mesh.AlertReceiptStatus
import com.example.mesh.TripSafetySession
import com.example.mesh.TrustedContact
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrustedCircleTripCard(
    contacts: List<TrustedContact>,
    tripSession: TripSafetySession,
    checkInState: CheckInTimerState,
    localInviteUri: String,
    isRfSilent: Boolean,
    initiallyExpanded: Boolean = true,
    onAddContactByInvite: (inviteUri: String, customName: String?, role: String) -> Unit,
    onRemoveContact: (peerIdHex: String) -> Unit,
    onToggleContactLocationShare: (peerIdHex: String) -> Unit,
    onStartTripSharing: (destination: String, etaMinutes: Int, checkInMinutes: Int) -> Unit,
    onCheckInTripOk: () -> Unit,
    onEndTripSharing: () -> Unit,
    onDispatchCircleAlert: (note: String) -> Unit,
    onLocationPermissionResult: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val context = LocalContext.current

    var expanded by remember { mutableStateOf(initiallyExpanded) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var tripDestinationInput by remember(tripSession.destinationLabel) {
        mutableStateOf(tripSession.destinationLabel.ifBlank { "Home / Basecamp" })
    }
    var selectedEtaMin by remember { mutableIntStateOf(60) }
    var selectedCheckInMin by remember { mutableIntStateOf(30) }

    var hasLocationPermission by remember {
        mutableStateOf(
            runCatching {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(true),
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        onLocationPermissionResult(granted)
    }

    val verifiedReceiptCount = remember(contacts) {
        contacts.count { it.lastAlertStatus == AlertReceiptStatus.VERIFIED_ACK_RECEIVED }
    }
    val queuedOrRelayedCount = remember(contacts) {
        contacts.count {
            it.lastAlertStatus == AlertReceiptStatus.QUEUED_OFFLINE ||
                it.lastAlertStatus == AlertReceiptStatus.RELAYED_UNCONFIRMED
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AegisShapes.CardHero)
            .background(
                Brush.verticalGradient(
                    listOf(colors.surfaceElevated, colors.surfaceContainerLow),
                ),
            )
            .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
            .padding(12.dp)
            .testTag("trusted_circle_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .testTag("trusted_circle_toggle_expand"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column {
                    Text(
                        text = "TRUSTED CIRCLE & TRIP SAFETY",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                    )
                    Text(
                        text = buildString {
                            append("${contacts.size} contact${if (contacts.size == 1) "" else "s"}")
                            if (verifiedReceiptCount > 0) append(" • $verifiedReceiptCount verified ACK")
                            if (queuedOrRelayedCount > 0) append(" • $queuedOrRelayedCount queued/unconfirmed")
                        },
                        style = type.log,
                        color = colors.textSecondary,
                    )
                }
            }

            // Live Check-In Status Pill
            val (checkInLabel, checkInTint, checkInBg) = when (checkInState) {
                is CheckInTimerState.Armed -> Triple(
                    "CHECK-IN ${(checkInState.remainingSeconds / 60).coerceAtLeast(1)}m",
                    colors.secondary,
                    colors.secondaryTint,
                )
                is CheckInTimerState.GraceAlarm -> Triple(
                    "ALARM ${checkInState.graceSecondsLeft}s!",
                    colors.error,
                    colors.errorTint,
                )
                is CheckInTimerState.EscalatedToSos -> Triple(
                    "SOS ESCALATED",
                    colors.error,
                    colors.errorTint,
                )
                is CheckInTimerState.EscalationBlockedRfSilent -> Triple(
                    "RF-SILENT BLOCKED",
                    colors.warning,
                    colors.warningTint,
                )
                CheckInTimerState.Inactive -> Triple(
                    if (tripSession.isActive) "TRIP ACTIVE" else "READY",
                    colors.primary,
                    colors.primaryTint,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(AegisShapes.Capsule)
                        .background(checkInBg)
                        .border(AegisShapes.BorderWidth, checkInTint.copy(alpha = 0.55f), AegisShapes.Capsule)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("trusted_circle_checkin_badge"),
                ) {
                    Text(
                        text = checkInLabel,
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = checkInTint,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse Trusted Circle" else "Expand Trusted Circle",
                    tint = colors.textSecondary,
                )
            }
        }

        if (expanded) {
            // Location permission banner if not granted
            if (!hasLocationPermission) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.BentoTile)
                        .background(colors.warningTint)
                        .border(AegisShapes.BorderWidth, colors.warning, AegisShapes.BentoTile)
                        .padding(10.dp)
                        .testTag("trusted_circle_location_permission_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Location permission required to attach live coordinates to trip check-ins.",
                        style = type.log,
                        color = colors.warning,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        },
                        modifier = Modifier.testTag("trusted_circle_grant_location_button"),
                    ) {
                        Text("Grant", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                    }
                }
            }

            // Trip Sharing & Check-In Timer Section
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ShareLocation,
                            contentDescription = null,
                            tint = colors.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (tripSession.isActive) {
                                "ACTIVE TRIP: ${tripSession.destinationLabel.uppercase()}"
                            } else {
                                "TRIP SHARING & CHECK-IN TIMER"
                            },
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.secondary,
                        )
                    }
                    Text(
                        text = "E2EE X25519 + DTN Queue",
                        style = type.log,
                        color = colors.textSecondary,
                    )
                }

                if (!tripSession.isActive) {
                    OutlinedTextField(
                        value = tripDestinationInput,
                        onValueChange = { tripDestinationInput = it.take(48) },
                        label = { Text("Trip Destination / Route Note") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trip_destination_input"),
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(30, 60, 120).forEach { eta ->
                            SmallOptionChip(
                                label = "ETA ${eta}m",
                                selected = selectedEtaMin == eta,
                                onClick = { selectedEtaMin = eta },
                                tag = "trip_eta_chip_$eta",
                            )
                        }
                        listOf(15, 30, 60).forEach { interval ->
                            SmallOptionChip(
                                label = "Check-In ${interval}m",
                                selected = selectedCheckInMin == interval,
                                onClick = { selectedCheckInMin = interval },
                                tag = "trip_checkin_chip_$interval",
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                onStartTripSharing(
                                    tripDestinationInput.trim().ifBlank { "Field Route" },
                                    selectedEtaMin,
                                    selectedCheckInMin,
                                )
                            },
                            shape = AegisShapes.Capsule,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.secondary,
                                contentColor = colors.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                                .testTag("trip_start_sharing_button"),
                        ) {
                            Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("  Start Trip & Timer", style = type.log.copy(fontWeight = FontWeight.Bold))
                        }

                        OutlinedButton(
                            onClick = {
                                onDispatchCircleAlert("URGENT: Need Trusted Circle check-in / assistance")
                            },
                            enabled = !isRfSilent && contacts.isNotEmpty(),
                            shape = AegisShapes.Capsule,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 46.dp)
                                .testTag("trusted_circle_send_alert_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = colors.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Text("  Alert Circle", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                        }
                    }
                } else {
                    Text(
                        text = tripSession.lastStatusSummary,
                        style = type.log,
                        color = colors.textPrimary,
                        modifier = Modifier.testTag("trip_active_status_summary"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onCheckInTripOk,
                            shape = AegisShapes.Capsule,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.secondary,
                                contentColor = colors.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                                .testTag("trip_checkin_ok_button"),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("  I'm OK • Share Fix", style = type.log.copy(fontWeight = FontWeight.Bold))
                        }

                        OutlinedButton(
                            onClick = onEndTripSharing,
                            shape = AegisShapes.Capsule,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 46.dp)
                                .testTag("trip_end_button"),
                        ) {
                            Text("Arrived / End", style = type.log.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }

            // Trusted Contacts Header + Invite Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TRUSTED CONTACTS & RECEIPT STATUS",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.textSecondary,
                )
                OutlinedButton(
                    onClick = { showInviteDialog = true },
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .testTag("trusted_circle_open_invite_button"),
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text("  Invite / Add", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
            }

            if (contacts.isEmpty()) {
                Text(
                    text = "No trusted contacts yet. Tap 'Invite / Add' to share your cryptographic invite URI or import a contact's offline key.",
                    style = type.log,
                    color = colors.textSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    contacts.forEach { contact ->
                        TrustedContactRow(
                            contact = contact,
                            onToggleLocation = { onToggleContactLocationShare(contact.peerIdHex) },
                            onRemove = { onRemoveContact(contact.peerIdHex) },
                        )
                    }
                }
            }
        }
    }

    if (showInviteDialog) {
        TrustedCircleInviteDialog(
            localInviteUri = localInviteUri,
            onDismiss = { showInviteDialog = false },
            onImportInvite = { uri, customName, role ->
                onAddContactByInvite(uri, customName, role)
                showInviteDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrustedContactRow(
    contact: TrustedContact,
    onToggleLocation: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    val (receiptTint, receiptBg) = when (contact.lastAlertStatus) {
        AlertReceiptStatus.VERIFIED_ACK_RECEIVED -> colors.secondary to colors.secondaryTint
        AlertReceiptStatus.RELAYED_UNCONFIRMED -> colors.primary to colors.primaryTint
        AlertReceiptStatus.QUEUED_OFFLINE -> colors.warning to colors.warningTint
        AlertReceiptStatus.BLOCKED_RF_SILENT_OR_UNVERIFIED -> colors.error to colors.errorTint
        AlertReceiptStatus.NONE -> colors.textSecondary to colors.surfaceContainerHigh
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
            .padding(10.dp)
            .testTag("trusted_circle_contact_${contact.peerIdHex}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    imageVector = if (contact.sasVerified) Icons.Filled.VerifiedUser else Icons.Filled.AddModerator,
                    contentDescription = null,
                    tint = if (contact.sasVerified) colors.secondary else colors.warning,
                    modifier = Modifier.size(16.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${contact.displayName} (${contact.roleLabel})",
                        style = type.label.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Node ${contact.peerIdHex.takeLast(6).uppercase()} • ${if (contact.sasVerified) "E2EE SAS Verified" else "SAS Unverified"}",
                        style = type.log,
                        color = colors.textSecondary,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onToggleLocation,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("trusted_circle_toggle_loc_${contact.peerIdHex}"),
                ) {
                    Icon(
                        imageVector = if (contact.shareTripLocation) Icons.Filled.LocationOn else Icons.Filled.LocationOff,
                        contentDescription = if (contact.shareTripLocation) "Location sharing enabled" else "Location sharing disabled",
                        tint = if (contact.shareTripLocation) colors.secondary else colors.textSecondary,
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("trusted_circle_remove_${contact.peerIdHex}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Remove contact",
                        tint = colors.error,
                    )
                }
            }
        }

        // Honest Receipt Badge — never claims delivery without verified ACK
        Box(
            modifier = Modifier
                .clip(AegisShapes.Capsule)
                .background(receiptBg)
                .border(AegisShapes.BorderWidth, receiptTint.copy(alpha = 0.5f), AegisShapes.Capsule)
                .padding(horizontal = 9.dp, vertical = 4.dp)
                .testTag("trusted_circle_receipt_${contact.peerIdHex}"),
        ) {
            Text(
                text = contact.lastAlertStatus.badgeLabel,
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = receiptTint,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrustedCircleInviteDialog(
    localInviteUri: String,
    onDismiss: () -> Unit,
    onImportInvite: (inviteUri: String, customName: String?, role: String) -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val clipboard = LocalClipboardManager.current

    var inviteUriInput by remember { mutableStateOf("") }
    var customNameInput by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf("Family") }
    var showQrScanner by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text("Trusted Circle Invitation", style = type.title, color = colors.primary)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "1. Share your offline cryptographic invite link with a trusted contact:",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.BentoTile)
                        .background(colors.surfaceContainerLow)
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = localInviteUri,
                        style = type.log,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { clipboard.setText(AnnotatedString(localInviteUri)) },
                        modifier = Modifier.testTag("trusted_circle_copy_own_invite"),
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy invite link", tint = colors.primary)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "2. Scan QR or import contact's invite URI:",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { showQrScanner = !showQrScanner },
                        modifier = Modifier.testTag("trusted_circle_scan_qr_button"),
                    ) {
                        Text(
                            text = if (showQrScanner) "Use URI Form" else "Scan Friend QR",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.secondary,
                        )
                    }
                }

                if (showQrScanner) {
                    AegisQrScannerPanel(
                        onFriendVerifiedAndAdded = { uri, customName, role ->
                            onImportInvite(uri, customName, role)
                        },
                    )
                } else {
                    OutlinedTextField(
                        value = inviteUriInput,
                        onValueChange = { inviteUriInput = it },
                        label = { Text("Paste aegis0://invite URI") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trusted_circle_invite_uri_input"),
                    )
                    OutlinedTextField(
                        value = customNameInput,
                        onValueChange = { customNameInput = it.take(36) },
                        label = { Text("Contact Name (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trusted_circle_invite_name_input"),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Family", "Partner", "Team", "Medic").forEach { role ->
                            SmallOptionChip(
                                label = role,
                                selected = selectedRole == role,
                                onClick = { selectedRole = role },
                                tag = "trusted_circle_role_$role",
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!showQrScanner) {
                Button(
                    onClick = {
                        onImportInvite(
                            inviteUriInput.trim(),
                            customNameInput.trim().takeIf { it.isNotBlank() },
                            selectedRole,
                        )
                    },
                    enabled = inviteUriInput.trim().startsWith("aegis0://"),
                    modifier = Modifier.testTag("trusted_circle_import_invite_button"),
                ) {
                    Text("Add to Trusted Circle")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun SmallOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String? = null,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(AegisShapes.Capsule)
            .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
            .border(
                AegisShapes.BorderWidth,
                if (selected) colors.primary else colors.outlineSubtle,
                AegisShapes.Capsule,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .let { if (tag != null) it.testTag(tag) else it },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = type.log.copy(fontWeight = FontWeight.Bold),
            color = if (selected) colors.primary else colors.textSecondary,
        )
    }
}
