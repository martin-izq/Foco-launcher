package com.martin.foco.ui

import com.martin.foco.util.formatTimeLeft
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.martin.foco.R
import com.martin.foco.data.FocusNow
import com.martin.foco.data.FocusSession
import com.martin.foco.data.minuteOfDayLabel
import com.martin.foco.ui.theme.focusLight
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Firm full-screen block (on the [BlockScreen] scaffold) when trying to open a distracting app
 * during an active focus session. No countdown and no escape hatch — the pause is on purpose — but
 * it says when it ends, and offers a way to look at the rules instead of a dead end.
 */
@Composable
fun FocusBlockDialog(
    appLabel: String,
    focus: FocusNow?,
    onSeeFocus: () -> Unit,
    onDismiss: () -> Unit,
) {
    BlockScreen(
        kicker = stringResource(R.string.focus_kicker),
        appLabel = appLabel,
        onBack = onDismiss,
        showClose = true,
    ) {
        if (focus != null) FocusPauseDetails(focus) else BlockBody(stringResource(R.string.focus_block_body))
        PauseExit(onSeeFocus)
    }
}

/**
 * The bottom every firm pause shares: a ghost pill to the focus rules, so the screen is never a dead
 * end with nothing under the message. The way home is the ✕ on top.
 */
@Composable
fun ColumnScope.PauseExit(onSeeFocus: () -> Unit) {
    Spacer(Modifier.weight(1f))
    BlockPrimaryAction(stringResource(R.string.block_see_focus), onClick = onSeeFocus)
}

/**
 * When the running focus ends: "Focus until HH:MM", a ring with what's left, the session's name and
 * "until HH:MM today". Moves with the clock.
 */
