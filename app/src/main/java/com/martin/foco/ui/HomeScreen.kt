package com.martin.foco.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.martin.foco.LauncherUiState
import com.martin.foco.R
import com.martin.foco.data.AppInfo
import com.martin.foco.data.LauncherSettings.Companion.DIR_LEFT
import com.martin.foco.data.LauncherSettings.Companion.DIR_RIGHT
import com.martin.foco.data.LauncherSettings.Companion.DIR_UP
import com.martin.foco.ui.theme.FocusWarm
import com.martin.foco.service.NotificationAccessibilityService
import com.martin.foco.util.formatDuration
import com.martin.foco.util.openNotificationShade
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: LauncherUiState,
    isHomeVisible: Boolean,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    onOpenScreenTime: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenClock: () -> Unit,
    onOpenYourFocus: () -> Unit = {},
    onQuickLaunch: (() -> Unit)? = null,
    quickLaunchDir: Int = DIR_RIGHT,
    drawerDir: Int = DIR_UP,
    blockedPackages: Set<String> = emptySet(),
    badgeCounts: Map<String, Int> = emptyMap(),
    focusActive: Boolean = false,
    focusUntil: String? = null,
    showFocusLamp: Boolean = false,
    onFocusTap: () -> Unit = {},
    onFocusHold: () -> Unit = {},
    onHomeShown: () -> Unit = {},
    onPickFavorites: () -> Unit = {},
) {
    val s = state.settings
    // The gesture hints (help line + edge marks) show the first few times only. Counted on leaving
    // (swipe away, app opened, screen off), so they never vanish while the user is reading them.
    val gestureHint = s.gestureHintActive(System.currentTimeMillis())
    LifecycleResumeEffect(isHomeVisible, gestureHint) {
        onPauseOrDispose { if (isHomeVisible && gestureHint) onHomeShown() }
    }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(10_000)
        }
    }

    val context = LocalContext.current
    val quickLaunch = rememberUpdatedState(onQuickLaunch)
    val quickDir = rememberUpdatedState(quickLaunchDir)
    // Home content follows the finger while doing the quick-launch swipe, then springs back.
    var quickOffset by remember { mutableFloatStateOf(0f) }
    val animScope = rememberCoroutineScope()
    // Track the battery level live while it's shown: the sticky ACTION_BATTERY_CHANGED gives the
    // current value on register and pushes updates as it changes, so the % doesn't sit stale while
    // the home stays open. The receiver is torn down as soon as the setting turns off.
    val battery = remember { mutableStateOf<Int?>(null) }
    DisposableEffect(s.showBattery) {
        if (!s.showBattery) {
            battery.value = null
            onDispose {}
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    intent?.let { battery.value = batteryPercent(it) }
                }
            }
            val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            sticky?.let { battery.value = batteryPercent(it) }
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }
    }

    val horizontalAlign = when (s.homeAlign) {
        1 -> Alignment.CenterHorizontally
        2 -> Alignment.End
        else -> Alignment.Start
    }
    val textAlign = when (s.homeAlign) {
        1 -> TextAlign.Center
        2 -> TextAlign.End
        else -> TextAlign.Start
    }

    val lampShown = showFocusLamp || focusActive
    var holdingLamp by remember { mutableStateOf(false) }
    val lampProgress by animateFloatAsState(
        if (holdingLamp) 1f else 0f,
        tween(if (holdingLamp) LAMP_HOLD_MS else 200, easing = LinearEasing),
        label = "lampHold",
    )
    val lit by animateFloatAsState(if (focusActive) 1f else 0f, tween(800), label = "lampLit")

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            // Warm "light on" glow from the lamp while in focus; it starts rising as the lamp is held.
            .drawBehind {
                val glow = maxOf(lit, lampProgress * 0.4f)
                if (glow > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to FocusWarm.copy(alpha = 0.28f * glow),
                                0.45f to FocusWarm.copy(alpha = 0.12f * glow),
                                1f to Color.Transparent,
                            ),
                            center = Offset(size.width / 2f, 0f),
                            radius = size.height * 0.62f,
                        )
                    )
                }
            }
            .graphicsLayer {
                if (quickLaunchDir == DIR_UP) translationY = quickOffset
                else translationX = quickOffset
            }
            .stableStatusBarsPadding()
            .pointerInput(Unit) {
                val thresholdPx = 60.dp.toPx()
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var decided = false
                    // 0 = don't capture (pagers handle it); 1 = swipe down (notifications);
                    // 2 = swipe toward the quick-launch direction (left/right/up).
                    var mode = 0
                    var fired = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val pc = change.positionChange()
                        totalDx += pc.x
                        totalDy += pc.y
                        if (!decided) {
                            if (abs(totalDy) > slop || abs(totalDx) > slop) {
                                decided = true
                                val vertical = abs(totalDy) >= abs(totalDx)
                                val hasQuick = quickLaunch.value != null
                                mode = when {
                                    // Swipe down always opens the notification shade.
                                    vertical && totalDy > 0 -> 1
                                    // Swipe up quick-launch (only when nothing else owns "up").
                                    vertical && hasQuick && quickDir.value == DIR_UP -> 2
                                    // Horizontal quick-launch. The quick side has no page, so the
                                    // pager stays at its edge and we capture the swipe here. The
                                    // finger direction is the OPPOSITE of the quick side: the pager
                                    // reveals a page-on-the-left with a finger-right (and vice
                                    // versa), so quick-on-the-right fires on finger-left, and
                                    // quick-on-the-left fires on finger-right.
                                    !vertical && hasQuick && quickDir.value == DIR_RIGHT && totalDx < 0 -> 2
                                    !vertical && hasQuick && quickDir.value == DIR_LEFT && totalDx > 0 -> 2
                                    else -> 0
                                }
                                if (mode == 0) break
                            }
                        }
                        if (mode != 0) {
                            change.consume()
                            if (mode == 2) {
                                // Move Home along the swipe axis (damped) as feedback.
                                val raw = if (quickDir.value == DIR_UP) totalDy else totalDx
                                quickOffset = raw * 0.5f
                            }
                            if (!fired) {
                                when (mode) {
                                    1 -> if (totalDy >= thresholdPx) {
                                        fired = true
                                        if (!openNotificationShade(context)) {
                                            android.widget.Toast.makeText(
                                                context,
                                                context.getString(R.string.home_notif_gesture_disabled),
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                    2 -> {
                                        val progress = if (quickDir.value == DIR_UP) abs(totalDy) else abs(totalDx)
                                        if (progress >= thresholdPx) {
                                            fired = true
                                            quickLaunch.value?.invoke()
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Spring Home back to its place once the finger lifts.
                    if (mode == 2 && quickOffset != 0f) {
                        animScope.launch {
                            animate(quickOffset, 0f, animationSpec = tween(220)) { v, _ -> quickOffset = v }
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    // Double tap on empty space locks the screen.
                    onDoubleTap = {
                        if (!NotificationAccessibilityService.lockScreen()) {
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.home_lock_disabled),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    // Long press opens Settings.
                    onLongPress = { onOpenSettings() },
                )
            },
        horizontalAlignment = horizontalAlign,
    ) {
        // In the flow, not over it: a swipe down that starts on the lamp still opens the shade.
        if (lampShown) {
            FocusLamp(
                active = focusActive,
                label = when {
                    focusActive && focusUntil != null -> stringResource(R.string.focus_start_until, focusUntil)
                    focusActive -> stringResource(R.string.home_focus_active)
                    gestureHint -> stringResource(R.string.home_focus_hint)
                    else -> null
                },
                labelColor = if (focusActive) FocusWarm else MaterialTheme.colorScheme.secondary,
                lit = { lit },
                progress = { lampProgress },
                onHolding = { holdingLamp = it },
                onHold = onFocusHold,
                onTap = onFocusTap,
            )
        }

        // Top spacer: pushes content down when the position is center or bottom
        if (s.verticalPos != 0) Spacer(Modifier.weight(1f))

        // Header: clock / date / battery
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, end = 28.dp, top = if (lampShown) 12.dp else 48.dp, bottom = 8.dp),
            horizontalAlignment = horizontalAlign,
        ) {
            if (s.showClock) {
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("HH:mm")),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = s.clockSize.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = textAlign,
                    // Long-press on the clock opens "Your focus"; a tap keeps opening alarms if enabled.
                    modifier = Modifier.combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (s.clockOpensAlarms) onOpenClock() },
                        onLongClick = onOpenYourFocus,
                    ),
                )
            }
            if (s.showDate) {
                val locale = Locale.getDefault()
                val dateText = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))
                    .replaceFirstChar { it.titlecase(locale) }
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = s.dateSize.sp),
                    color = MaterialTheme.colorScheme.secondary,
                    textAlign = textAlign,
                )
            }
            if (s.showBattery) {
                battery.value?.let { lvl ->
                    Text(
                        text = stringResource(R.string.home_battery, lvl),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        textAlign = textAlign,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        // Screen time summary
        if (s.showScreenTimeHome && state.usage.hasPermission) {
            Text(
                text = stringResource(
                    R.string.home_screentime_summary,
                    formatDuration(state.usage.totalTodayMs),
                    state.usage.unlocksToday,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = textAlign,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .padding(bottom = 8.dp)
                    .clickableText(onOpenScreenTime),
            )
        } else if (s.showScreenTimeHome) {
            Text(
                text = stringResource(R.string.home_screentime_enable),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .padding(bottom = 8.dp)
                    .clickableText(onOpenScreenTime),
            )
        }

        Spacer(Modifier.height(16.dp))

        // Favorites. Empty: say where the apps are (per the chosen gesture layout).
        if (state.favoriteApps.isEmpty()) {
            Text(
                text = stringResource(
                    when (drawerDir) {
                        DIR_LEFT -> R.string.home_empty_left
                        DIR_RIGHT -> R.string.home_empty_right
                        else -> R.string.home_empty_up
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
            Box(Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) {
                BlockPrimaryAction(stringResource(R.string.home_pick_favorites), onClick = onPickFavorites)
            }
        } else {
            state.favoriteApps.forEach { app ->
                AppRow(
                    label = app.displayLabel(s.renames),
                    fontSizeSp = s.favoritesSize,
                    verticalPaddingDp = s.favoritesSpacing,
                    textAlign = textAlign,
                    onClick = { onAppClick(app) },
                    onLongClick = { onAppLongClick(app) },
                    blocked = app.packageName in blockedPackages,
                    badge = badgeCounts[app.packageName] ?: 0,
                )
            }
        }

        // Bottom spacer: centers the block when the position is "center"
        if (s.verticalPos == 1) Spacer(Modifier.weight(1f))

        Spacer(Modifier.height(24.dp))

        // Help line: what lives on each side, read live from the gesture layout. Retires itself.
        if (gestureHint) {
            val quickLabel = state.allApps.firstOrNull { it.packageName == s.quickLaunchPackage }?.originalLabel
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val style = MaterialTheme.typography.labelLarge
                Text("‹ " + gestureNameAt(DIR_LEFT, s, quickLabel), style = style, color = HintGrey)
                Text("⌃ " + gestureNameAt(DIR_UP, s, quickLabel), style = style, color = HintGrey)
                Text(gestureNameAt(DIR_RIGHT, s, quickLabel) + " ›", style = style, color = HintGrey)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    // Hairline marks at both edges: there's something on each side. They retire with the help line.
    if (gestureHint) {
        EdgeMark(Modifier.align(Alignment.CenterStart).padding(start = 5.dp))
        EdgeMark(Modifier.align(Alignment.CenterEnd).padding(end = 5.dp))
    }
    }
}

private val HintGrey = Color(0xFF55555A)

@Composable
private fun EdgeMark(modifier: Modifier) {
    Box(modifier.size(width = 3.dp, height = 44.dp).clip(RoundedCornerShape(50)).background(Color(0xFF2A2A2E)))
}

/** What a home gesture direction leads to: widgets, the app list, or the quick-launch app. */
@Composable
fun gestureNameAt(dir: Int, s: com.martin.foco.data.LauncherSettings, quickLabel: String?): String = when (dir) {
    s.widgetsDir -> stringResource(R.string.gesture_widgets)
    s.drawerDir -> stringResource(R.string.gesture_apps)
    else -> quickLabel?.lowercase() ?: stringResource(R.string.gesture_quick)
}

/** Battery percentage from an ACTION_BATTERY_CHANGED intent, or null if it can't be read. */
private fun batteryPercent(intent: Intent): Int? {
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    return (level * 100) / scale
}
