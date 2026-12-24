/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.testing

import com.bobbyesp.docucraft.library.domain.importing.DeviceDocument
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocuments
import com.bobbyesp.scanner.ContentRef
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** A device with the PDFs a test gives it. */
class FakeDeviceDocuments : DeviceDocuments {

    /** What a search of each folder emits, one list per folder read. */
    val folders = mutableMapOf<String, Flow<List<DeviceDocument>>>()

    override suspend fun describe(location: ContentRef): DeviceDocument =
        DeviceDocument(location, name = location.value.substringAfterLast('/'))

    override fun findIn(folder: String): Flow<List<DeviceDocument>> =
        folders[folder] ?: flow { throw IOException("No such folder") }
}
