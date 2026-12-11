/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.model

/** The settings the user can change while reading a document in the PDF viewer. */
data class ViewerDisplaySettings(val fitMode: ViewerFitMode, val nightMode: Boolean) {

    companion object {
        /**
         * What a document opens with when nothing else says otherwise. Fit to width is the usual
         * reading mode and the rendering engine's own default (D2).
         */
        val Factory = ViewerDisplaySettings(fitMode = ViewerFitMode.WIDTH, nightMode = false)
    }
}

/**
 * The viewer settings the user chose to open every document with (D2).
 *
 * @property enabled Whether to use [settings] at all. When off, documents open with
 *   [ViewerDisplaySettings.Factory] and [settings] is kept, so switching back on restores it.
 */
data class ViewerDefaults(
    val enabled: Boolean = false,
    val settings: ViewerDisplaySettings = ViewerDisplaySettings.Factory,
) {
    /** What a document opens with when this session has not seen it before. */
    val effective: ViewerDisplaySettings
        get() = if (enabled) settings else ViewerDisplaySettings.Factory
}
