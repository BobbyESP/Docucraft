/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.importing

import com.bobbyesp.scanner.ContentRef
import kotlinx.coroutines.flow.Flow

/**
 * A PDF outside the app.
 *
 * @property name What the file is called, extension included.
 * @property folder The folders it is in, from the one that was searched, or `null` when it was
 *   chosen by itself.
 */
data class DeviceDocument(
    val location: ContentRef,
    val name: String,
    val sizeBytes: Long? = null,
    val folder: String? = null,
)

/** The PDFs of the device, among the places the user lets the app read. */
interface DeviceDocuments {

    /** What the file at [location] is called and takes, as far as the app that has it says. */
    suspend fun describe(location: ContentRef): DeviceDocument

    /**
     * Looks for PDFs in [folder] and in every folder inside it, and emits those of each as it is
     * read. A folder inside that cannot be read is passed over.
     *
     * @param folder The URI of a folder, as the system's picker gives it.
     * @throws java.io.IOException if [folder] itself cannot be read.
     */
    fun findIn(folder: String): Flow<List<DeviceDocument>>
}
