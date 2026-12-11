/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.presentation

/**
 * Which of the scan widget's layouts fits the space the launcher gives it.
 *
 * A widget cannot measure itself because it is drawn in the launcher's process before anything is
 * laid out, so the choice comes from the reported size. It stays free of Android to test as logic.
 */
internal enum class ScanWidgetLayout {
    Small,
    Wide,
    Large;

    companion object {
        // Two cells of any launcher's grid reach this and one never does. Below it the title is cut
        // after a few letters in most of the app's languages.
        private const val ROOM_FOR_TEXT_DP = 130f

        fun forSize(widthDp: Float, heightDp: Float): ScanWidgetLayout =
            when {
                widthDp >= ROOM_FOR_TEXT_DP && heightDp >= ROOM_FOR_TEXT_DP -> Large
                widthDp >= ROOM_FOR_TEXT_DP -> Wide
                else -> Small
            }
    }
}
