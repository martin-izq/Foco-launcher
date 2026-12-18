package com.martin.foco.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.martin.foco.BuildConfig
import com.martin.foco.LauncherUiState
import com.martin.foco.LauncherViewModel
import com.martin.foco.R
import com.martin.foco.data.FocusSession
import com.martin.foco.data.LauncherSettings
import com.martin.foco.data.focusActiveAt
import com.martin.foco.service.NotificationAccessibilityService
import com.martin.foco.ui.theme.AccentColors
import com.martin.foco.ui.theme.FocusWarm
import com.martin.foco.ui.theme.accentColorOf
import com.martin.foco.ui.theme.accentValueOf
import com.martin.foco.util.canControlDnd
import com.martin.foco.util.openAccessibilitySettings
import com.martin.foco.util.setDnd
import java.util.UUID

/** Lets any gated ("Full-only") row open the upsell without threading a callback through every call site. */
private val LocalLockedTap = staticCompositionLocalOf<() -> Unit> { {} }

/** The settings root is a hub; each entry opens one of these focused pages. Back returns to [Hub]. */
private enum class SettingsPage { HUB, HOME, DRAWER, GESTURES, APPEARANCE, FOCUS, PERMISSIONS, HIDDEN, BACKUP, DEVELOPER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: LauncherUiState,
    vm: LauncherViewModel,
    gate: ReleaseGate,
    onBack: () -> Unit,
    startOnFocus: Boolean = false,
) {
    val context = LocalContext.current
    val s = state.settings
    val lockPro = !s.pro
    var showUpsell by remember { mutableStateOf(false) }
    val showAppPicker = remember { mutableStateOf(false) }
    var editorSession by remember { mutableStateOf<FocusSession?>(null) }
    var editorIsNew by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(if (startOnFocus) SettingsPage.FOCUS else SettingsPage.HUB) }

    // Re-check special-access permissions / default-launcher status on resume, so they update
    // after returning from system settings.
    fun notifAccessGranted() =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    fun isDefaultLauncher(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val res = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return res?.activityInfo?.packageName == context.packageName
    }
    var a11yActive by remember { mutableStateOf(NotificationAccessibilityService.isActive()) }
    var notifAccess by remember { mutableStateOf(notifAccessGranted()) }
    var isDefault by remember { mutableStateOf(isDefaultLauncher()) }
    var dndGranted by remember { mutableStateOf(canControlDnd(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                a11yActive = NotificationAccessibilityService.isActive()
                notifAccess = notifAccessGranted()
                isDefault = isDefaultLauncher()
                dndGranted = canControlDnd(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { u ->
            runCatching {
                context.contentResolver.openOutputStream(u)?.use { it.write(vm.exportSettingsJson().toByteArray()) }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { u ->
            runCatching {
                context.contentResolver.openInputStream(u)?.use { vm.importSettings(it.readBytes().decodeToString()) }
            }
        }
    }

    // Within Settings, back pops a page to the hub; only the hub delegates to the caller's onBack.
    val back = { page = SettingsPage.HUB }
    BackHandler(enabled = page != SettingsPage.HUB) { back() }

    CompositionLocalProvider(LocalLockedTap provides { showUpsell = true }) {
        when (page) {
            SettingsPage.HUB -> SettingsHub(
                lockPro = lockPro,
                gestures = { GestureDiagram(state) },
                focusActive = run {
                    val now = java.time.LocalDateTime.now()
                    s.focusActiveAt(System.currentTimeMillis(), now.dayOfWeek.value, now.hour * 60 + now.minute)
                },
                isDefault = isDefault,
                onOpen = { page = it },
                onSetDefault = { openSystemSettings(context, Settings.ACTION_HOME_SETTINGS) },
                onBack = onBack,
            )
            SettingsPage.HOME -> HomePage(s, vm, lockPro, notifAccess, back)
            SettingsPage.DRAWER -> DrawerPage(s, vm, lockPro, back)
            SettingsPage.GESTURES -> GesturesPage(state, s, vm, lockPro, onPickQuick = { showAppPicker.value = true }, onBack = back)
            SettingsPage.APPEARANCE -> AppearancePage(s, vm, lockPro, back)
            SettingsPage.FOCUS -> FocusPage(
                state, s, vm, gate, a11yActive, dndGranted,
                onEditSession = { editorSession = it; editorIsNew = false },
                onAddSession = {
                    editorSession = FocusSession(
                        id = UUID.randomUUID().toString(),
                        start = 9 * 60,
                        end = 18 * 60,
                        days = setOf(1, 2, 3, 4, 5),
                    )
                    editorIsNew = true
                },
                onBack = back,
            )
            SettingsPage.PERMISSIONS -> PermissionsPage(
                isDefault = isDefault,
                a11yActive = a11yActive,
                notifAccess = notifAccess,
                dndGranted = dndGranted,
                usageGranted = state.usage.hasPermission,
                onBack = back,
            )
            SettingsPage.HIDDEN -> HiddenPage(state, s, vm, back)
            SettingsPage.BACKUP -> BackupPage(
                lockPro = lockPro,
                onExport = { exportLauncher.launch("foco-settings.json") },
                onImport = { importLauncher.launch(arrayOf("application/json")) },
                onBack = back,
            )
            SettingsPage.DEVELOPER -> DeveloperPage(s, vm, back)
        }
    }

    if (showAppPicker.value) {
        MinimalMenuList(onDismiss = { showAppPicker.value = false }) {
            item {
                MenuHeader(
                    kicker = stringResource(R.string.settings_quick_kicker),
                    title = stringResource(R.string.settings_quick_choose),
                )
            }
            items(state.allApps.sortedBy { it.originalLabel.lowercase() }) { app ->
                val selected = app.packageName == s.quickLaunchPackage
                MenuItem(
                    text = app.originalLabel,
                    trailing = if (selected) "✓" else null,
                ) {
                    vm.setQuickLaunchPackage(app.packageName)
                    showAppPicker.value = false
                }
            }
        }
    }

    if (showUpsell) {
        ProUpsellSheet(
            onDismiss = { showUpsell = false },
            onUnlock = {
                showUpsell = false
                // Etapa 2: reemplazar por el flujo de compra de Google Play Billing.
                if (BuildConfig.DEBUG) vm.setPro(true)
            },
        )
    }

    editorSession?.let { session ->
        val label = focusSessionLabel(session)
        FocusSessionEditorDialog(
            session = session,
            isNew = editorIsNew,
            // Editing a window down to less coverage is a loosening change, so it waits; widening
            // it (or any edit to a brand-new session) saves straight away. The dialog is dismissed
            // first either way — the pause is full-screen and can't draw over a Dialog's window.
            onSave = { updated ->
                editorSession = null
                if (!editorIsNew && updated.coversLessThan(session)) {
                    gate.ask(ReleaseAction.SessionShorten(label)) { vm.upsertFocusSession(updated) }
                } else {
                    vm.upsertFocusSession(updated)
                }
            },
            onDelete = {
                editorSession = null
                gate.ask(ReleaseAction.SessionDelete(label)) { vm.removeFocusSession(session.id) }
            },
            onDismiss = { editorSession = null },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Hub
// ---------------------------------------------------------------------------------------------

/** The settings root: a short, grouped index of destination pages instead of one long scroll. */
@Composable
private fun SettingsHub(
    lockPro: Boolean,
    gestures: @Composable () -> Unit,
    focusActive: Boolean,
    isDefault: Boolean,
    onOpen: (SettingsPage) -> Unit,
    onSetDefault: () -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(stringResource(R.string.settings_title), onBack) {
        HubGroupLabel(stringResource(R.string.settings_group_personalization))
        HubRow(
            stringResource(R.string.settings_section_home),
            stringResource(R.string.settings_hub_home_desc),
        ) { onOpen(SettingsPage.HOME) }
        HubRow(
            stringResource(R.string.settings_section_drawer),
            stringResource(R.string.settings_hub_drawer_desc),
            locked = lockPro,
        ) { onOpen(SettingsPage.DRAWER) }
        HubRow(
            stringResource(R.string.settings_section_gestures),
            stringResource(R.string.settings_hub_gestures_desc),
            locked = lockPro,
            extra = gestures,
        ) { onOpen(SettingsPage.GESTURES) }
        HubRow(
            stringResource(R.string.settings_section_appearance),
            stringResource(R.string.settings_hub_appearance_desc),
        ) { onOpen(SettingsPage.APPEARANCE) }

        HubGroupLabel(stringResource(R.string.settings_group_focus))
        HubRow(
            stringResource(R.string.settings_section_focus),
            stringResource(R.string.settings_hub_focus_desc),
            status = if (focusActive) stringResource(R.string.settings_focus_status_active) else null,
        ) { onOpen(SettingsPage.FOCUS) }

        HubGroupLabel(stringResource(R.string.settings_group_system))
        HubRow(
            stringResource(R.string.settings_section_permissions),
            stringResource(R.string.settings_hub_permissions_desc),
        ) { onOpen(SettingsPage.PERMISSIONS) }
        HubRow(
            stringResource(R.string.settings_section_hidden),
            stringResource(R.string.settings_hub_hidden_desc),
        ) { onOpen(SettingsPage.HIDDEN) }
        HubRow(
            stringResource(R.string.settings_section_backup),
            stringResource(R.string.settings_hub_backup_desc),
            locked = lockPro,
        ) { onOpen(SettingsPage.BACKUP) }
        if (BuildConfig.DEBUG) {
            HubRow("Developer", "Dev-only toggles") { onOpen(SettingsPage.DEVELOPER) }
        }

        Spacer(Modifier.height(24.dp))
        if (isDefault) {
            Text(
                stringResource(R.string.settings_default_launcher_set),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        } else {
            OutlinedButton(
                onClick = onSetDefault,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.settings_set_default_launcher)) }
        }
    }
}

/**
 * One hub entry: title (+ optional Full pill) over a description, with a trailing chevron. [status]
 * is the focus state ("Active"), drawn in the warm light — the only warm thing allowed in Settings.
 */
@Composable
private fun HubRow(
    title: String,
    desc: String,
    locked: Boolean = false,
    status: String? = null,
    extra: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val lockedTap = LocalLockedTap.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickableText { if (locked) lockedTap() else onClick() }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (locked) {
                    Spacer(Modifier.width(10.dp))
                    ProPill()
                }
            }
            Text(
                desc,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 2.dp),
            )
            extra?.invoke()
        }
        Spacer(Modifier.width(12.dp))
        if (status != null) {
            Text(status, style = MaterialTheme.typography.labelLarge, color = FocusWarm)
            Spacer(Modifier.width(10.dp))
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.secondary)
    }
}

/**
 * Mini map of the four home gestures — a cross with what each direction opens. Reads the live
 * layout, so swapping directions below redraws it at once.
 */
@Composable
private fun GestureDiagram(state: LauncherUiState) {
    val s = state.settings
    val quick = state.allApps.firstOrNull { it.packageName == s.quickLaunchPackage }?.originalLabel
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("⌃ " + gestureNameAt(LauncherSettings.DIR_UP, s, quick), style = style, color = color)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹ " + gestureNameAt(LauncherSettings.DIR_LEFT, s, quick),
                style = style, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(1f),
            )
            Text("  ●  ", style = style, color = MaterialTheme.colorScheme.secondary)
            Text(
                gestureNameAt(LauncherSettings.DIR_RIGHT, s, quick) + " ›",
                style = style, color = color, modifier = Modifier.weight(1f),
            )
        }
        Text("⌄ " + stringResource(R.string.gesture_notifs), style = style, color = color)
    }
}

