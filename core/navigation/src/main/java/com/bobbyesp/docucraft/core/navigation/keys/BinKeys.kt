/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** The bin, which holds the documents that were deleted and can still be brought back. */
@Serializable data object Bin : NavKey

/** The actions on a document of the bin, which are restoring it and deleting it for good. */
@Serializable data class BinDocumentActions(val documentUuid: String) : NavKey

/** Confirming that a document of the bin is deleted for good. */
@Serializable data class DeleteForever(val documentUuid: String) : NavKey

/** Confirming that everything in the bin is deleted for good. */
@Serializable data object EmptyBin : NavKey
