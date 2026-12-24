/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * The settings area, as flat siblings, because nesting the sub-screens inside `Settings` would
 * suggest a hierarchy the navigation does not have. The back stack is a list. Restoration is by
 * reflection over the class names, so see `app/proguard-rules.pro` before moving them.
 */
@Serializable data object Settings : NavKey

/** Theme, color and typography. */
@Serializable data object AppearanceSettings : NavKey

/** What happens to a scan once it is saved. */
@Serializable data object ScanningSettings : NavKey

/** What documents open with in the viewer. */
@Serializable data object DocumentViewerSettings : NavKey

/** Which app this is, who makes it and how to support it. */
@Serializable data object AboutSettings : NavKey

/**
 * What a page of settings names as its scene, so that a wide window shows it beside the settings.
 * Without a scene of its own, settings would fold into the document list's as its detail.
 */
const val SettingsScene = "settings"
