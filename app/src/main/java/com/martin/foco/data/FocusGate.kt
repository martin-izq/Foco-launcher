package com.martin.foco.data

/**
 * What should happen when an app is opened, per the focus rules. Single source of truth shared by
 * the launcher choke point ([com.martin.foco.ui.LauncherRoot]) and the system-wide accessibility
 * guard ([com.martin.foco.service.NotificationAccessibilityService]).
 */
sealed interface BlockDecision {
    data object Allow : BlockDecision
    data object FocusBlock : BlockDecision
    data class LimitReached(val usedTodayMs: Long, val limitMinutes: Int) : BlockDecision
    data class Friction(val usedTodayMs: Long) : BlockDecision
}

/** True if a focus (a scheduled session or a manual one) is active at the given instant. */
fun LauncherSettings.focusActiveAt(nowMs: Long, weekday: Int, minuteOfDay: Int): Boolean {
    val scheduled = focusSessions.any { it.isActiveAt(weekday, minuteOfDay) } && nowMs >= focusSkipUntil
    val manual = nowMs < manualFocusUntil
    return scheduled || manual
}

/**
 * The focus running right now, as the pause screens describe it. [endMs] null = indefinite manual
 * focus; [startMs] null = unknown start (no progress ring). [sessionName] is null for manual focus
 * and blank for an unnamed session.
 */
data class FocusNow(val startMs: Long?, val endMs: Long?, val sessionName: String?) {
    /** True if it ends on [day] (false when it has no end). */
    fun endsOn(day: java.time.LocalDate): Boolean = endMs != null &&
        java.time.Instant.ofEpochMilli(endMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == day

    /** Fraction of the focus still ahead (1 = just started), or null when it can't be drawn. */
    fun remainingFraction(nowMs: Long): Float? {
        if (startMs == null || endMs == null || endMs <= startMs) return null
        return ((endMs - nowMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
    }
}

/**
 * Describes the active focus at [now]. When a manual focus and a session overlap it's the one that
 * ends last: that's when the block really lifts.
 */
fun LauncherSettings.focusNow(now: java.time.LocalDateTime): FocusNow? {
    val nowMs = now.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun todayAt(minute: Int) = now.toLocalDate().atTime(minute / 60, minute % 60)
        .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val session = focusSessions.firstOrNull { it.isActiveAt(now.dayOfWeek.value, now.hour * 60 + now.minute) }
    val scheduled = if (session != null && nowMs >= focusSkipUntil) {
        FocusNow(todayAt(session.start), todayAt(session.end), session.name)
    } else null
    val manual = if (nowMs < manualFocusUntil) {
        FocusNow(
            startMs = manualFocusStart.takeIf { it > 0L },
            endMs = manualFocusUntil.takeIf { it != Long.MAX_VALUE },
            sessionName = null,
        )
    } else null
    return listOfNotNull(scheduled, manual).maxByOrNull { it.endMs ?: Long.MAX_VALUE }
}

/**
 * True if replacing [previous] with these settings would block anything less: what a backup import
 * has to check, since it changes every lock at once. Same rule as each lock's own release pause.
 */
fun LauncherSettings.loosens(previous: LauncherSettings): Boolean =
    !distracting.containsAll(previous.distracting) ||
        previous.appLimits.any { (pkg, min) -> (appLimits[pkg] ?: Int.MAX_VALUE) > min } ||
        previous.frictionEnabled && (!frictionEnabled || frictionSeconds < previous.frictionSeconds) ||
        previous.enforceBlocks && !enforceBlocks ||
        previous.strictFocus && !strictFocus ||
        previous.focusSessions.any { old ->
            old.enabled && focusSessions.none { it.enabled && !it.coversLessThan(old) }
        }

/**
 * Decides what happens when [pkg] is opened. Priority: active focus session (firm) → daily limit
 * (firm) → friction (soft). The limit branch needs a real [usedTodayMs] (usage permission).
 */
fun decideBlock(
    pkg: String,
    settings: LauncherSettings,
    usedTodayMs: Long,
    nowMs: Long,
    weekday: Int,
    minuteOfDay: Int,
): BlockDecision {
    val distracting = pkg in settings.distracting
    val limitMin = settings.appLimits[pkg]
    return when {
        distracting && settings.focusActiveAt(nowMs, weekday, minuteOfDay) -> BlockDecision.FocusBlock
        limitMin != null && usedTodayMs >= limitMin * 60_000L -> BlockDecision.LimitReached(usedTodayMs, limitMin)
        settings.frictionEnabled && distracting -> BlockDecision.Friction(usedTodayMs)
        else -> BlockDecision.Allow
    }
}
