package com.andrerinas.openheadunit.view

/** Presentation-only interpolation, bounded so stale telemetry never runs indefinitely. */
internal object NexusPlaybackClock {
    fun position(position: Long, duration: Long, playing: Boolean, anchorMs: Long, nowMs: Long): Long {
        val length = duration.coerceAtLeast(0L)
        if (length == 0L) return 0L
        val base = position.coerceIn(0L, length)
        val delta = if (playing && anchorMs > 0L && nowMs >= anchorMs)
            ((nowMs - anchorMs).coerceAtMost(5000L) / 1000L) else 0L
        return base + delta.coerceAtMost(length - base)
    }
}
