package com.andrerinas.openheadunit.view
internal object NexusLayoutPolicy {
    /** Keep at least 400dp for actual projected content; never overlay it. */
    fun panelWidth(width: Int, height: Int): Int {
        if (width < 600 || height < 320 || width <= height) return 0
        return (width * .36f).toInt().coerceIn(192, 390).coerceAtMost(width - 400)
    }
}
