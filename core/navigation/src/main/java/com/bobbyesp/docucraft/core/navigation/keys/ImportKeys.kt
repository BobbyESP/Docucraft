/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Bringing PDFs of the device into the library.
 *
 * @property folderUuid The folder they go in, or `null` for none.
 */
@Serializable data class ImportDocuments(val folderUuid: String? = null) : NavKey
