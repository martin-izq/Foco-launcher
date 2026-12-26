package com.martin.foco.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class DayUsage(val label: String, val totalMs: Long)

data class UsageSnapshot(
    val hasPermission: Boolean = false,
    val totalTodayMs: Long = 0L,
    val unlocksToday: Int = 0,
    val perAppToday: Map<String, Long> = emptyMap(),  // packageName -> foreground ms
    val weekly: List<DayUsage> = emptyList(),
)

/** Reads UsageStatsManager. Requires the special PACKAGE_USAGE_STATS permission (granted manually). */
class UsageStatsRepository(private val context: Context) {

    private val usm: UsageStatsManager
        get() = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    // Neither the launcher itself nor system Settings are meaningful "usage"; keep them out of
    // every total so they don't inflate screen time.
    @Suppress("DEPRECATION") // resolveActivity(Intent, Int): the ResolveInfoFlags overload is API 33+.
    private val excludedPackages: Set<String> by lazy {
        buildSet {
            add(context.packageName)
            context.packageManager
                .resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)
                ?.activityInfo?.packageName
                ?.let { add(it) }
            add("com.android.settings")
        }
    }

    private val pastDayTotals = ConcurrentHashMap<Long, Long>() // start of day -> foreground ms

    fun hasPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun snapshot(): UsageSnapshot {
        if (!hasPermission()) return UsageSnapshot(hasPermission = false)

        val now = System.currentTimeMillis()
        val startOfDay = startOfDayMillis(now)

        // Foreground time and unlocks are computed from the event stream clipped to today's window.
        // queryAndAggregateUsageStats returns whole daily buckets whose totalTimeInForeground is not
        // clipped to the requested range, so just after midnight it still reports the full previous
        // session (hours of usage, phantom unlocks). Pairing RESUMED/PAUSED events and clamping an
        // unmatched session to startOfDay keeps "today" honest right after the day rolls over.
        val (perApp, unlocks) = dayStats(startOfDay, now)
        val total = perApp.values.sum()

        return UsageSnapshot(
            hasPermission = true,
            totalTodayMs = total,
            unlocksToday = unlocks,
            perAppToday = perApp,
            weekly = weekly(now, todayTotalMs = total),
        )
    }

    /**
     * Just today's foreground ms per package — the part of [snapshot] the focus guard needs. Skips
     * the weekly chart (6 extra queries), so it's cheap enough to poll while an app is in use.
     */
    fun perAppToday(): Map<String, Long> {
        if (!hasPermission()) return emptyMap()
        val now = System.currentTimeMillis()
        return dayStats(startOfDayMillis(now), now).first
    }

    /** Foreground ms per package and unlock count for [start, end], computed from UsageEvents. */
    @Suppress("DEPRECATION") // MOVE_TO_* are API 21+; ACTIVITY_* equivalents are only API 29+.
    private fun dayStats(start: Long, end: Long): Pair<Map<String, Long>, Int> {
        val totals = HashMap<String, Long>()
        // Tracked per activity, not per package: moving between two screens of one app can deliver
        // the pauses late or twice, and a package is in use while any of its activities is.
        val open = HashMap<String, MutableSet<String>>() // pkg -> its activities in the foreground
        val since = HashMap<String, Long>()              // pkg -> when the first of them got there
        val seen = HashSet<String>()                     // pkgs with an event already in the window
        fun add(pkg: String, from: Long, to: Long) {
            if (to > from) totals.merge(pkg, to - from) { a, b -> a + b }
        }
        var unlocks = 0
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            if (pkg in excludedPackages && e.eventType != UsageEvents.Event.KEYGUARD_HIDDEN) continue
            val activity = e.className.orEmpty()
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    val active = open.getOrPut(pkg) { mutableSetOf() }
                    if (active.isEmpty()) since[pkg] = e.timeStamp
                    active += activity
                    seen += pkg
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val active = open[pkg]
                    if (active != null && active.remove(activity)) {
                        if (active.isEmpty()) add(pkg, since.getValue(pkg), e.timeStamp)
                    } else if (pkg !in seen && e.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                        // The package's first event of the window is a pause: it was already in the
                        // foreground before it (e.g. across midnight), so count from the window
                        // start. Any later unmatched pause is a repeat; counting it from the start
                        // too used to add the whole day again.
                        add(pkg, start, e.timeStamp)
                    }
                    seen += pkg
                }
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks++
            }
        }
        // Whatever is still in the foreground at [end] counts up to now.
        for ((pkg, active) in open) if (active.isNotEmpty()) add(pkg, since.getValue(pkg), end)
        return totals.filterValues { it > 0L } to unlocks
    }

    private fun weekly(now: Long, todayTotalMs: Long): List<DayUsage> {
        val locale = Locale.getDefault()
        val out = ArrayList<DayUsage>(7)
        for (offset in 6 downTo 0) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            // Localized short weekday name (e.g. "Mon" / "lun").
            val label = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, locale).orEmpty()
            val dayStart = startOfDayMillis(cal.timeInMillis)
            // Every day is counted from its events: the system's daily aggregate isn't clipped to the
            // day and reported impossible totals (37 h). A finished day never changes, so it's cached.
            val total = if (offset == 0) todayTotalMs
            else pastDayTotals.getOrPut(dayStart) {
                val dayEnd = cal.apply { add(Calendar.DAY_OF_YEAR, 1) }.let { startOfDayMillis(it.timeInMillis) }
                dayStats(dayStart, dayEnd).first.values.sum()
            }
            out.add(DayUsage(label, total))
        }
        return out
    }

    private fun startOfDayMillis(time: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = time
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
