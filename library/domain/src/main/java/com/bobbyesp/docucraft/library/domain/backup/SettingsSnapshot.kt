/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.core.domain.model.FontConfig
import com.bobbyesp.docucraft.core.domain.model.PaletteStyleConfig
import com.bobbyesp.docucraft.core.domain.model.SearchArrival
import com.bobbyesp.docucraft.core.domain.model.ThemeConfig
import com.bobbyesp.docucraft.core.domain.model.UserPreferences
import com.bobbyesp.docucraft.core.domain.model.ViewerDefaults
import com.bobbyesp.docucraft.core.domain.model.ViewerDisplaySettings
import com.bobbyesp.docucraft.core.domain.model.ViewerFitMode
import kotlinx.serialization.Serializable

/**
 * The user's preferences in a backup. Choices are the names of their enums as text, so that one
 * this version does not know leaves that preference as it is instead of making the backup
 * unreadable.
 *
 * Whether the onboarding was completed is left out, because it is about the installation.
 */
@Serializable
data class SettingsSnapshot(
    val theme: String? = null,
    val dynamicColoring: Boolean? = null,
    val seedColor: Int? = null,
    val paletteStyle: String? = null,
    val highContrast: Boolean? = null,
    val displayFont: String? = null,
    val titleFont: String? = null,
    val bodyFont: String? = null,
    val labelFont: String? = null,
    val monospaceFont: String? = null,
    val marqueeText: Boolean? = null,
    val viewerDefaultsEnabled: Boolean? = null,
    val viewerFitMode: String? = null,
    val viewerNightMode: Boolean? = null,
    val rememberReadingPosition: Boolean? = null,
    val recognizeTextInNewDocuments: Boolean? = null,
    val reviewNewScans: Boolean? = null,
    val searchArrival: String? = null,
) {
    /** [current] with every preference the backup has and this version understands. */
    fun appliedTo(current: UserPreferences): UserPreferences =
        current.copy(
            themeConfig = named<ThemeConfig>(theme) ?: current.themeConfig,
            useDynamicColoring = dynamicColoring ?: current.useDynamicColoring,
            themeSeedColor = seedColor ?: current.themeSeedColor,
            paletteStyle = named<PaletteStyleConfig>(paletteStyle) ?: current.paletteStyle,
            isHighContrastModeEnabled = highContrast ?: current.isHighContrastModeEnabled,
            displayFont = named<FontConfig>(displayFont) ?: current.displayFont,
            titleFont = named<FontConfig>(titleFont) ?: current.titleFont,
            bodyFont = named<FontConfig>(bodyFont) ?: current.bodyFont,
            labelFont = named<FontConfig>(labelFont) ?: current.labelFont,
            monospaceFont = named<FontConfig>(monospaceFont) ?: current.monospaceFont,
            marqueeTextEnabled = marqueeText ?: current.marqueeTextEnabled,
            viewerDefaults =
                ViewerDefaults(
                    enabled = viewerDefaultsEnabled ?: current.viewerDefaults.enabled,
                    settings =
                        ViewerDisplaySettings(
                            fitMode =
                                named<ViewerFitMode>(viewerFitMode)
                                    ?: current.viewerDefaults.settings.fitMode,
                            nightMode =
                                viewerNightMode ?: current.viewerDefaults.settings.nightMode,
                        ),
                ),
            rememberReadingPosition = rememberReadingPosition ?: current.rememberReadingPosition,
            recognizeTextInNewDocuments =
                recognizeTextInNewDocuments ?: current.recognizeTextInNewDocuments,
            reviewNewScans = reviewNewScans ?: current.reviewNewScans,
            searchArrival = named<SearchArrival>(searchArrival) ?: current.searchArrival,
        )

    companion object {
        fun of(preferences: UserPreferences): SettingsSnapshot =
            SettingsSnapshot(
                theme = preferences.themeConfig.name,
                dynamicColoring = preferences.useDynamicColoring,
                seedColor = preferences.themeSeedColor,
                paletteStyle = preferences.paletteStyle.name,
                highContrast = preferences.isHighContrastModeEnabled,
                displayFont = preferences.displayFont.name,
                titleFont = preferences.titleFont.name,
                bodyFont = preferences.bodyFont.name,
                labelFont = preferences.labelFont.name,
                monospaceFont = preferences.monospaceFont.name,
                marqueeText = preferences.marqueeTextEnabled,
                viewerDefaultsEnabled = preferences.viewerDefaults.enabled,
                viewerFitMode = preferences.viewerDefaults.settings.fitMode.name,
                viewerNightMode = preferences.viewerDefaults.settings.nightMode,
                rememberReadingPosition = preferences.rememberReadingPosition,
                recognizeTextInNewDocuments = preferences.recognizeTextInNewDocuments,
                reviewNewScans = preferences.reviewNewScans,
                searchArrival = preferences.searchArrival.name,
            )

        private inline fun <reified T : Enum<T>> named(name: String?): T? =
            enumValues<T>().firstOrNull { it.name == name }
    }
}
