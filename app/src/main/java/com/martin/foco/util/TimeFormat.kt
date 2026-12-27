package com.martin.foco.util

fun formatDuration(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        totalMin > 0 -> "${m}m"
        ms > 0 -> "<1m"
        else -> "0m"
    }
}

fun formatDurationShort(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h${if (m > 0) " ${m}m" else ""}" else "${m}m"
}

/** Time still ahead, rounded up: a 30-minute focus starts at "30m", and "1m" holds until the end. */
fun formatTimeLeft(ms: Long): String = formatDuration((ms.coerceAtLeast(0) + 59_999) / 60_000 * 60_000)
