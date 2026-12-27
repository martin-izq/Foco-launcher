package com.martin.foco.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.martin.foco.R

/**
 * How long the release confirmation makes you wait, in seconds.
 *
 * Deliberately *not* a setting: a wait you can turn down is a wait that gets turned down to zero the
 * first day it's inconvenient, and then the confirmation is theater.
 */
private const val RELEASE_WAIT_SECONDS = 15

/**
 * A change that *loosens* a lock, described well enough to tell the user what they're about to give
 * up. Going to Settings to unmark a distracting app is the same impulse the friction screen already
 * knows how to slow down — and it used to be a back door with no pause at all, which made the lock
 * removable exactly in the minute it was doing its job.
 *
 * Only loosening passes through here. Tightening — marking an app, lowering a limit, turning
 * enforcement on, adding a session — stays instant and free, because that's the decision we want to
 * be easy. The rule: if the change makes something block *less*, it waits; otherwise it goes
 * straight through. See the per-call-site wiring in [SettingsScreen] and [LauncherRoot].
 */
sealed interface ReleaseAction {
    /** Dropping an app's "distracting" mark, so it stops asking for a pause. */
    data class Distracting(val appLabel: String) : ReleaseAction

    /** Raising a daily limit, or removing it entirely ([toMinutes] null). */
    data class Limit(val appLabel: String, val toMinutes: Int?) : ReleaseAction

    /** Turning the friction screen off for every distracting app at once. */
    data object Friction : ReleaseAction

    /** Shortening the friction wait ([toSeconds] 0 = no wait at all). */
    data class FrictionSeconds(val toSeconds: Int) : ReleaseAction

    /**
     * Turning off system-wide enforcement. The one that matters most: without a pause here, the
     * lock on "distracting" is decorative — everything loosens at once from a comfier place.
     */
    data class Enforce(val distractingCount: Int) : ReleaseAction

    /** Turning off strict mode, which is what keeps a timed focus from being exited early. */
    data object Strict : ReleaseAction

    /** Disabling a scheduled focus session without deleting it. */
    data class SessionOff(val label: String) : ReleaseAction

    /** Deleting a scheduled focus session. */
    data class SessionDelete(val label: String) : ReleaseAction

    /** Editing a scheduled session down to a smaller window (shorter hours, or fewer days). */
    data class SessionShorten(val label: String) : ReleaseAction

    /** Ending a running focus before its end time ([until] HH:MM). Ending at the end never waits. */
    data class FocusEnd(val name: String, val until: String) : ReleaseAction

    /** Importing a backup that blocks less than the current settings. */
    data object Import : ReleaseAction
}

/**
 * Holds the loosening change waiting on its pause. One gate is created in [LauncherRoot] and handed
 * to the screens that can loosen something, with [ReleaseGateHost] rendered above every other
 * overlay so the pause always lands on top.
 */
@Stable
class ReleaseGate {
    internal var pending by mutableStateOf<Pending?>(null)
        private set

    internal class Pending(
        val action: ReleaseAction,
        val onConfirm: () -> Unit,
        val onCancel: () -> Unit,
    )

    /**
     * Route a loosening change through the pause: [onConfirm] applies it once the wait is over,
     * [onCancel] runs if the user backs out — needed by controls that hold a draft value of their
     * own (a slider) and have to snap back to what's still saved.
     *
     * Callers showing a dialog must dismiss it first: the pause is a full-screen surface, so it
     * would be drawn *under* a Compose `Dialog`, which lives in its own window.
     */
    fun ask(action: ReleaseAction, onCancel: () -> Unit = {}, onConfirm: () -> Unit) {
        pending = Pending(action, onConfirm, onCancel)
    }

    /** Takes the pending request off the gate, so the pause closes exactly once. */
    internal fun consume(): Pending? = pending?.also { pending = null }
}

@Composable
fun rememberReleaseGate(): ReleaseGate = remember { ReleaseGate() }

/** Renders the pause for whatever [gate] is holding. Place it above all other overlays. */
@Composable
fun ReleaseGateHost(gate: ReleaseGate) {
    val request = gate.pending ?: return
    ConfirmReleaseScreen(
        action = request.action,
        onConfirm = { gate.consume()?.onConfirm?.invoke() },
        onDismiss = { gate.consume()?.onCancel?.invoke() },
    )
}

/**
 * The pause before a lock gets loosened — the friction screen worn backwards, on the same
 * [BlockScreen] scaffold and the same [BlockReveal] choreography, so there's nothing new to learn:
 * the user has already met this screen on the way into an app.
 *
 * The ✕ and back keep the lock, so the reflex gesture leaves it standing; the change itself is the
 * quiet button that only appears at zero.
 */
