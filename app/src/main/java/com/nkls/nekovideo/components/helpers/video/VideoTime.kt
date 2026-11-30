package com.nkls.nekovideo.components.helpers

internal fun formatVideoTime(timeMs: Long): String {
    if (timeMs <= 0L) return "00:00"

    val totalSeconds = timeMs / 1_000L
    return formatVideoTime(totalSeconds / 60, totalSeconds % 60)
}

// Older private video metadata stores durations as total minutes and seconds.
internal fun formatStoredVideoDuration(duration: String): String {
    val minutes = duration.substringBefore(':').toLongOrNull() ?: return duration
    if (minutes < 60) return duration

    val seconds = duration.substringAfter(':', "").toLongOrNull() ?: return duration
    if (seconds !in 0L..59L) return duration

    return formatVideoTime(minutes, seconds)
}

private fun formatVideoTime(totalMinutes: Long, seconds: Long): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
