/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.presentation

/**
 * How many documents the recent-documents widget has room for.
 *
 * The widget shows the rows that fit and does not scroll, because a scrolling list needs a service
 * the launcher binds to. Fixed rows are drawn with the widget the same way on every Android
 * version. The numbers come from `widget_recents.xml` and `widget_recents_row.xml`.
 */
internal object RecentWidgetLayout {

    private const val PADDING_DP = 8f
    private const val HEADER_DP = 40f

    private const val ROW_DP = 56f

    // At least one row even when it does not quite fit, because a header alone looks broken and a
    // row cut by a few dp does not.
    fun rowsFor(heightDp: Float, most: Int): Int {
        val room = heightDp - 2 * PADDING_DP - HEADER_DP
        return (room / ROW_DP).toInt().coerceIn(1, most.coerceAtLeast(1))
    }
}