@Composable
fun ConfirmReleaseScreen(
    action: ReleaseAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val copy = releaseCopy(action)
    val remaining = rememberBlockCountdown(RELEASE_WAIT_SECONDS)
    BlockScreen(
        kicker = copy.kicker,
        appLabel = copy.title,
        onBack = onDismiss,
        showClose = true,
        closeLabel = copy.keep,
    ) {
        BlockBody(copy.body)
        BlockReveal(
            remaining = remaining,
            total = RELEASE_WAIT_SECONDS,
            escapeText = copy.release,
            onEscape = onConfirm,
        )
    }
}

private class ReleaseCopy(
    val kicker: String,
    val title: String,
    val body: String,
    val keep: String,   // what the ✕ does, for screen readers
    val release: String,
)

/**
 * The words for each action. They name the *consequence*, not the setting — nobody thinks "I'll
 * disable `distracting`", they think "I want to open Instagram without being stopped".
 */
@Composable
private fun releaseCopy(action: ReleaseAction): ReleaseCopy = when (action) {
    is ReleaseAction.Distracting -> ReleaseCopy(
        kicker = stringResource(R.string.release_distracting_kicker),
        title = action.appLabel,
        body = stringResource(R.string.release_distracting_body),
        keep = stringResource(R.string.release_keep_lock),
        release = stringResource(R.string.release_distracting_confirm),
    )
    is ReleaseAction.Limit -> ReleaseCopy(
        kicker = stringResource(R.string.release_limit_kicker),
        title = action.appLabel,
        body = action.toMinutes?.let { stringResource(R.string.release_limit_body, it) }
            ?: stringResource(R.string.release_limit_off_body),
        keep = stringResource(R.string.release_keep_limit),
        release = stringResource(R.string.release_limit_confirm),
    )
    ReleaseAction.Friction -> ReleaseCopy(
        kicker = stringResource(R.string.release_friction_kicker),
        title = stringResource(R.string.settings_friction_screen),
        body = stringResource(R.string.release_friction_body),
        keep = stringResource(R.string.release_keep_on),
        release = stringResource(R.string.release_friction_confirm),
    )
    is ReleaseAction.FrictionSeconds -> ReleaseCopy(
        kicker = stringResource(R.string.release_friction_kicker),
        title = stringResource(R.string.settings_friction_pause),
        body = if (action.toSeconds == 0) stringResource(R.string.release_seconds_zero_body)
        else stringResource(R.string.release_seconds_body, action.toSeconds),
        keep = stringResource(R.string.release_keep_as_is),
        release = stringResource(R.string.release_seconds_confirm),
    )
    is ReleaseAction.Enforce -> ReleaseCopy(
        kicker = stringResource(R.string.release_enforce_kicker),
        title = stringResource(R.string.settings_enforce_blocks),
        body = if (action.distractingCount == 0) stringResource(R.string.release_enforce_body_none)
        else pluralStringResource(
            R.plurals.release_enforce_body,
            action.distractingCount,
            action.distractingCount,
        ),
        keep = stringResource(R.string.release_keep_on),
        release = stringResource(R.string.release_enforce_confirm),
    )
    ReleaseAction.Strict -> ReleaseCopy(
        kicker = stringResource(R.string.release_strict_kicker),
        title = stringResource(R.string.settings_strict_focus),
        body = stringResource(R.string.release_strict_body),
        keep = stringResource(R.string.release_keep_on),
        release = stringResource(R.string.release_strict_confirm),
    )
    is ReleaseAction.SessionOff -> ReleaseCopy(
        kicker = stringResource(R.string.release_session_kicker),
        title = action.label,
        body = stringResource(R.string.release_session_off_body),
        keep = stringResource(R.string.release_keep_on),
        release = stringResource(R.string.release_session_off_confirm),
    )
    is ReleaseAction.SessionDelete -> ReleaseCopy(
        kicker = stringResource(R.string.release_session_kicker),
        title = action.label,
        body = stringResource(R.string.release_session_delete_body),
        keep = stringResource(R.string.release_keep_as_is),
        release = stringResource(R.string.release_session_delete_confirm),
    )
    is ReleaseAction.FocusEnd -> ReleaseCopy(
        kicker = stringResource(R.string.release_focus_kicker),
        title = action.name,
        body = stringResource(R.string.release_focus_body, action.until),
        keep = stringResource(R.string.focus_keep),
        release = stringResource(R.string.release_focus_confirm),
    )
    is ReleaseAction.SessionShorten -> ReleaseCopy(
        kicker = stringResource(R.string.release_session_kicker),
        title = action.label,
        body = stringResource(R.string.release_session_shorten_body),
        keep = stringResource(R.string.release_keep_as_is),
        release = stringResource(R.string.release_session_shorten_confirm),
    )
    ReleaseAction.Import -> ReleaseCopy(
        kicker = stringResource(R.string.settings_section_backup),
        title = stringResource(R.string.settings_backup_import),
        body = stringResource(R.string.release_import_body),
        keep = stringResource(R.string.release_keep_as_is),
        release = stringResource(R.string.release_import_confirm),
    )
}