/** Uppercase, tracked group label separating hub sections. */
@Composable
private fun HubGroupLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.8.sp),
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(start = 4.dp, top = 26.dp, bottom = 2.dp),
    )
}

// ---------------------------------------------------------------------------------------------
// Pages
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomePage(
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    lockPro: Boolean,
    notifAccess: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val alignOptions = listOf(
        stringResource(R.string.settings_align_left),
        stringResource(R.string.settings_align_center),
        stringResource(R.string.settings_align_right),
    )
    PageScaffold(stringResource(R.string.settings_section_home), onBack) {
        Group(stringResource(R.string.settings_subgroup_elements)) {
            ToggleRow(stringResource(R.string.settings_clock), s.showClock, vm::setShowClock)
            ToggleRow(stringResource(R.string.settings_date), s.showDate, vm::setShowDate)
            ToggleRow(stringResource(R.string.settings_battery), s.showBattery, vm::setShowBattery, locked = lockPro)
            ToggleRow(stringResource(R.string.settings_screentime_summary), s.showScreenTimeHome, vm::setShowScreenTimeHome)
            ToggleRow(stringResource(R.string.settings_hide_status_bar), s.hideStatusBar, vm::setHideStatusBar, locked = lockPro)
            ToggleRow(stringResource(R.string.settings_notif_badges), s.showNotificationBadges, vm::setShowNotificationBadges, locked = lockPro)
            if (s.showNotificationBadges && !notifAccess) {
                ActionRow(
                    title = stringResource(R.string.settings_notif_access),
                    subtitle = stringResource(R.string.settings_notif_access_grant),
                    onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                )
            }
        }
        Group(stringResource(R.string.settings_subgroup_type_pos)) {
            SizeSlider(stringResource(R.string.settings_clock_size), s.clockSize, 32, 120, vm::setClockSize)
            SizeSlider(stringResource(R.string.settings_date_size), s.dateSize, 10, 32, vm::setDateSize)
            SizeSlider(stringResource(R.string.settings_favorites_size), s.favoritesSize, 12, 36, vm::setFavoritesSize)
            SegmentedSelector(stringResource(R.string.settings_alignment), alignOptions, s.homeAlign, onSelect = vm::setHomeAlign)
            SegmentedSelector(
                stringResource(R.string.settings_vertical_position),
                listOf(
                    stringResource(R.string.settings_pos_top),
                    stringResource(R.string.settings_align_center),
                    stringResource(R.string.settings_pos_bottom),
                ),
                s.verticalPos,
                onSelect = vm::setVerticalPos,
            )
            ToggleRow(stringResource(R.string.settings_clock_opens_alarms), s.clockOpensAlarms, vm::setClockOpensAlarms)
        }
    }
}