@Composable
fun ColumnScope.FocusPauseDetails(focus: FocusNow) {
    val now = rememberNow()
    val nowMs = remember(now, focus) { System.currentTimeMillis() }
    val until = focus.endMs?.let { clockLabel(it) }
    BlockBody(
        if (until != null) stringResource(R.string.focus_until_title, until)
        else stringResource(R.string.focus_no_end)
    )
    val fraction = focus.remainingFraction(nowMs)
    Spacer(Modifier.weight(1f))
    if (fraction != null && focus.endMs != null) {
        FocusRing(fraction) {
            Text(
                formatTimeLeft(focus.endMs - nowMs),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 30.sp, fontWeight = FontWeight.Light),
                color = focusLight,
            )
            Text(
                stringResource(R.string.focus_ring_left),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))
    }
    Text(
        focusName(focus),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    // Not past midnight: a late focus ends tomorrow, and the line on top already says when.
    if (until != null && focus.endsOn(now.toLocalDate())) {
        Text(
            stringResource(R.string.focus_until_today, until),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** Display name of the running focus: the session's own name, a generic one, or "manual focus". */
@Composable
fun focusName(focus: FocusNow): String = when {
    focus.sessionName == null -> stringResource(R.string.focus_manual_name)
    focus.sessionName.isBlank() -> stringResource(R.string.focus_session_generic)
    else -> stringResource(R.string.focus_session_named, focus.sessionName)
}

/** Thin track with the warm arc of what's left (of a focus, or of a pause), [fraction] from 12 o'clock. */
@Composable
fun FocusRing(fraction: Float, content: @Composable ColumnScope.() -> Unit) {
    val light = focusLight
    val track = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(168.dp)
            .drawBehind {
                val stroke = 3.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(2.dp.toPx()))
                drawArc(
                    light, -90f, 360f * fraction, false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** HH:mm of an epoch instant in the device's zone. */
fun clockLabel(epochMs: Long): String =
    java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        .let { "%02d:%02d".format(it.hour, it.minute) }

/**
 * Quick focus control. Starting is its own positive screen ([FocusStartScreen]); a running focus
 * sits on the [BlockScreen] scaffold with when it ends. Ending early is the destructive action and
 * the caller routes it through the release pause; strict mode ([locked]) offers no exit at all.
 */
@Composable
fun FocusControlScreen(
    active: Boolean,
    locked: Boolean,
    focus: FocusNow?,
    onSeeFocus: () -> Unit,
    startMinutes: Int,
    allowIndefinite: Boolean,
    resumeLabel: String?,
    untilLabel: String?,
    onStart: (minutes: Int?) -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!active) {
        FocusStartScreen(startMinutes, allowIndefinite, resumeLabel, onStart, onResume, onDismiss)
        return
    }
    BlockScreen(
        kicker = stringResource(R.string.focus_control_kicker),
        appLabel = stringResource(R.string.focus_control_active),
        onBack = onDismiss,
        showClose = true,
        closeLabel = stringResource(R.string.focus_keep),
    ) {
        if (focus != null) FocusPauseDetails(focus)
        else if (untilLabel != null) BlockBody(stringResource(R.string.focus_locked_msg, untilLabel))
        if (locked) {
            // Strict mode: locked until it ends — no exit, but it says until when, and where to look.
            PauseExit(onSeeFocus)
        } else {
            Spacer(Modifier.weight(1f))
            BlockPrimaryAction(stringResource(R.string.focus_end_early), onClick = onStop, quiet = true)
        }
    }
}

/**
 * Starting a focus, deliberately *not* the block scaffold: this is a choice, not a pause. A calm
 * page with a steady (not breathing) warm light, the session's name, the minutes and the end time
 * moving with the slider, and one filled "Start".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusStartScreen(
    startMinutes: Int,
    allowIndefinite: Boolean,
    resumeLabel: String?,
    onStart: (minutes: Int?) -> Unit,
    onResume: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    // 0 = no end time. Strict mode needs one, so there the scale starts at 5.
    val min = if (allowIndefinite) 0 else 5
    var mins by remember { mutableIntStateOf(startMinutes.coerceIn(min, 120)) }
    val open = mins == 0
    val focusManager = LocalFocusManager.current
    val typing = WindowInsets.isImeVisible
    // Read with the clock, so the end time doesn't go stale while the page is open.
    val now = rememberNow()
    val light = focusLight
    val until = remember(now, mins) { clockLabel(System.currentTimeMillis() + mins * 60_000L) }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickableText { focusManager.clearFocus() }
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to light.copy(alpha = 0.16f),
                            1f to Color.Transparent,
                        ),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.height * 0.55f,
                    )
                )
            }
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(R.string.focus_control_start).uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
            color = MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.focus_manual_name),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 40.sp, fontWeight = FontWeight.Light),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            if (open) stringResource(R.string.focus_dur_until_off) else stringResource(R.string.focus_start_until, until),
            style = MaterialTheme.typography.titleMedium,
            color = focusLight,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.weight(1f))
        NumberInput(
            mins, min..120, { mins = it },
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 88.sp, fontWeight = FontWeight.Light),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxWidth(),
            format = { if (it == 0) "—" else it.toString() },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(if (open) R.string.focus_no_end_short else R.string.focus_min_label).uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))
        Box(Modifier.width(240.dp)) {
            MinimalSlider(mins, min, 120) { mins = it }
        }
        Spacer(Modifier.weight(1f))
        FilledPill(stringResource(R.string.focus_start_button), Modifier.fillMaxWidth()) { onStart(mins.takeIf { it > 0 }) }
        // The keypad takes half the screen: while typing only the number and Start stay.
        if (resumeLabel != null && !typing) {
            Spacer(Modifier.height(12.dp))
            BlockPrimaryAction(resumeLabel, onClick = onResume, quiet = true)
        }
        Spacer(Modifier.height(28.dp))
    }
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(top = 4.dp, end = 12.dp), contentAlignment = Alignment.TopEnd) {
        CloseButton(stringResource(R.string.block_not_now), onDismiss)
    }
}

/** Editor for a focus session: start/end times (spin wheels) and active weekdays. */
@Composable
fun FocusSessionEditorDialog(
    session: FocusSession,
    isNew: Boolean,
    onSave: (FocusSession) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var start by remember { mutableIntStateOf(session.start) }
    var end by remember { mutableIntStateOf(session.end) }
    var days by remember { mutableStateOf(session.days) }
    var name by remember { mutableStateOf(session.name) }
    val valid = end > start && days.isNotEmpty()

    MinimalDialog(onDismiss) {
        DialogTitle(stringResource(R.string.focus_session_edit), onDismiss)
        Spacer(Modifier.height(16.dp))
        MinimalTextField(name, { name = it.take(24) }, stringResource(R.string.focus_session_name_label), Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TimeWheel(stringResource(R.string.focus_start), start) { start = it }
            TimeWheel(stringResource(R.string.focus_end), end) { end = it }
        }
        Spacer(Modifier.height(16.dp))
        DayChips(days) { d -> days = if (d in days) days - d else days + d }
        if (!valid) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.focus_invalid),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
        DialogActions {
            if (!isNew) DialogButton(stringResource(R.string.common_remove), destructive = true, onClick = onDelete)
            DialogButton(
                stringResource(R.string.common_save),
                enabled = valid,
                onClick = { onSave(session.copy(start = start, end = end, days = days, name = name.trim())) },
            )
        }
    }
}

/** Formats a session for a settings row, e.g. "Trabajo · 09:00–18:00 · M T W". */
fun focusSessionLabel(session: FocusSession): String {
    val locale = Locale.getDefault()
    val days = (1..7)
        .filter { it in session.days }
        .joinToString(" ") { DayOfWeek.of(it).getDisplayName(TextStyle.NARROW, locale) }
    val prefix = if (session.name.isNotBlank()) "${session.name}  ·  " else ""
    return "$prefix${minuteOfDayLabel(session.start)}–${minuteOfDayLabel(session.end)}  ·  $days"
}

/** Start/end time as two spin wheels (hour + 5-min steps) under a small label; a tap types it. */
@Composable
private fun TimeWheel(label: String, value: Int, onChange: (Int) -> Unit) {
    val hour = value / 60
    val minute = value % 60
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeableWheel(24, 1, hour, { h -> onChange(h * 60 + minute) }, Modifier.width(46.dp))
            Text(
                ":",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            TypeableWheel(60, 5, minute, { m -> onChange(hour * 60 + m) }, Modifier.width(46.dp))
        }
    }
}

@Composable
private fun DayChips(days: Set<Int>, onToggle: (Int) -> Unit) {
    val locale = Locale.getDefault()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..7).forEach { d ->
            val selected = d in days
            Text(
                DayOfWeek.of(d).getDisplayName(TextStyle.NARROW, locale),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickableText { onToggle(d) }
                    .padding(vertical = 8.dp),
            )
        }
    }
}
