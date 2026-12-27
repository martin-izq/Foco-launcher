package com.martin.foco.ui

import com.martin.foco.util.formatDuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.martin.foco.R
import com.martin.foco.ui.theme.focusLight
import java.util.Locale

/** Upper bound of the daily-limit slider, in minutes (1-minute steps from 0). */
private const val LIMIT_MAX_MIN = 120

/**
 * Picker for an app's daily time limit: a giant number, typed or driven by a slider, the same way a
 * manual focus duration is chosen in [FocusControlScreen]. Sliding all the way down to 0 means
 * "no limit". The value is only committed on "done", so dragging doesn't write to disk per frame.
 */
@Composable
fun TimeLimitDialog(
    appLabel: String,
    currentMinutes: Int?,
    usedTodayMs: Long?,   // null = no usage access, nothing to show
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember { mutableIntStateOf(currentMinutes ?: 0) }
    val off = minutes == 0
    MinimalDialog(onDismiss) {
        DialogTitle(stringResource(R.string.limit_dialog_title, appLabel), onDismiss)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(18.dp))
            NumberInput(
                minutes, 0..LIMIT_MAX_MIN, { minutes = it },
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 72.sp,
                    fontWeight = FontWeight.Light,
                ),
                // A limit isn't focus, so its number stays neutral: amber is reserved for focus states.
                color = if (off) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                format = { if (it == 0) "—" else it.toString() },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(if (off) R.string.limit_off else R.string.focus_min_label)
                    .uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            MinimalSlider(minutes, 0, LIMIT_MAX_MIN) { minutes = it }
            // What to measure the choice against.
            if (usedTodayMs != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.friction_used_today, formatDuration(usedTodayMs)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DialogActions {
            DialogButton(stringResource(R.string.common_done)) { onSelect(minutes.takeIf { it > 0 }) }
        }
    }
}

/**
 * Heads-up shortly before a daily limit runs out, so the cut isn't a surprise. Same scaffold as the
 * block it precedes: what's been used today and what's left. No ring and no ticking number: the app
 * is paused while this screen is up, so its time isn't running (the screen says so), and a ring
 * standing still reads as a stuck countdown. Leaving early is the prominent action.
 */
@Composable
fun LimitWarningDialog(
    appLabel: String,
    remainingMinutes: Int,
    limitMinutes: Int,
    onContinue: () -> Unit,
    onLeave: () -> Unit,
) {
    BlockScreen(
        kicker = stringResource(R.string.limit_kicker),
        appLabel = appLabel,
        onBack = onContinue,   // back and the ✕ dismiss the notice, it isn't a block
        showClose = true,
        closeLabel = stringResource(R.string.limit_warn_continue),
    ) {
        BlockBody(stringResource(R.string.limit_used_of, (limitMinutes - remainingMinutes).coerceAtLeast(0), limitMinutes))
        BlockBody(stringResource(R.string.limit_warn_body), topPadding = 18)
        Spacer(Modifier.weight(1f))
        Text(
            "$remainingMinutes ${stringResource(R.string.focus_min_label)}",
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 56.sp, fontWeight = FontWeight.Light),
            color = focusLight,
        )
        Text(
            pluralStringResource(R.plurals.limit_warn_left, remainingMinutes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BlockBody(stringResource(R.string.limit_warn_paused), topPadding = 18)
        Spacer(Modifier.weight(1f))
        BlockPrimaryAction(stringResource(R.string.limit_warn_leave), onClick = onLeave)
    }
}

/**
 * Shown full-screen (on the [BlockScreen] scaffold) when opening an app that already hit its daily
 * limit. A firm block: once the limit is reached the app can't be opened again today — no countdown
 * and no escape hatch. It says when it frees up and how much was used, with a way to the rules.
 */
@Composable
fun LimitReachedDialog(
    appLabel: String,
    usedTodayMs: Long,
    limitMinutes: Int,
    onSeeFocus: () -> Unit,
    onDismiss: () -> Unit,
) {
    BlockScreen(
        kicker = stringResource(R.string.limit_kicker),
        appLabel = appLabel,
        onBack = onDismiss,
        showClose = true,
    ) {
        BlockBody(stringResource(R.string.limit_frees_at))
        BlockBody(stringResource(R.string.limit_used_of, (usedTodayMs / 60_000).toInt(), limitMinutes), topPadding = 18)
        PauseExit(onSeeFocus)
    }
}
