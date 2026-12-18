package com.martin.foco.data

import kotlinx.serialization.Serializable

/**
 * A scheduled focus window that soft-blocks distracting apps.
 *
 * @param start minute of day (0..1439) when the session starts
 * @param end   minute of day (0..1439) when it ends (must be after [start]; same-day only)
 * @param days  active weekdays as [java.time.DayOfWeek] values (1 = Monday .. 7 = Sunday)
 */
@Serializable
data class FocusSession(
    val id: String,
    val start: Int,
    val end: Int,
    val days: Set<Int>,
    val enabled: Boolean = true,
    val name: String = "",   // optional label ("Trabajo"); blank shows a generic name
) {
    /** True if this session is active on weekday [day] (1..7) at [minute] of day. */
    fun isActiveAt(day: Int, minute: Int): Boolean =
        enabled && day in days && start < end && minute >= start && minute < end

    /**
     * True if this edit of [previous] blocks for less time than it did — a shorter daily window, or
     * the same window on fewer days. Either one loosens the schedule, so it goes through the release
     * pause; widening it doesn't.
     *
     * Deliberately not a comparison of total blocked minutes: trading two long days for five short
     * ones can come out even on the arithmetic while removing the hours that actually mattered.
     */
    fun coversLessThan(previous: FocusSession): Boolean =
        (end - start) < (previous.end - previous.start) || !days.containsAll(previous.days)
}

/** Formats a minute-of-day as HH:mm. */
fun minuteOfDayLabel(minute: Int): String {
    val m = ((minute % 1440) + 1440) % 1440
    return "%02d:%02d".format(m / 60, m % 60)
}
