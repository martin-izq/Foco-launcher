package com.martin.foco.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.martin.foco.R
import com.martin.foco.util.formatDuration

/**
 * Friction screen: an intentional full-screen pause before opening a distracting app, on the
 * [BlockScreen] scaffold. Shows today's usage in the app (and its share of today's screen time,
 * when known) and forces a short wait — the countdown in its warm ring.
 *
 * The wait doesn't merely *enable* "open anyway", it *reveals* it — see [BlockReveal], which owns
 * that choreography. "Not now" is the ✕, there from the first second.
 *
 * It states facts only (today's use), never a judgement: the rotating prompts were removed because
 * they read as aggressive.
 */
@Composable
fun FrictionDialog(
    appLabel: String,
    usedTodayMs: Long,
    seconds: Int,
    onProceed: () -> Unit,
    onDismiss: () -> Unit,
    totalTodayMs: Long = 0L,
) {
    val remaining = rememberBlockCountdown(seconds)
    BlockScreen(
        kicker = stringResource(R.string.friction_kicker),
        appLabel = appLabel,
        onBack = onDismiss,
        showClose = true,
    ) {
        BlockBody(stringResource(R.string.friction_used_today, formatDuration(usedTodayMs)))
        val pct = if (totalTodayMs > 0) (usedTodayMs * 100 / totalTodayMs).toInt() else 0
        if (pct >= 1) {
            BlockBody(stringResource(R.string.friction_share_today, pct), topPadding = 4)
        }

        BlockReveal(
            remaining = remaining,
            total = seconds,
            escapeText = stringResource(R.string.friction_open_anyway),
            onEscape = onProceed,
        )
    }
}
