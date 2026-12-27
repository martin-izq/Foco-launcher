package com.martin.foco.ui

import com.martin.foco.ui.theme.focusLight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import android.app.Activity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.martin.foco.LauncherViewModel
import com.martin.foco.R
import androidx.compose.ui.res.stringResource
import com.martin.foco.data.AppInfo
import com.martin.foco.data.BlockDecision
import com.martin.foco.data.decideBlock
import com.martin.foco.data.focusNow
import com.martin.foco.data.minuteOfDayLabel
import com.martin.foco.data.LauncherSettings.Companion.DIR_LEFT
import com.martin.foco.service.NotificationService
import com.martin.foco.util.setDnd
import com.martin.foco.data.LauncherSettings.Companion.DIR_RIGHT
import com.martin.foco.data.LauncherSettings.Companion.DIR_UP
import com.martin.foco.ui.widgets.LocalWidgetController
import com.martin.foco.ui.widgets.WidgetPicker
import com.martin.foco.ui.widgets.WidgetScreen
import kotlinx.coroutines.launch

private enum class Overlay { None, ScreenTime, Settings, YourFocus }

/** The two full-screen surfaces that can live on a side gesture. Quick-launch is an action, not a screen. */
private enum class SideScreen { Widgets, Drawer }

@Composable
fun LauncherRoot(vm: LauncherViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val settingsLoaded by vm.settingsLoaded.collectAsState()
    val scope = rememberCoroutineScope()

    // Gesture layout: widgets, quick-launch and the drawer each own one of {left, right, up}
    // (a permutation). "Down" is always the notification shade.
    val widgetsDir = state.settings.widgetsDir
    val quickDir = state.settings.quickLaunchDir
    val drawerDir = state.settings.drawerDir
    val quickLaunchPackage = state.settings.quickLaunchPackage

    // Which side screen (if any) sits at each direction.
    fun screenAt(dir: Int): SideScreen? = when (dir) {
        widgetsDir -> SideScreen.Widgets
        drawerDir -> SideScreen.Drawer
        else -> null // quick-launch lives here; it's an action, not a page
    }

    val leftScreen = screenAt(DIR_LEFT)
    val rightScreen = screenAt(DIR_RIGHT)
    val upScreen = screenAt(DIR_UP)

    val hasLeft = leftScreen != null
    val hasRight = rightScreen != null
    val homeIndex = if (hasLeft) 1 else 0
    val leftPageIndex = 0
    val rightPageIndex = homeIndex + 1
    val pageCount = 1 + (if (hasLeft) 1 else 0) + (if (hasRight) 1 else 0)

    // Horizontal axis: side screens ↔ Home. Vertical axis (only if a screen is assigned "up").
    // Recreate both pagers whenever the gesture layout changes so they start fresh at Home with the
    // right indices/pageCount. Persisting a single state across layout changes left the horizontal
    // pager with a stale currentPage/pageCount and broke swiping toward one side.
    val horizontalPager = key(widgetsDir, quickDir, drawerDir) {
        rememberPagerState(initialPage = homeIndex, pageCount = { pageCount })
    }
    val verticalPager = key(widgetsDir, quickDir, drawerDir) {
        rememberPagerState(pageCount = { 2 })
    }
    val homeIndexState = rememberUpdatedState(homeIndex)
    // Effects that outlive a layout change (goHome) must read the current pager instances.
    val horizontalPagerRef = rememberUpdatedState(horizontalPager)
    val verticalPagerRef = rememberUpdatedState(verticalPager)
    val hasUpScreen = upScreen != null

    val widgetController = LocalWidgetController.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Is the drawer the currently visible page? (for keyboard dismissal)
    val inDrawer = when (drawerDir) {
        DIR_UP -> horizontalPager.currentPage == homeIndex && verticalPager.currentPage == 1
        DIR_LEFT -> horizontalPager.currentPage == leftPageIndex
        DIR_RIGHT -> horizontalPager.currentPage == rightPageIndex
        else -> false
    }
    LaunchedEffect(inDrawer) {
        if (!inDrawer) {
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }

    var overlay by remember { mutableStateOf(Overlay.None) }
    // Settings opened from "Your focus" › more rules land on the focus page.
    var settingsOnFocus by remember { mutableStateOf(false) }
    // Where back from "Your focus" returns (home, Settings or Screen time).
    var yourFocusBack by remember { mutableStateOf(Overlay.None) }
    var widgetQuery by remember { mutableStateOf("") }
    var showPickFavorites by remember { mutableStateOf(false) }
    var optionsApp by remember { mutableStateOf<AppInfo?>(null) }
    // Whether the current options menu was opened from the app drawer (hides home-only actions).
    var optionsFromDrawer by remember { mutableStateOf(false) }
    var showWidgetPicker by remember { mutableStateOf(false) }
    var renameApp by remember { mutableStateOf<AppInfo?>(null) }
    var frictionApp by remember { mutableStateOf<AppInfo?>(null) }
    var limitApp by remember { mutableStateOf<AppInfo?>(null) }
    var overLimitApp by remember { mutableStateOf<AppInfo?>(null) }
    var focusBlockApp by remember { mutableStateOf<AppInfo?>(null) }
    // Single gate for every change that loosens a lock, wherever it's triggered from. Its host is
    // rendered last in this Box so the pause lands above Settings and above any open dialog.
    val releaseGate = rememberReleaseGate()

    // Show/hide the system status bar per the setting.
    val view = LocalView.current
    val hideStatusBar = state.settings.hideStatusBar
    LaunchedEffect(hideStatusBar) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideStatusBar) controller.hide(WindowInsetsCompat.Type.statusBars())
        else controller.show(WindowInsetsCompat.Type.statusBars())
    }

    // Tick every minute so focus sessions activate/deactivate on schedule. During an active
    // session, distracting apps are "blocked": greyed out and non-launchable across the UI.
    val nowTick = rememberNow(state.settings.manualFocusUntil)
    val nowMs = System.currentTimeMillis()
    val sessionNow = state.settings.focusSessions.firstOrNull {
        it.isActiveAt(nowTick.dayOfWeek.value, nowTick.hour * 60 + nowTick.minute)
    }
    // Scheduled focus counts unless the user "skipped" the current window; manual focus forces it on.
    val scheduledActive = sessionNow != null && nowMs >= state.settings.focusSkipUntil
    val manualActive = nowMs < state.settings.manualFocusUntil
    val focusActiveNow = scheduledActive || manualActive
    // A scheduled session is in its window right now but was skipped → can be resumed.
    val sessionSkipped = sessionNow != null && nowMs < state.settings.focusSkipUntil
    val blockedPackages = if (focusActiveNow) state.settings.distracting else emptySet()
    // Same source as the pause screens, so the lamp and the ring never name different end times.
    val focusUntil: String? = state.settings.focusNow(nowTick)?.endMs?.let { clockLabel(it) }
    // Whether something with a set end is running, even under an open-ended manual focus.
    val fixedEnd: String? = focusUntil ?: sessionNow?.takeIf { scheduledActive }?.let { minuteOfDayLabel(it.end) }
    // Strict mode: while an active focus has a fixed end (not indefinite), it can't be exited.
    val focusLocked = state.settings.strictFocus && focusActiveNow && fixedEnd != null
    var showFocusControl by remember { mutableStateOf(false) }
    var askUsageAccess by remember { mutableStateOf(false) }
    // Back from Android's settings with the access granted: go on to what they had tapped for.
    LaunchedEffect(askUsageAccess, state.usage.hasPermission) {
        if (askUsageAccess && state.usage.hasPermission) {
            askUsageAccess = false
            overlay = Overlay.ScreenTime
        }
    }

    // Do Not Disturb during focus (needs DND access granted). The accessibility service does the
    // same while Foco is in the background. Not before the settings load: their defaults say "no focus".
    if (settingsLoaded && state.settings.dndInFocus) {
        LaunchedEffect(focusActiveNow) { setDnd(view.context, focusActiveNow) }
    }

    // Unread notification badges (needs notification access granted).
    val notifCounts by NotificationService.counts.collectAsState()
    val badgeCounts = if (state.settings.showNotificationBadges) notifCounts else emptyMap()

    // Back to home when HOME is pressed
    fun resetToHome() {
        overlay = Overlay.None
        settingsOnFocus = false
        optionsApp = null
        renameApp = null
        frictionApp = null
        limitApp = null
        overLimitApp = null
        focusBlockApp = null
        showFocusControl = false
        yourFocusBack = Overlay.None
        showWidgetPicker = false
        widgetQuery = ""
        showPickFavorites = false
        releaseGate.consume()?.onCancel?.invoke()   // leaving mid-pause keeps the lock
        scope.launch { horizontalPagerRef.value.scrollToPage(homeIndexState.value) }
        scope.launch { verticalPagerRef.value.scrollToPage(0) }
    }
    LaunchedEffect(Unit) { vm.goHome.collect { resetToHome() } }
    // "See your focus" from any pause: dismiss the pause, open "Your focus" over home.
    val openFocus: () -> Unit = {
        resetToHome()
        overlay = Overlay.YourFocus
    }
    val openYourFocusFrom: (Overlay) -> Unit = { from ->
        yourFocusBack = from
        overlay = Overlay.YourFocus
    }
    val openFocusRequest by vm.openFocusRequest.collectAsState()
    LaunchedEffect(openFocusRequest) {
        if (openFocusRequest) {
            vm.openFocusRequest.value = false
            openFocus()
        }
    }

    val onAppClick: (AppInfo) -> Unit = { app ->
        // Same decision the system-wide guard uses (focus session → daily limit → friction).
        val usedMs = state.usage.perAppToday[app.packageName] ?: 0L
        val now = java.time.LocalDateTime.now()
        when (
            decideBlock(
                pkg = app.packageName,
                settings = state.settings,
                usedTodayMs = usedMs,
                nowMs = System.currentTimeMillis(),
                weekday = now.dayOfWeek.value,
                minuteOfDay = now.hour * 60 + now.minute,
            )
        ) {
            BlockDecision.FocusBlock -> focusBlockApp = app
            is BlockDecision.LimitReached -> overLimitApp = app
            is BlockDecision.Friction -> frictionApp = app
            BlockDecision.Allow -> vm.launch(app)
        }
    }
    val onAppLongClick: (AppInfo) -> Unit = { app -> optionsApp = app; optionsFromDrawer = false }
    val onDrawerAppLongClick: (AppInfo) -> Unit = { app -> optionsApp = app; optionsFromDrawer = true }

    // Quick-launch: route through onAppClick so it respects limits and focus blocks.
    val onQuickLaunch: (() -> Unit)? = quickLaunchPackage?.let { pkg ->
        {
            val app = state.allApps.firstOrNull { it.packageName == pkg }
            if (app != null) onAppClick(app) else vm.launchByPackage(pkg)
        }
    }

    // Reusable renderers for the two side screens.
    val renderWidgets: @Composable () -> Unit = {
        WidgetScreen(
            placements = state.widgets,
            onRemoveWidget = { id ->
                widgetController?.removeWidget(id)
                vm.removeWidget(id)
            },
            onResizeWidget = { id, heightDp -> vm.setWidgetHeight(id, heightDp) },
            onMoveWidget = { id, up -> vm.moveWidget(id, up) },
            onAddWidget = { showWidgetPicker = true },
        )
    }
    val renderDrawer: @Composable () -> Unit = {
        AppDrawer(
            state = state,
            onAppClick = onAppClick,
            onAppLongClick = onDrawerAppLongClick,
            // Swipe-down-to-home only makes sense when the drawer opens upward; otherwise the
            // horizontal pager handles going back.
            enableSwipeDownToHome = drawerDir == DIR_UP,
            onSwipeDownToHome = { scope.launch { verticalPager.animateScrollToPage(0) } },
            blockedPackages = blockedPackages,
            badgeCounts = badgeCounts,
        )
    }
    val renderSide: @Composable (SideScreen) -> Unit = { kind ->
        when (kind) {
            SideScreen.Widgets -> renderWidgets()
            SideScreen.Drawer -> renderDrawer()
        }
    }

    // Same length as last time, both holding the lamp and in the start screen. Strict mode never
    // starts an open-ended one.
    val startMinutes = state.settings.lastFocusMinutes.let { if (it == 0 && state.settings.strictFocus) 30 else it }
    var holdingLamp by remember { mutableStateOf(false) }
    val lampProgress by animateFloatAsState(
        if (holdingLamp) 1f else 0f,
        tween(if (holdingLamp) LAMP_HOLD_MS else 200, easing = LinearEasing),
        label = "lampHold",
    )
    val lampLit by animateFloatAsState(if (focusActiveNow) 1f else 0f, tween(800), label = "lampLit")
    val light = focusLight

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // The focus glow; it starts rising as the lamp is held. Drawn here and not by the home
            // page, so it stays still while swiping and is there on every screen, with no edge.
            .drawBehind {
                val glow = maxOf(lampLit, lampProgress * 0.4f)
                if (glow > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to light.copy(alpha = 0.28f * glow),
                                0.45f to light.copy(alpha = 0.12f * glow),
                                1f to Color.Transparent,
                            ),
                            center = Offset(size.width / 2f, 0f),
                            radius = size.height * 0.62f,
                        )
                    )
                }
            }
    ) {
        if (settingsLoaded && !state.settings.onboarded) {
            OnboardingScreen(state = state, vm = vm, onFinish = { vm.setOnboarded(true) })
        } else {
        when (overlay) {
            Overlay.ScreenTime -> ScreenTimeScreen(
                state = state,
                onBack = { overlay = Overlay.None },
            )
            Overlay.YourFocus -> {
                androidx.activity.compose.BackHandler { overlay = yourFocusBack; yourFocusBack = Overlay.None }
                YourFocusScreen(
                    state = state,
                    vm = vm,
                    gate = releaseGate,
                    onBack = { overlay = yourFocusBack; yourFocusBack = Overlay.None },
                    onAppOptions = { optionsApp = it; optionsFromDrawer = true },
                    onFocusControl = { showFocusControl = true },
                    onMoreRules = {
                        settingsOnFocus = true
                        overlay = Overlay.Settings
                    },
                )
            }
            Overlay.Settings -> SettingsScreen(
                state = state,
                vm = vm,
                gate = releaseGate,
                // Opened as "Your focus" › rules: back returns to "Your focus", not home.
                onBack = {
                    overlay = if (settingsOnFocus) Overlay.YourFocus else Overlay.None
                    settingsOnFocus = false
                },
                onOpenYourFocus = { settingsOnFocus = false; openYourFocusFrom(Overlay.Settings) },
                startOnFocus = settingsOnFocus,
            )
            // Keep adjacent pages composed so hosted AppWidgetHostViews are not detached/re-attached
            // every time we return (re-attaching left them collapsed and invisible until a resize).
            Overlay.None -> HorizontalPager(
                state = horizontalPager,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
            ) { hPage ->
                when {
                    hasLeft && hPage == leftPageIndex -> renderSide(leftScreen!!)
                    hasRight && hPage == rightPageIndex -> renderSide(rightScreen!!)
                    else -> {
                        // Home container. If a screen is assigned "up", nest it in a vertical pager.
                        val isHomeVisible = horizontalPager.currentPage == homeIndex &&
                            (!hasUpScreen || verticalPager.currentPage == 0) &&
                            overlay == Overlay.None
                        val home: @Composable () -> Unit = {
                            HomeScreen(
                                state = state,
                                isHomeVisible = isHomeVisible,
                                onAppClick = onAppClick,
                                onAppLongClick = onAppLongClick,
                                onOpenScreenTime = {
                                    if (state.usage.hasPermission) overlay = Overlay.ScreenTime else askUsageAccess = true
                                },
                                onOpenSettings = { overlay = Overlay.Settings },
                                onOpenClock = { vm.openAlarms() },
                                onOpenYourFocus = { openYourFocusFrom(Overlay.None) },
                                onQuickLaunch = onQuickLaunch,
                                quickLaunchDir = quickDir,
                                drawerDir = drawerDir,
                                blockedPackages = blockedPackages,
                                badgeCounts = badgeCounts,
                                focusActive = focusActiveNow,
                                focusUntil = focusUntil,
                                showFocusLamp = state.settings.showFocusOnHome,
                                onFocusTap = { showFocusControl = true },
                                onFocusHold = {
                                    vm.startManualFocus(startMinutes)
                                },
                                onHomeShown = vm::countHomeOpen,
                                onPickFavorites = { showPickFavorites = true },
                                lampLit = { lampLit },
                                lampProgress = { lampProgress },
                                onLampHolding = { holdingLamp = it },
                            )
                        }
                        if (upScreen != null) {
                            VerticalPager(
                                state = verticalPager,
                                beyondViewportPageCount = 1,
                                modifier = Modifier.fillMaxSize(),
                            ) { vPage ->
                                if (vPage == 0) home() else renderSide(upScreen)
                            }
                        } else {
                            home()
                        }
                    }
                }
            }
        }

        // Full-screen widget picker (hoisted here so it overlays the pager instead of bleeding
        // across pages when rendered inside a page).
        if (showWidgetPicker && widgetController != null) {
            WidgetPicker(
                controller = widgetController,
                onDismiss = { showWidgetPicker = false; widgetQuery = "" },
                initialQuery = widgetQuery,
            )
        }

        // Long-press app menu
        optionsApp?.let { app ->
            AppOptionsSheet(
                app = app,
                settings = state.settings,
                usedTodayMs = state.usage.perAppToday[app.packageName] ?: 0L,
                onDismiss = { optionsApp = null },
                onAddWidget = { widgetQuery = app.originalLabel; showWidgetPicker = true },
                onToggleFavorite = { vm.toggleFavorite(app) },
                onRename = { renameApp = app; optionsApp = null },
                onHide = { vm.setHidden(app, true) },
                // Marking goes straight through; unmarking is a loosening change and waits. The
                // sheet dismisses itself right after this callback, which is what lets the
                // full-screen pause show (it can't draw over the menu's own Dialog window).
                onToggleDistracting = {
                    if (app.packageName !in state.settings.distracting) {
                        vm.setDistracting(app, true)
                    } else {
                        releaseGate.ask(
                            ReleaseAction.Distracting(app.displayLabel(state.settings.renames))
                        ) { vm.setDistracting(app, false) }
                    }
                },
                onSetLimit = { limitApp = app; optionsApp = null },
                onInfo = { vm.openAppInfo(app) },
                onUninstall = { vm.uninstall(app) },
                onMoveUp = { vm.moveFavorite(app, up = true) },
                onMoveDown = { vm.moveFavorite(app, up = false) },
                showHomeOptions = !optionsFromDrawer,
            )
        }

        // Empty home → "Pick favorites" (up to six, same list as onboarding)
        if (showPickFavorites) {
            AppChecklistDialog(
                title = stringResource(R.string.home_pick_favorites),
                apps = rankForDistraction(state.visibleApps, state),
                confirmText = { n -> stringResource(R.string.your_focus_add_n, n) },
                onConfirm = { vm.addFavorites(it) },
                onDismiss = { showPickFavorites = false },
                max = 6,
            )
        }

        // Rename dialog
        renameApp?.let { app ->
            RenameDialog(
                app = app,
                currentName = state.settings.renames[app.packageName] ?: app.originalLabel,
                onConfirm = { vm.rename(app, it) },
                onDismiss = { renameApp = null },
            )
        }

        // Friction screen
        frictionApp?.let { app ->
            FrictionDialog(
                appLabel = app.displayLabel(state.settings.renames),
                usedTodayMs = state.usage.perAppToday[app.packageName] ?: 0L,
                totalTodayMs = state.usage.totalTodayMs,
                seconds = state.settings.frictionSeconds,
                onProceed = { vm.launch(app); frictionApp = null },
                onDismiss = { frictionApp = null },
            )
        }

        // Time-limit picker (from the app options menu). Setting a first limit or tightening one is
        // immediate; raising or clearing an existing limit waits.
        limitApp?.let { app ->
            val current = state.settings.appLimits[app.packageName]
            TimeLimitDialog(
                appLabel = app.displayLabel(state.settings.renames),
                currentMinutes = current,
                usedTodayMs = if (state.usage.hasPermission) state.usage.perAppToday[app.packageName] ?: 0L else null,
                onSelect = { minutes ->
                    limitApp = null
                    if (current != null && (minutes == null || minutes > current)) {
                        releaseGate.ask(
                            ReleaseAction.Limit(app.displayLabel(state.settings.renames), minutes)
                        ) { vm.setAppLimit(app, minutes) }
                    } else {
                        vm.setAppLimit(app, minutes)
                    }
                },
                onDismiss = { limitApp = null },
            )
        }

        // Daily limit reached → firm block (no way back into the app until tomorrow)
        overLimitApp?.let { app ->
            LimitReachedDialog(
                appLabel = app.displayLabel(state.settings.renames),
                usedTodayMs = state.usage.perAppToday[app.packageName] ?: 0L,
                limitMinutes = state.settings.appLimits[app.packageName] ?: 0,
                onSeeFocus = openFocus,
                onDismiss = { overLimitApp = null },
            )
        }

        // Distracting app tapped during a focus session → firm block message
        focusBlockApp?.let { app ->
            FocusBlockDialog(
                appLabel = app.displayLabel(state.settings.renames),
                focus = state.settings.focusNow(nowTick),
                onSeeFocus = openFocus,
                onDismiss = { focusBlockApp = null },
            )
        }

        if (askUsageAccess) UsageAccessDialog(onDismiss = { askUsageAccess = false })

        // Quick focus control (start manual focus / resume / exit current focus)
        if (showFocusControl) {
            val focusNameText = state.settings.focusNow(nowTick)?.let { focusName(it) }
                ?: stringResource(R.string.focus_manual_name)
            FocusControlScreen(
                active = focusActiveNow,
                locked = focusLocked,
                focus = state.settings.focusNow(nowTick),
                onSeeFocus = openFocus,
                startMinutes = startMinutes,
                allowIndefinite = !state.settings.strictFocus,
                resumeLabel = if (sessionSkipped && sessionNow != null) stringResource(R.string.focus_resume) else null,
                untilLabel = fixedEnd,
                onStart = { mins ->
                    vm.startManualFocus(mins ?: 0)
                    showFocusControl = false
                },
                onResume = {
                    vm.setFocusSkipUntil(0L)
                    showFocusControl = false
                },
                onStop = {
                    val stop = {
                        vm.setManualFocusUntil(0L)
                        if (scheduledActive && sessionNow != null) {
                            val end = sessionNow.end
                            val endEpoch = java.time.LocalDate.now().atTime(end / 60, end % 60)
                                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                            vm.setFocusSkipUntil(endEpoch)
                        }
                    }
                    showFocusControl = false
                    // Ending before the end time loosens the lock, so it waits like any other
                    // release. An open-ended manual focus has no time to end "early": it stops now.
                    if (fixedEnd != null) {
                        releaseGate.ask(ReleaseAction.FocusEnd(focusNameText, fixedEnd)) { stop() }
                    } else stop()
                },
                onDismiss = { showFocusControl = false },
            )
        }
        }

        // The pause before any lock gets loosened. Last in the Box on purpose: it has to land above
        // Settings (where most of these changes start) and above every other overlay.
        ReleaseGateHost(releaseGate)
    }
}
