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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Terminal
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hal.CoordinateFormat
import com.example.i18n.AegisLanguage
import com.example.i18n.AegisLocaleFormatter
import com.example.ui.components.AegisBackdrop
import com.example.ui.state.AegisShellState
import com.example.ui.state.AppOperatingMode
import com.example.ui.state.PowerProfile
import com.example.ui.theme.AegisGradients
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
    onSelectOperatingMode: (AppOperatingMode) -> Unit = {},
    onReopenModeSelector: () -> Unit = {},
    onSelectLanguage: (AegisLanguage) -> Unit = {},
    onToggleAiEnabled: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings
    var showPinDialog by remember { mutableStateOf(false) }
    var showPanicDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("field_settings_sheet"),
    ) {
        AegisBackdrop(
            operatingMode = state.appOperatingMode,
            isSosArmed = state.isSosArmed,
        )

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
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(AegisShapes.Pill)
                        .background(AegisGradients.rowSurface(colors))
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                        .testTag("settings_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.actionClose,
                        tint = colors.textPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.systemConfigKicker,
                        style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = colors.primary,
                    )
                    Text(
                        text = strings.settingsTitle,
                        style = type.heading,
                        color = colors.textPrimary,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 0. Operating Mode (Everyday vs Field Mode)
                item {
                    SettingsSectionCard(title = strings.sectionOperatingProfile) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppOperatingMode.entries.forEach { mode ->
                                val selected = state.appOperatingMode == mode
                                val shape = if (selected) AegisShapes.MorphedActive else AegisShapes.Pill
                                val accent = if (mode == AppOperatingMode.EVERYDAY) colors.secondary else colors.primary
                                val modeIcon = if (mode == AppOperatingMode.EVERYDAY) Icons.Filled.Explore else Icons.Filled.Terminal
                                val modeTitle = if (mode == AppOperatingMode.EVERYDAY) strings.everydayModeTitle else strings.fieldModeTitle
                                val modeSubtitle = if (mode == AppOperatingMode.EVERYDAY) strings.everydayModeSubtitle else strings.fieldModeSubtitle
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 64.dp)
                                        .clip(shape)
                                        .background(
                                            if (selected) AegisGradients.selectedTile(colors, accent)
                                            else AegisGradients.rowSurface(colors),
                                        )
                                        .border(
                                            AegisShapes.BorderWidth,
                                            if (selected) accent else colors.outlineSubtle,
                                            shape,
                                        )
                                        .clickable { onSelectOperatingMode(mode) }
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                        .testTag("settings_mode_${mode.name.lowercase()}"),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = modeIcon,
                                            contentDescription = null,
                                            tint = if (selected) accent else colors.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = modeTitle,
                                            style = type.body.copy(fontWeight = FontWeight.Bold),
                                            color = if (selected) accent else colors.textPrimary,
                                        )
                                    }
                                    Text(
                                        text = modeSubtitle,
                                        style = type.log.copy(fontSize = 10.sp),
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                        SettingsActionRow(
                            icon = Icons.Filled.Explore,
                            title = strings.reviewModeGuideTitle,
                            subtitle = strings.reviewModeGuideSubtitle,
                            actionLabel = strings.actionCompare,
                            testTag = "settings_reopen_mode_guide",
                            onClick = {
                                onBack()
                                onReopenModeSelector()
                            },
                        )
                    }
                }

                // 1. Units, Coordinates & Multilingual Support
                item {
                    val sampleDist = AegisLocaleFormatter.formatDistanceMeters(
                        meters = 1420.0,
                        imperial = state.useImperialUnits,
                        language = state.appLanguage,
                    )
                    val samplePressure = AegisLocaleFormatter.formatPressureHpa(
                        hpa = 1013.2f,
                        imperial = state.useImperialUnits,
                        language = state.appLanguage,
                    )
                    val dirBadge = if (state.appLanguage.isRtl) "RTL" else "LTR"
                    SettingsSectionCard(title = strings.sectionUnitsNavLocalization) {
                        SettingsActionRow(
                            icon = Icons.Filled.Language,
                            title = strings.languageSettingTitle,
                            subtitle = "${state.appLanguage.nativeName} (${state.appLanguage.englishName}) • $dirBadge • ${strings.sampleLabel}: $sampleDist / $samplePressure",
                            actionLabel = "${state.appLanguage.code.uppercase(Locale.US)} • $dirBadge",
                            testTag = "settings_language_selector_row",
                            onClick = { showLanguageDialog = true },
                        )
                        SettingsToggleRow(
                            icon = Icons.Filled.Straighten,
                            title = strings.measurementUnitsTitle,
                            subtitle = if (state.useImperialUnits) strings.unitsImperialDesc else strings.unitsMetricDesc,
                            checked = state.useImperialUnits,
                            trailingBadge = if (state.useImperialUnits) strings.unitsImperialBadge else strings.unitsMetricBadge,
                            testTag = "settings_units_toggle",
                            onToggle = onToggleImperialUnits,
                        )
                        SettingsActionRow(
                            icon = Icons.Filled.GpsFixed,
                            title = strings.coordinateFormatTitle,
                            subtitle = "${strings.coordinateFormatActivePrefix}: ${coordinateFormat.shortLabel} (${strings.coordinateFormatCycleHint})",
                            actionLabel = coordinateFormat.shortLabel,
                            testTag = "settings_coord_format_row",
                            onClick = onCycleCoordinateFormat,
                        )
                    }
                }

                // 2. Display & Power Endurance
                item {
                    SettingsSectionCard(title = strings.sectionOpticsPower) {
                        SettingsToggleRow(
                            icon = Icons.Filled.NightsStay,
                            title = strings.nightRedTitle,
                            subtitle = strings.nightRedSubtitle,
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
                                val profileLabel = when (profile) {
                                    PowerProfile.NORMAL -> strings.powerNormal
                                    PowerProfile.CONSERVE -> strings.powerConserve
                                    PowerProfile.SURVIVAL -> strings.powerSurvival
                                }
                                val intervalLabel = when (profile) {
                                    PowerProfile.SURVIVAL -> strings.powerOnDemand
                                    else -> profile.gnssIntervalLabel
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 56.dp)
                                        .clip(shape)
                                        .background(
                                            if (selected) AegisGradients.selectedTile(colors, colors.primary)
                                            else AegisGradients.rowSurface(colors),
                                        )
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
                                        text = profileLabel,
                                        style = type.log.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) colors.primary else colors.textPrimary,
                                    )
                                    Text(
                                        text = intervalLabel,
                                        style = type.log.copy(fontSize = 10.sp),
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Offline Assets & Adaptive AI
                item {
                    SettingsSectionCard(title = strings.sectionOfflinePacksAi) {
                        SettingsToggleRow(
                            icon = Icons.Filled.Terminal,
                            title = strings.aiAssistantTitle,
                            subtitle = if (state.isAiUserEnabled) {
                                "${strings.aiEnabledSubtitle} (${state.thermalLabel})"
                            } else {
                                strings.aiDisabledSubtitle
                            },
                            checked = state.isAiUserEnabled,
                            trailingBadge = if (state.isAiUserEnabled) strings.badgeOn else strings.badgeOff,
                            testTag = "settings_ai_enable_toggle",
                            onToggle = { onToggleAiEnabled(!state.isAiUserEnabled) },
                        )
                        SettingsActionRow(
                            icon = Icons.Filled.VerifiedUser,
                            title = strings.provisioningTitle,
                            subtitle = strings.provisioningSubtitle,
                            actionLabel = strings.actionOpen,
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
                    SettingsSectionCard(title = strings.sectionSecurityVault) {
                        SettingsToggleRow(
                            icon = Icons.Filled.Security,
                            title = strings.screenShieldTitle,
                            subtitle = strings.screenShieldSubtitle,
                            checked = state.flagSecureEnabled,
                            testTag = "settings_flag_secure_toggle",
                            onToggle = onToggleFlagSecure,
                        )
                        SettingsActionRow(
                            icon = Icons.Filled.Lock,
                            title = strings.vaultPinTitle,
                            subtitle = when {
                                state.isDuressMode -> strings.vaultPinDuressActive
                                state.hasLockPinConfigured -> strings.vaultPinArmed
                                else -> strings.vaultPinNotConfigured
                            },
                            actionLabel = if (state.hasLockPinConfigured) strings.actionManage else strings.actionSetPin,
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
                            Text(strings.panicWipeButton, style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.error)
                        }
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        SettingsLanguageDialog(
            currentLanguage = state.appLanguage,
            onDismiss = { showLanguageDialog = false },
            onSelectLanguage = { selected ->
                onSelectLanguage(selected)
                showLanguageDialog = false
            },
        )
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
private fun SettingsLanguageDialog(
    currentLanguage: AegisLanguage,
    onDismiss: () -> Unit,
    onSelectLanguage: (AegisLanguage) -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(strings.selectLanguageDialogTitle, style = type.heading, color = colors.textPrimary)
                Text(
                    strings.selectLanguageSafetyNote,
                    style = type.log,
                    color = colors.warning,
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_language_dialog_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(AegisLanguage.entries.size) { index ->
                    val lang = AegisLanguage.entries[index]
                    val selected = lang == currentLanguage
                    val shape = if (selected) AegisShapes.MorphedActive else AegisShapes.Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(shape)
                            .background(
                                if (selected) AegisGradients.selectedTile(colors, colors.primary)
                                else AegisGradients.rowSurface(colors),
                            )
                            .border(
                                AegisShapes.BorderWidth,
                                if (selected) colors.primary else colors.outlineSubtle,
                                shape,
                            )
                            .clickable { onSelectLanguage(lang) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("settings_language_option_${lang.code}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = lang.nativeName,
                                style = type.body.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) colors.primary else colors.textPrimary,
                            )
                            Text(
                                text = "${lang.englishName} (${lang.code.uppercase(Locale.US)})",
                                style = type.log,
                                color = colors.textSecondary,
                            )
                        }
                        Text(
                            text = if (lang.isRtl) "RTL" else "LTR",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = if (lang.isRtl) colors.secondary else colors.textSecondary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.actionClose, color = colors.primary)
            }
        },
    )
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
            .background(AegisGradients.sectionCard(colors))
            .border(AegisShapes.BorderWidth, colors.outlineHighlight.copy(alpha = 0.65f), AegisShapes.CardHero)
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
            .background(AegisGradients.rowSurface(colors))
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
            .background(AegisGradients.rowSurface(colors))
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
    val strings = AegisTheme.strings
    var normalPin by remember { mutableStateOf("") }
    var duressPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        title = { Text(strings.pinDialogTitle, style = type.heading, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    strings.pinDialogDesc,
                    style = type.label,
                    color = colors.textSecondary,
                )
                OutlinedTextField(
                    value = normalPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) normalPin = it },
                    label = { Text(strings.normalPinLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = duressPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) duressPin = it },
                    label = { Text(strings.duressPinLabel) },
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
                Text(strings.savePinButton)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasPin) {
                    TextButton(onClick = onClear) { Text(strings.actionDisable, color = colors.error) }
                }
                TextButton(onClick = onDismiss) { Text(strings.actionCancel) }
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
    val strings = AegisTheme.strings
    var wipeLargeAssets by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        title = { Text(strings.panicDialogTitle, style = type.heading, color = colors.error) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    strings.panicDialogDesc,
                    style = type.body,
                    color = colors.textPrimary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = wipeLargeAssets, onCheckedChange = { wipeLargeAssets = it })
                    Text(strings.panicDeleteAssetsLabel, style = type.label, color = colors.textSecondary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(wipeLargeAssets) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            ) {
                Text(strings.wipeNowButton)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.actionCancel) }
        },
    )
}
