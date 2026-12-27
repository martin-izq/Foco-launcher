package com.martin.foco.ui

import com.martin.foco.util.formatTimeLeft
import com.martin.foco.util.folded
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.martin.foco.LauncherUiState
import com.martin.foco.LauncherViewModel
import com.martin.foco.R
import com.martin.foco.data.AppInfo
import com.martin.foco.data.FocusSession
import com.martin.foco.data.LauncherSettings
import com.martin.foco.data.focusNow
import com.martin.foco.data.minuteOfDayLabel
import com.martin.foco.ui.theme.focusLight
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

/**
 * "Your focus": the one place that answers "what does Foco hold me to, and until when". Three parts
 * — now (the running focus or the next one), distractions (each with its rule and today's use) and
 * sessions — plus a multi-select to add distractions. The finer knobs (friction, enforcement) stay
 * in Settings › Focus, linked from here.
 */
@Composable
fun YourFocusScreen(
    state: LauncherUiState,
    vm: LauncherViewModel,
    gate: ReleaseGate,
    onBack: () -> Unit,
    onAppOptions: (AppInfo) -> Unit,
    onFocusControl: () -> Unit,
    onMoreRules: () -> Unit,
) {
    val s = state.settings
    val now = rememberNow(s.manualFocusUntil)
    var editorSession by remember { mutableStateOf<FocusSession?>(null) }
    var editorIsNew by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    PageScaffold(stringResource(R.string.your_focus_title), onBack) {
        NowCard(s, now, onFocusControl)

        // Distractions: marked apps and apps with a daily limit, each with what Foco does to it.
        val focusActive = s.focusNow(now) != null
        val apps = state.allApps
            .filter { it.packageName in s.distracting || it.packageName in s.appLimits }
            .sortedBy { it.originalLabel.folded() }
        Group(stringResource(R.string.your_focus_distractions, apps.size)) {
            if (apps.isEmpty()) {
                Text(
                    stringResource(R.string.your_focus_no_distractions),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
            apps.forEach { app ->
                val limit = s.appLimits[app.packageName]
                val usedMin = ((state.usage.perAppToday[app.packageName] ?: 0L) / 60_000).toInt()
                val rule = when {
                    limit != null -> stringResource(R.string.your_focus_rule_limit, limit, usedMin)
                    focusActive || !s.frictionEnabled -> stringResource(R.string.your_focus_rule_focus)
                    else -> stringResource(R.string.your_focus_rule_pause)
                }
                SettingRow(
                    title = app.displayLabel(s.renames),
                    onClick = { onAppOptions(app) },
                    trailing = {
                        Text(rule, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    },
                )
            }
            Text(
                stringResource(R.string.your_focus_add_row),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickableText { showAdd = true }.padding(vertical = 10.dp),
            )
        }

        Group(stringResource(R.string.your_focus_sessions, s.focusSessions.size)) {
            s.focusSessions.forEach { session ->
                val label = focusSessionLabel(session)
                // Strict mode: the session that's running can't be edited away to get out of it.
                val locked = s.strictFocus && System.currentTimeMillis() >= s.focusSkipUntil &&
                    session.isActiveAt(now.dayOfWeek.value, now.hour * 60 + now.minute)
                SettingRow(
                    title = session.name.ifBlank { stringResource(R.string.focus_session_generic) },
                    subtitle = if (locked) stringResource(R.string.settings_strict_locked) else sessionWhen(session),
                    onClick = if (locked) null else { { editorSession = session; editorIsNew = false } },
                    trailing = {
                        Switch(
                            checked = session.enabled,
                            enabled = !locked,
                            onCheckedChange = { on ->
                                if (on) vm.upsertFocusSession(session.copy(enabled = true))
                                else gate.ask(ReleaseAction.SessionOff(label)) {
                                    vm.upsertFocusSession(session.copy(enabled = false))
                                }
                            },
                            colors = minimalSwitchColors(),
                        )
                    },
                )
            }
            Text(
                stringResource(R.string.settings_focus_add),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickableText {
                        editorSession = FocusSession(
                            id = UUID.randomUUID().toString(),
                            start = 9 * 60,
                            end = 18 * 60,
                            days = setOf(1, 2, 3, 4, 5),
                        )
                        editorIsNew = true
                    }
                    .padding(vertical = 10.dp),
            )
        }

        Group {
            ActionRow(
                title = stringResource(R.string.your_focus_more_rules),
                subtitle = stringResource(R.string.your_focus_more_rules_desc),
                onClick = onMoreRules,
            )
        }
    }

    if (showAdd) {
        AppChecklistDialog(
            title = stringResource(R.string.your_focus_add_distractions),
            apps = rankForDistraction(state.visibleApps.filterNot { it.packageName in s.distracting }, state),
            confirmText = { n -> stringResource(R.string.your_focus_add_n, n) },
            onConfirm = { picked -> vm.addDistracting(picked) },
            onDismiss = { showAdd = false },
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

/** "Now": the running focus with its progress, or the next scheduled one. Tap to start or stop. */
@Composable
private fun NowCard(s: LauncherSettings, now: LocalDateTime, onFocusControl: () -> Unit) {
    val focus = s.focusNow(now)
    val nowMs = System.currentTimeMillis()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickableText(onFocusControl)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(
            stringResource(R.string.your_focus_now).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = if (focus != null) focusLight else MaterialTheme.colorScheme.secondary,
        )
        if (focus != null) {
            Text(
                focus.endMs?.let { stringResource(R.string.focus_until_title, clockLabel(it)) }
                    ?: stringResource(R.string.focus_no_end),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )
            focus.remainingFraction(nowMs)?.let { left ->
                Box(
                    Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp)
                        .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.outline),
                ) {
                    Box(Modifier.fillMaxWidth(1f - left).height(4.dp).clip(RoundedCornerShape(50)).background(focusLight))
                }
            }
            val name = focusName(focus)
            Text(
                focus.endMs?.let { stringResource(R.string.your_focus_left, formatTimeLeft(it - nowMs), name) } ?: name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            Text(
                nextSessionLabel(s, now) ?: stringResource(R.string.your_focus_none),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                stringResource(R.string.your_focus_start_hint),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** "Next: Mon 09:00 · Trabajo" for the soonest enabled session start in the coming week, or null. */
@Composable
private fun nextSessionLabel(s: LauncherSettings, now: LocalDateTime): String? {
    val minute = now.hour * 60 + now.minute
    val next = (0..7).firstNotNullOfOrNull { offset ->
        val day = now.plusDays(offset.toLong()).dayOfWeek.value
        s.focusSessions
            .filter { it.enabled && day in it.days && it.start < it.end && (offset > 0 || it.start > minute) }
            .minByOrNull { it.start }
            ?.let { offset to it }
    } ?: return null
    val (offset, session) = next
    val dayName = when (offset) {
        0 -> stringResource(R.string.your_focus_today)
        1 -> stringResource(R.string.your_focus_tomorrow)
        else -> now.plusDays(offset.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    }
    val name = session.name.ifBlank { stringResource(R.string.focus_session_generic) }
    return stringResource(R.string.your_focus_next, "$dayName ${minuteOfDayLabel(session.start)}", name)
}

/** "M T W T F · 09:00–18:00" for a session row. */
private fun sessionWhen(session: FocusSession): String {
    val locale = Locale.getDefault()
    val days = (1..7).filter { it in session.days }
        .joinToString(" ") { DayOfWeek.of(it).getDisplayName(TextStyle.NARROW, locale) }
    return "$days  ·  ${minuteOfDayLabel(session.start)}–${minuteOfDayLabel(session.end)}"
}

/** Social and video apps most people mean by "distraction"; listed first when there's no usage data. */
private val LIKELY_DISTRACTIONS = setOf(
    "com.instagram.android", "com.instagram.barcelona", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
    "com.twitter.android", "com.facebook.katana", "com.facebook.lite", "com.reddit.frontpage",
    "com.snapchat.android", "com.google.android.youtube", "com.pinterest", "com.linkedin.android",
    "tv.twitch.android.app", "com.tumblr", "com.bereal.ft",
)

/**
 * Orders apps for a "pick your distractions" list: by today's use when usage access is granted,
 * otherwise alphabetically with the usual social/video apps on top.
 */
fun rankForDistraction(apps: List<AppInfo>, state: LauncherUiState): List<AppInfo> =
    if (state.usage.hasPermission) {
        apps.sortedWith(
            compareByDescending<AppInfo> { state.usage.perAppToday[it.packageName] ?: 0L }
                .thenBy { it.originalLabel.folded() }
        )
    } else {
        apps.sortedWith(
            compareByDescending<AppInfo> { it.packageName in LIKELY_DISTRACTIONS }
                .thenBy { it.originalLabel.folded() }
        )
    }

/**
 * A scrollable list of apps with check boxes and one confirm button that names the count. Used to
 * add several distractions at once. [max] caps the selection (null = no cap).
 */
@Composable
fun AppChecklistDialog(
    title: String,
    apps: List<AppInfo>,
    confirmText: @Composable (Int) -> String,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    max: Int? = null,
) {
    var picked by remember { mutableStateOf(listOf<String>()) }
    MinimalMenuList(
        onDismiss,
        footer = {
            Box(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                DialogActions {
                    DialogButton(confirmText(picked.size), enabled = picked.isNotEmpty()) {
                        onConfirm(picked)
                        onDismiss()
                    }
                }
            }
        },
    ) {
        item { MenuHeader(kicker = stringResource(R.string.your_focus_title), title = title, onClose = onDismiss) }
        items(apps, key = { it.packageName }) { app ->
            val on = app.packageName in picked
            CheckRow(app.originalLabel, on, enabled = on || max == null || picked.size < max) {
                picked = if (on) picked - app.packageName else picked + app.packageName
            }
        }
    }
}

/** A label with a check box, the whole row tappable. [enabled] false dims it and ignores taps. */
@Composable
fun CheckRow(label: String, checked: Boolean, enabled: Boolean = true, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled || checked) 1f else 0.4f)
            .then(if (enabled) Modifier.clickableText(onToggle) else Modifier)
            .padding(horizontal = 28.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(shape)
                .then(
                    if (checked) Modifier.background(MaterialTheme.colorScheme.primary)
                    else Modifier.border(1.5.dp, MaterialTheme.colorScheme.secondary, shape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text("✓", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}
