/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.settings.di

import com.bobbyesp.docucraft.feature.settings.presentation.appearance.AppearanceViewModel
import com.bobbyesp.docucraft.feature.settings.presentation.scanning.ScanningSettingsViewModel
import com.bobbyesp.docucraft.feature.settings.presentation.viewer.DocumentViewerSettingsViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val settingsViewModels = module {
    viewModelOf(::AppearanceViewModel)
    viewModelOf(::ScanningSettingsViewModel)
    viewModelOf(::DocumentViewerSettingsViewModel)
}
