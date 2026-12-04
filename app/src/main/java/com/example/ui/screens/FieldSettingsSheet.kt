package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hal.CoordinateFormat
import com.example.ui.state.AegisShellState
import com.example.ui.state.PowerProfile
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import java.util.Locale

@Composable
fun FieldSettingsSheet(
    state: AegisShellState,
    coordinateFormat: CoordinateFormat,
    onBack: () -> Unit,
    onToggleImperialUnits: () -> Unit,
    onCycleCoordinateFormat: () -> Unit,
    onToggleNightRed: () -> Unit,
    onSelectPowerProfile: (PowerProfile) -> Unit,
    onOpenProvisioning: () -> Unit,
    onToggleFlagSecure: () -> Unit,
    onConfigurePins: (normalPin: String, duressPin: String?) -> Unit,
    onClearPins: () -> Unit,
    onExecutePanicWipe: (wipeAssets: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var showPinDialog by remember { mutableStateOf(false) }
    var showPanicDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("field_settings_sheet"),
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
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh)
                    .testTag("settings_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SYSTEM CONFIGURATION",
                    style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = colors.primary,
                )
                Text(
                    text = stringResource(id = R.string.settings_title),
                    style = type.heading,
                    color = colors.textPrimary,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Units & Coordinates
            item {
                SettingsSectionCard(title = "UNITS & NAVIGATION") {
                    SettingsToggleRow(
                        icon = Icons.Filled.Straighten,
                        title = "Measurement Units",
                        subtitle = if (state.useImperialUnits) "Imperial (ft, mi, inHg)" else "Metric (m, km, hPa)",
                        checked = state.useImperialUnits,
                        trailingBadge = if (state.useImperialUnits) "IMP" else "MET",
                        testTag = "settings_units_toggle",
                        onToggle = onToggleImperialUnits,
                    )
                    SettingsActionRow(
                        icon = Icons.Filled.GpsFixed,
                        title = "Coordinate Format",
                        subtitle = "Active: ${coordinateFormat.shortLabel} (tap to cycle DD / DDM / UTM / MGRS)",
                        actionLabel = coordinateFormat.shortLabel,
                        testTag = "settings_coord_format_row",
                        onClick = onCycleCoordinateFormat,
                    )
                    SettingsActionRow(
                        icon = Icons.Filled.Language,
                        title = "System Locale",
                        subtitle = "App strings follow Android per-app language (${Locale.getDefault().displayLanguage})",
                        actionLabel = Locale.getDefault().language.uppercase(Locale.US),
                        testTag = "settings_locale_info",
                        onClick = {},
                    )
                }
            }

            // 2. Display & Power Endurance
            item {
                SettingsSectionCard(title = "OPTICS & POWER ENDURANCE") {
                    SettingsToggleRow(
                        icon = Icons.Filled.NightsStay,
                        title = "Night-Vision Red-Shift",
                        subtitle = "Preserves scotopic night vision (luminance ≤ #EF9A9A)",
                        checked = state.nightRedMode,
                        testTag = "settings_night_red_toggle",
                        onToggle = onToggleNightRed,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PowerProfile.entries.forEach { profile ->
                            val selected = state.powerProfile == profile
                            val shape = if (selected) AegisShapes.MorphedActive else AegisShapes.Pill
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(shape)
                                    .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
                                    .border(
                                        AegisShapes.BorderWidth,
                                        if (selected) colors.primary else colors.outlineSubtle,
                                        shape,
                                    )
                                    .clickable { onSelectPowerProfile(profile) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .testTag("settings_power_${profile.name.lowercase()}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = if (selected) colors.primary else colors.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = profile.name.lowercase().replaceFirstChar { it.uppercase() },
                                    style = type.log.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) colors.primary else colors.textPrimary,
                                )
                                Text(
                                    text = profile.gnssIntervalLabel,
                                    style = type.log.copy(fontSize = 10.sp),
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // 3. Offline Assets
            item {
                SettingsSectionCard(title = "OFFLINE PACKS & MODELS") {
                    SettingsActionRow(
                        icon = Icons.Filled.VerifiedUser,
                        title = "Offline Provisioning Checklist",
                        subtitle = "Verify SHA-256 hashes, download Gemma 4, or import maps & manuals",
                        actionLabel = "Open",
                        testTag = "settings_open_provisioning",
                        onClick = {
                            onBack()
                            onOpenProvisioning()
                        },
                    )
                }
            }

            // 4. Security Hardening
            item {
                SettingsSectionCard(title = "SECURITY & VAULT HARDENING") {
                    SettingsToggleRow(
                        icon = Icons.Filled.Security,
                        title = "Screen Shield (FLAG_SECURE)",
                        subtitle = "Block screenshots, screen recording, and recents thumbnails",
                        checked = state.flagSecureEnabled,
                        testTag = "settings_flag_secure_toggle",
                        onToggle = onToggleFlagSecure,
                    )
                    SettingsActionRow(
                        icon = Icons.Filled.Lock,
                        title = "Tactical Vault & Duress PIN",
                        subtitle = when {
                            state.isDuressMode -> "Duress decoy vault active"
                            state.hasLockPinConfigured -> "PIN lock armed on app launch"
                            else -> "Not configured — set optional Normal & Duress PIN"
                        },
                        actionLabel = if (state.hasLockPinConfigured) "Manage" else "Set PIN",
                        testTag = "settings_pin_config_button",
                        onClick = { showPinDialog = true },
                    )
                    OutlinedButton(
                        onClick = { showPanicDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("settings_panic_wipe_button"),
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Emergency Panic Wipe", style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.error)
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        SettingsPinDialog(
            hasPin = state.hasLockPinConfigured,
            onDismiss = { showPinDialog = false },
            onSave = { normal, duress ->
                onConfigurePins(normal, duress)
                showPinDialog = false
            },
            onClear = {
                onClearPins()
                showPinDialog = false
            },
        )
    }

    if (showPanicDialog) {
        SettingsPanicWipeDialog(
            onDismiss = { showPanicDialog = false },
            onConfirm = { wipeAssets ->
                showPanicDialog = false
                onExecutePanicWipe(wipeAssets)
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.CardHero)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.CardHero)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = colors.primary,
        )
        content()
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    trailingBadge: String? = null,
    testTag: String,
    onToggle: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(AegisShapes.Pill)
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            Text(subtitle, style = type.log, color = colors.textSecondary)
        }
        if (trailingBadge != null) {
            Text(
                text = trailingBadge,
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = colors.primary,
            )
        }
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(AegisShapes.Pill)
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            Text(subtitle, style = type.log, color = colors.textSecondary)
        }
        Box(
            modifier = Modifier
                .clip(AegisShapes.Capsule)
                .background(colors.primaryTint)
                .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.45f), AegisShapes.Capsule)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(actionLabel, style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.primary)
        }
    }
}

@Composable
private fun SettingsPinDialog(
    hasPin: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit,
    onClear: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var normalPin by remember { mutableStateOf("") }
    var duressPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        title = { Text("Configure Vault PINs", style = type.heading, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Normal PIN unlocks your encrypted local data. Optional Duress PIN opens an empty decoy vault.",
                    style = type.label,
                    color = colors.textSecondary,
                )
                OutlinedTextField(
                    value = normalPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) normalPin = it },
                    label = { Text("Normal PIN (4-12 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = duressPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) duressPin = it },
                    label = { Text("Duress PIN (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(normalPin, duressPin.takeIf { it.length >= 4 }) },
                enabled = normalPin.length >= 4 && (duressPin.isEmpty() || (duressPin.length >= 4 && duressPin != normalPin)),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
            ) {
                Text("Save PIN")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasPin) {
                    TextButton(onClick = onClear) { Text("Disable", color = colors.error) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun SettingsPanicWipeDialog(
    onDismiss: () -> Unit,
    onConfirm: (Boolean) -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var wipeLargeAssets by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        title = { Text("Confirm Panic Wipe", style = type.heading, color = colors.error) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Irreversibly erases waypoints, tracks, mesh keys, messages, RF logs, and PIN hashes.",
                    style = type.body,
                    color = colors.textPrimary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = wipeLargeAssets, onCheckedChange = { wipeLargeAssets = it })
                    Text("Also delete large AI models & map packs", style = type.label, color = colors.textSecondary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(wipeLargeAssets) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            ) {
                Text("WIPE NOW")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