@Composable
private fun DrawerPage(
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    lockPro: Boolean,
    onBack: () -> Unit,
) {
    val alignOptions = listOf(
        stringResource(R.string.settings_align_left),
        stringResource(R.string.settings_align_center),
        stringResource(R.string.settings_align_right),
    )
    PageScaffold(stringResource(R.string.settings_section_drawer), onBack) {
        Group {
            SizeSlider(stringResource(R.string.settings_letter_size), s.appDrawerSize, 12, 36, vm::setAppDrawerSize, locked = lockPro)
            SegmentedSelector(stringResource(R.string.settings_alignment), alignOptions, s.appDrawerAlign, locked = lockPro, onSelect = vm::setAppDrawerAlign)
            SegmentedSelector(
                stringResource(R.string.settings_search_position),
                listOf(stringResource(R.string.settings_pos_top), stringResource(R.string.settings_pos_bottom)),
                if (s.searchBarBottom) 1 else 0,
                locked = lockPro,
            ) { vm.setSearchBarBottom(it == 1) }
            ToggleRow(stringResource(R.string.settings_alphabet_index), s.alphabetIndex, vm::setAlphabetIndex, locked = lockPro)
            if (s.alphabetIndex) {
                DpSlider(stringResource(R.string.settings_scrubber_width), s.scrubberWidth, 24, 72, vm::setScrubberWidth, locked = lockPro)
            }
        }
    }
}

