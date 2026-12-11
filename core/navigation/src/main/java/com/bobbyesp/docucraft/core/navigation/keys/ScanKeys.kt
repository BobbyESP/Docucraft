/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Reviewing a scan that has just been saved, to name it and say where it goes while the user still
 * knows what it is. The scan is already a document, so the review only changes it.
 */
@Serializable data class ReviewScan(val documentUuid: String) : NavKey
