/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * An open document, by identity only. The viewer reads it from the catalogue, so an entry cannot go
 * stale while the user edits the document, which is routine on expanded windows where the list
 * stays beside it. Restoration is by reflection over the class name, so see
 * `app/proguard-rules.pro`.
 *
 * @property searchQuery what the user searched for to reach the document; the viewer lights its
 *   matches until the reader touches the document. `null` opens the document plainly.
 */
@Serializable
data class PdfViewer(val documentUuid: String, val searchQuery: String? = null) : NavKey