@Composable
private fun GesturesPage(
    state: LauncherUiState,
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    lockPro: Boolean,
    onPickQuick: () -> Unit,
    onBack: () -> Unit,
) {
    val dirOptions = listOf(
        stringResource(R.string.settings_align_left),
        stringResource(R.string.settings_align_right),
        stringResource(R.string.settings_dir_up),
    )
    PageScaffold(stringResource(R.string.settings_section_gestures), onBack) {
        GestureDiagram(state)
        Text(
            stringResource(R.string.settings_gestures_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        )
        Group {
            // Each gesture owns a distinct direction; picking a taken one swaps them.
            SegmentedSelector(stringResource(R.string.settings_gesture_widgets), dirOptions, s.widgetsDir, locked = lockPro) {
                vm.setGestureDir(0, it)
            }
            SegmentedSelector(stringResource(R.string.settings_gesture_quick), dirOptions, s.quickLaunchDir, locked = lockPro) {
                vm.setGestureDir(1, it)
            }
            SegmentedSelector(stringResource(R.string.settings_gesture_drawer), dirOptions, s.drawerDir, locked = lockPro) {
                vm.setGestureDir(2, it)
            }

            // Quick-launch app lives on the direction chosen above.
            val quickApp = s.quickLaunchPackage?.let { pkg ->
                state.allApps.firstOrNull { it.packageName == pkg }
            }
            val quickDirName = dirOptions[s.quickLaunchDir.coerceIn(0, 2)].lowercase()
            ActionRow(
                title = stringResource(R.string.settings_quick_app_dir, quickDirName),
                subtitle = quickApp?.originalLabel ?: stringResource(R.string.settings_quick_unset),
                locked = lockPro,
                onClick = onPickQuick,
            )
            if (s.quickLaunchPackage != null) {
                Text(
                    stringResource(R.string.settings_quick_remove),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .clickableText { vm.setQuickLaunchPackage(null) }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AppearancePage(
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    lockPro: Boolean,
    onBack: () -> Unit,
) {
    PageScaffold(stringResource(R.string.settings_section_appearance), onBack) {
        Group {
            ToggleRow(stringResource(R.string.settings_amoled), s.amoledDark, vm::setAmoled)
            if (lockPro) {
                SettingRow(title = stringResource(R.string.settings_accent), locked = true)
            } else {
                var showPicker by remember { mutableStateOf(false) }
                val custom = s.accentColor < 0
                Text(
                    stringResource(R.string.settings_accent),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccentColors.forEachIndexed { i, c ->
                        AccentSwatch(
                            brush = SolidColor(c ?: MaterialTheme.colorScheme.onSurface),
                            selected = s.accentColor == i,
                            onClick = { vm.setAccentColor(i) },
                        )
                    }
                    // The presets are shortcuts; this one opens the whole gamut. It wears the hue
                    // wheel until a custom color is picked, then shows that color.
                    AccentSwatch(
                        brush = accentColorOf(s.accentColor)?.takeIf { custom }
                            ?.let { SolidColor(it) }
                            ?: Brush.sweepGradient(HueStops),
                        selected = custom,
                        onClick = { showPicker = true },
                    )
                }
                Text(
                    stringResource(R.string.settings_accent_custom),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .clickableText { showPicker = true }
                        .padding(top = 10.dp, bottom = 4.dp),
                )
                if (showPicker) {
                    ColorPickerDialog(
                        initial = accentColorOf(s.accentColor) ?: MaterialTheme.colorScheme.onSurface,
                        onConfirm = { vm.setAccentColor(accentValueOf(it)) },
                        onDismiss = { showPicker = false },
                    )
                }
            }
        }
    }
}

/** One accent option: a filled circle that gains a ring when it's the active one. */
@Composable
private fun AccentSwatch(brush: Brush, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.secondary, CircleShape)
                else Modifier
            )
            .padding(4.dp)
            .clip(CircleShape)
            .background(brush)
            .clickableText(onClick),
    )
}

@Composable
private fun FocusPage(
    state: LauncherUiState,
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    gate: ReleaseGate,
    a11yActive: Boolean,
    dndGranted: Boolean,
    onEditSession: (FocusSession) -> Unit,
    onAddSession: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    PageScaffold(stringResource(R.string.settings_section_focus), onBack) {
        Text(
            stringResource(R.string.settings_focus_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        )

        // Distracting apps — the foundation the other mechanisms act on. First, so it reads as the base.
        // While a focus is active, apps can't be removed from here — otherwise unmarking one would be
        // an escape hatch around the block.
        val now = java.time.LocalDateTime.now()
        val focusActive = s.focusActiveAt(
            System.currentTimeMillis(), now.dayOfWeek.value, now.hour * 60 + now.minute,
        )
        val distractingApps = state.allApps.filter { it.packageName in s.distracting }
        Group(stringResource(R.string.settings_distracting_apps, distractingApps.size)) {
            if (distractingApps.isEmpty()) {
                Text(
                    stringResource(R.string.settings_no_distracting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else {
                if (focusActive) {
                    Text(
                        stringResource(R.string.settings_distracting_locked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                distractingApps.forEach { app ->
                    ManageRow(
                        app.originalLabel,
                        stringResource(R.string.common_remove),
                        enabled = !focusActive,
                    ) {
                        gate.ask(ReleaseAction.Distracting(app.originalLabel)) {
                            vm.setDistracting(app, false)
                        }
                    }
                }
            }
        }

        // Friction — soft pause when there's no active session. Turning it off or shortening the
        // wait weakens every distracting app at once, so both go through the release pause.
        Group(stringResource(R.string.settings_focus_friction)) {
            ToggleRow(
                stringResource(R.string.settings_friction_screen),
                s.frictionEnabled,
                onChange = { on ->
                    if (on) vm.setFrictionEnabled(true)
                    else gate.ask(ReleaseAction.Friction) { vm.setFrictionEnabled(false) }
                },
            )
            GuardedSlider(
                label = stringResource(R.string.settings_friction_pause),
                valueText = { stringResource(R.string.settings_seconds_value, it) },
                value = s.frictionSeconds,
                min = 0,
                max = 30,
                onCommit = vm::setFrictionSeconds,
                onLower = { target, confirm, cancel ->
                    gate.ask(ReleaseAction.FrictionSeconds(target), onCancel = cancel, onConfirm = confirm)
                },
            )
        }

        // Scheduled sessions — hard block distracting apps during these windows.
        Group(stringResource(R.string.settings_focus_sessions)) {
            ToggleRow(stringResource(R.string.settings_focus_show_home), s.showFocusOnHome, vm::setShowFocusOnHome)
            s.focusSessions.forEach { session ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        focusSessionLabel(session),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .clickableText { onEditSession(session) },
                    )
                    val sessionLabel = focusSessionLabel(session)
                    Switch(
                        checked = session.enabled,
                        onCheckedChange = { on ->
                            if (on) {
                                vm.upsertFocusSession(session.copy(enabled = true))
                            } else {
                                gate.ask(ReleaseAction.SessionOff(sessionLabel)) {
                                    vm.upsertFocusSession(session.copy(enabled = false))
                                }
                            }
                        },
                        colors = minimalSwitchColors(),
                    )
                }
            }
            Text(
                stringResource(R.string.settings_focus_add),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickableText(onAddSession)
                    .padding(vertical = 10.dp),
            )
        }

        // Advanced — enforcement plumbing and edge-case tuning, collapsed by default.
        Section(stringResource(R.string.settings_focus_advanced)) {
            // The switch that holds up all the others: without it, every lock is only enforced for
            // apps opened from Foco itself. Turning it off waits.
            ToggleRow(
                stringResource(R.string.settings_enforce_blocks),
                s.enforceBlocks,
                onChange = { on ->
                    if (on) vm.setEnforceBlocks(true)
                    else gate.ask(ReleaseAction.Enforce(s.distracting.size)) { vm.setEnforceBlocks(false) }
                },
            )
            if (s.enforceBlocks && !a11yActive) {
                ActionRow(
                    title = stringResource(R.string.settings_enforce_blocks_grant),
                    subtitle = stringResource(R.string.settings_enforce_blocks_hint),
                    onClick = { openAccessibilitySettings(context) },
                )
            }
            if (s.enforceBlocks) {
                LabeledSlider(
                    stringResource(R.string.settings_session_idle),
                    stringResource(R.string.focus_minutes_value, s.sessionIdleMinutes),
                    s.sessionIdleMinutes, 1, 30, vm::setSessionIdleMinutes,
                )
                Text(
                    stringResource(R.string.settings_session_idle_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                LabeledSlider(
                    stringResource(R.string.settings_limit_warn),
                    if (s.limitWarnMinutes == 0) stringResource(R.string.settings_limit_warn_off)
                    else stringResource(R.string.focus_minutes_value, s.limitWarnMinutes),
                    s.limitWarnMinutes, 0, 10, vm::setLimitWarnMinutes,
                )
                Text(
                    stringResource(R.string.settings_limit_warn_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            ToggleRow(
                stringResource(R.string.settings_dnd_focus),
                s.dndInFocus,
                onChange = { v ->
                    vm.setDndInFocus(v)
                    if (!v) setDnd(context, false) // restore sound when turning it off
                },
            )
            if (s.dndInFocus && !dndGranted) {
                ActionRow(
                    title = stringResource(R.string.settings_dnd_grant),
                    subtitle = stringResource(R.string.settings_notif_access_grant),
                    onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
                )
            }
            // A strict focus with a fixed end is currently running → can't disable strict now.
            val focusLockedNow = run {
                val now = java.time.LocalDateTime.now()
                val nowMs = System.currentTimeMillis()
                val schedActive = s.focusSessions.any {
                    it.isActiveAt(now.dayOfWeek.value, now.hour * 60 + now.minute)
                } && nowMs >= s.focusSkipUntil
                val manualTimed = s.manualFocusUntil != Long.MAX_VALUE && nowMs < s.manualFocusUntil
                s.strictFocus && (schedActive || manualTimed)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_strict_focus),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = s.strictFocus,
                    onCheckedChange = { on ->
                        if (on) vm.setStrictFocus(true)
                        else gate.ask(ReleaseAction.Strict) { vm.setStrictFocus(false) }
                    },
                    enabled = !focusLockedNow,
                    colors = minimalSwitchColors(),
                )
            }
            if (s.strictFocus) {
                Text(
                    stringResource(if (focusLockedNow) R.string.settings_strict_locked else R.string.settings_strict_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionsPage(
    isDefault: Boolean,
    a11yActive: Boolean,
    notifAccess: Boolean,
    dndGranted: Boolean,
    usageGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    PageScaffold(stringResource(R.string.settings_section_permissions), onBack) {
        Group(stringResource(R.string.settings_perm_required)) {
            PermissionRow(
                title = stringResource(R.string.settings_perm_launcher_title),
                desc = stringResource(R.string.settings_perm_launcher_desc),
                granted = isDefault,
                onGrant = { openSystemSettings(context, Settings.ACTION_HOME_SETTINGS) },
            )
        }
        Group(stringResource(R.string.settings_perm_blocking)) {
            PermissionRow(
                title = stringResource(R.string.settings_perm_a11y_title),
                desc = stringResource(R.string.settings_perm_a11y_desc),
                granted = a11yActive,
                onGrant = { openAccessibilitySettings(context) },
            )
            PermissionRow(
                title = stringResource(R.string.settings_perm_dnd_title),
                desc = stringResource(R.string.settings_perm_dnd_desc),
                granted = dndGranted,
                onGrant = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
            )
        }
        Group(stringResource(R.string.settings_perm_optional)) {
            PermissionRow(
                title = stringResource(R.string.settings_notif_access),
                desc = stringResource(R.string.settings_perm_notif_desc),
                granted = notifAccess,
                onGrant = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
            )
            PermissionRow(
                title = stringResource(R.string.settings_perm_usage_title),
                desc = stringResource(R.string.settings_perm_usage_desc),
                granted = usageGranted,
                onGrant = { openSystemSettings(context, Settings.ACTION_USAGE_ACCESS_SETTINGS) },
            )
        }
    }
}

@Composable
private fun HiddenPage(
    state: LauncherUiState,
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    onBack: () -> Unit,
) {
    val hidden = state.allApps.filter { it.packageName in s.hidden }
    PageScaffold(stringResource(R.string.settings_hidden_apps, hidden.size), onBack) {
        Group {
            if (hidden.isEmpty()) {
                Text(
                    stringResource(R.string.settings_no_hidden),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            } else {
                hidden.forEach { app ->
                    ManageRow(app.originalLabel, stringResource(R.string.common_show)) { vm.setHidden(app, false) }
                }
            }
        }
    }
}

@Composable
private fun BackupPage(
    lockPro: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(stringResource(R.string.settings_section_backup), onBack) {
        Group {
            ActionRow(
                title = stringResource(R.string.settings_backup_export),
                subtitle = stringResource(R.string.settings_backup_export_desc),
                locked = lockPro,
                onClick = onExport,
            )
            ActionRow(
                title = stringResource(R.string.settings_backup_import),
                subtitle = stringResource(R.string.settings_backup_import_desc),
                locked = lockPro,
                onClick = onImport,
            )
        }
    }
}

@Composable
private fun DeveloperPage(
    s: com.martin.foco.data.LauncherSettings,
    vm: LauncherViewModel,
    onBack: () -> Unit,
) {
    PageScaffold("Developer", onBack) {
        Group {
            ToggleRow("Pro unlocked (dev)", s.pro, vm::setPro)
            ActionRow(
                title = "Replay onboarding (dev)",
                subtitle = "Show the first-run wizard again",
                onClick = { vm.setOnboarded(false) },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------------------------

/** Standard scrollable page frame: stable status-bar inset, back header, trailing breathing room. */
@Composable
private fun PageScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .stableStatusBarsPadding()
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader(title, onBack)
        content()
        Spacer(Modifier.height(40.dp))
    }
}

/** A titled card of controls, always visible. The non-collapsing counterpart to [Section]. */
@Composable
private fun Group(
    label: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        if (label != null) {
            Text(
                label.uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.8.sp),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            content = content,
        )
    }
}

/** Collapsible group: an uppercase label that reveals a soft card of controls. Used for "Advanced". */
@Composable
private fun Section(
    title: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickableText { expanded = !expanded }
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.8.sp),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                "⌄",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(rotation),
            )
        }
        Spacer(Modifier.height(6.dp))
        AnimatedVisibility(expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                content = content,
            )
        }
    }
}

/**
 * Neutral "Full" chip marking a Full-only control: outline only, never the warm focus light — amber
 * means focus, and an upsell isn't one.
 */
@Composable
private fun ProPill() {
    val shape = RoundedCornerShape(50)
    Text(
        stringResource(R.string.settings_pro_badge),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.5.sp),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(shape)
            .border(1.dp, ProPillBorder, shape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private val ProPillBorder = Color(0xFF4A4A4E)

/**
 * The single row scaffold every setting uses: title (+ optional subtitle) on the left, a trailing
 * control on the right. When [locked] it greys out, shows a PRO pill instead of the control, and
 * routes taps to the Full upsell — so a locked control reads uniformly across the whole screen.
 */
@Composable
private fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    locked: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val lockedTap = LocalLockedTap.current
    val effectiveClick = if (locked) lockedTap else onClick
    Row(
        modifier
            .fillMaxWidth()
            .then(if (effectiveClick != null) Modifier.clickableText(effectiveClick) else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).alpha(if (locked) 0.45f else 1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        if (locked) ProPill() else trailing?.invoke()
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, locked: Boolean = false) {
    SettingRow(
        title = label,
        locked = locked,
        trailing = { Switch(checked = checked, onCheckedChange = onChange, colors = minimalSwitchColors()) },
    )
}

/**
 * Switch colors with a clearly visible OFF thumb. The default Material3 off state renders the
 * thumb and track in near-identical dark grays on the AMOLED theme, which reads as "disabled".
 */
@Composable
private fun minimalSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedBorderColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.secondary,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
)

@Composable
private fun ActionRow(title: String, subtitle: String, locked: Boolean = false, onClick: () -> Unit) {
    SettingRow(
        title = title,
        subtitle = subtitle,
        locked = locked,
        onClick = onClick,
        trailing = {
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.secondary)
        },
    )
}

/**
 * A permission entry: title + description, with a status on the right. Granted shows a quiet
 * checked label; ungranted routes a tap to the relevant system settings screen.
 */
@Composable
private fun PermissionRow(title: String, desc: String, granted: Boolean, onGrant: () -> Unit) {
    SettingRow(
        title = title,
        subtitle = desc,
        onClick = if (granted) null else onGrant,
        trailing = {
            if (granted) {
                Text(
                    "✓ " + stringResource(R.string.settings_perm_granted),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            } else {
                Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        },
    )
}

/** A list item with a text action on the right (remove / show …). */
@Composable
private fun ManageRow(label: String, action: String, enabled: Boolean = true, onAction: () -> Unit) {
    SettingRow(
        title = label,
        trailing = {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier = if (enabled) Modifier.clickableText(onAction) else Modifier,
            )
        },
    )
}

/** A label + right-aligned value, over a minimal slider. Collapses to a locked row when gated. */
@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
    locked: Boolean = false,
) {
    if (locked) {
        SettingRow(title = label, subtitle = valueText, locked = true)
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        }
        MinimalSlider(value, min, max, onChange = onChange)
    }
}

/**
 * A [LabeledSlider] whose value is only written when the finger lifts, and whose *loosening*
 * direction has to pass through the release pause. Live-writing while scrubbing is fine for a
 * cosmetic size, but here lowering the value weakens a lock, and asking to confirm mid-drag would
 * fire on every pixel. [onLower] gets the target value, the commit, and a cancel that snaps the
 * knob back to what's still saved.
 */
@Composable
private fun GuardedSlider(
    label: String,
    valueText: @Composable (Int) -> String,
    value: Int,
    min: Int,
    max: Int,
    onCommit: (Int) -> Unit,
    onLower: (target: Int, confirm: () -> Unit, cancel: () -> Unit) -> Unit,
) {
    // Keyed on the saved value so an outside change (import, reset) re-syncs the knob.
    var draft by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(valueText(draft), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        }
        MinimalSlider(
            draft, min, max,
            onCommit = {
                val target = draft
                when {
                    target == value -> Unit
                    target < value -> onLower(target, { onCommit(target) }, { draft = value })
                    else -> onCommit(target)
                }
            },
        ) { draft = it }
    }
}

@Composable
private fun SizeSlider(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit, locked: Boolean = false) {
    LabeledSlider(label, stringResource(R.string.settings_size_value, value), value, min, max, onChange, locked)
}

@Composable
private fun DpSlider(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit, locked: Boolean = false) {
    LabeledSlider(label, stringResource(R.string.settings_dp_value, value), value, min, max, onChange, locked)
}

/** Pill-style option selector. Collapses to a locked row (label + current option) when gated. */
@Composable
private fun SegmentedSelector(
    label: String,
    options: List<String>,
    selected: Int,
    locked: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    if (locked) {
        SettingRow(
            title = label,
            subtitle = options.getOrNull(selected.coerceIn(0, (options.size - 1).coerceAtLeast(0))),
            locked = true,
        )
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            options.forEachIndexed { index, opt ->
                val isSelected = selected == index
                Text(
                    opt,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickableText { onSelect(index) }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * Centered card pitching Foco Full when a locked control is tapped. [price] is the localized price
 * from Play Billing; null (no billing yet) leaves the line out.
 */
@Composable
private fun ProUpsellSheet(onDismiss: () -> Unit, onUnlock: () -> Unit, price: String? = null) {
    MinimalMenu(onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 28.dp)
                .padding(top = 4.dp, bottom = 12.dp),
        ) {
            ProPill()
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.settings_pro_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.settings_pro_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (price != null) {
                Spacer(Modifier.height(14.dp))
                Text(price, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(22.dp))
            Text(
                stringResource(R.string.settings_pro_cta),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.surface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurface)
                    .clickableText(onUnlock)
                    .padding(vertical = 14.dp),
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BlockQuietAction(stringResource(R.string.block_not_now), onClick = onDismiss)
            }
        }
    }
}

/** Opens a system settings screen by action, swallowing the rare ActivityNotFound. */
private fun openSystemSettings(context: Context, action: String) {
    runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
