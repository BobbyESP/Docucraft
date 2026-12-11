/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * The catalogue of scanned documents, and the app's root destination.
 *
 * Restoration finds the key by its class name, so check `proguard-rules.pro` before moving it.
 */
@Serializable data object Home : NavKey
