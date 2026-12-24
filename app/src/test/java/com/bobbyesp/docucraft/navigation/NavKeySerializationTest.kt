/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.navigation

import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.keys.AboutSettings
import com.bobbyesp.docucraft.core.navigation.keys.AppearanceSettings
import com.bobbyesp.docucraft.core.navigation.keys.BackupSettings
import com.bobbyesp.docucraft.core.navigation.keys.DeleteDocument
import com.bobbyesp.docucraft.core.navigation.keys.DeleteSelection
import com.bobbyesp.docucraft.core.navigation.keys.DocumentActions
import com.bobbyesp.docucraft.core.navigation.keys.DocumentViewerSettings
import com.bobbyesp.docucraft.core.navigation.keys.EditDocument
import com.bobbyesp.docucraft.core.navigation.keys.ImportDocuments
import com.bobbyesp.docucraft.core.navigation.keys.MoveToFolder
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.core.navigation.keys.RestoreBackup
import com.bobbyesp.docucraft.core.navigation.keys.RestoreConflict
import com.bobbyesp.docucraft.core.navigation.keys.RestoreConflicts
import com.bobbyesp.docucraft.core.navigation.keys.ScanningSettings
import com.bobbyesp.docucraft.core.navigation.keys.SelectionTags
import com.bobbyesp.docucraft.core.navigation.keys.Settings
import com.bobbyesp.docucraft.feature.home.navigation.Home
import com.bobbyesp.docucraft.feature.pdfviewer.domain.model.ViewerDocumentRef
import com.bobbyesp.docucraft.feature.pdfviewer.navigation.ExternalPdfViewer
import com.bobbyesp.docucraft.feature.pdfviewer.navigation.GoToPage
import com.bobbyesp.docucraft.feature.pdfviewer.navigation.PdfDocumentDetails
import com.bobbyesp.docucraft.feature.pdfviewer.navigation.SaveCopyToLibrary
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Guards what nothing else catches about navigation keys, which are restored by reflection.
 *
 * `NavKeySerializer` writes a key's class name and reads it back with
 * `Class.forName(name).kotlin.serializer()`. A key that R8 renames, or loses its `@Serializable`,
 * still compiles, and fails only when a release build is killed with that key on the stack.
 */
class NavKeySerializationTest {

    @Test
    fun `every navigation key resolves a serializer by class name`() {
        allKeys.forEach { key ->
            val className = key.javaClass.name

            assertNotNull(
                "No serializer could be resolved by name for $className",
                runCatching { serializerForClassName(className) }.getOrNull(),
            )
        }
    }

    @Test
    fun `every navigation key survives a round trip through its resolved serializer`() {
        allKeys.forEach { key -> assertEquals("Round trip changed $key", key, roundTrip(key)) }
    }

    // Data objects come back through INSTANCE, data classes through a generated serializer, and
    // only the second can lose its arguments.
    @Test
    fun `a key carrying an argument restores that argument`() {
        val restored = roundTrip(PdfViewer(documentUuid = "a-document-uuid"))

        assertEquals("a-document-uuid", (restored as PdfViewer).documentUuid)
    }

    @Test
    fun `a viewer key restores the search it was opened from`() {
        val restored = roundTrip(PdfViewer(documentUuid = "uuid", searchQuery = "invoice"))

        assertEquals("invoice", (restored as PdfViewer).searchQuery)
    }

    @Suppress("UNCHECKED_CAST")
    private fun roundTrip(key: NavKey): NavKey {
        val serializer = serializerForClassName(key.javaClass.name) as KSerializer<NavKey>

        return Json.decodeFromString(serializer, Json.encodeToString(serializer, key))
    }

    @OptIn(InternalSerializationApi::class)
    private fun serializerForClassName(className: String): KSerializer<out Any> =
        Class.forName(className).kotlin.serializer()

    private companion object {
        // Listed by hand, so that a key nobody added here is caught in review.
        val allKeys: List<NavKey> =
            listOf(
                Home,
                PdfViewer(documentUuid = "uuid"),
                ExternalPdfViewer(uri = "content://media/1", displayName = "a.pdf"),
                PdfDocumentDetails(ViewerDocumentRef.Catalogued(uuid = "uuid")),
                PdfDocumentDetails(ViewerDocumentRef.External("content://media/1", "a.pdf")),
                GoToPage(
                    ViewerDocumentRef.Catalogued(uuid = "uuid"),
                    currentPage = 2,
                    pageCount = 12,
                ),
                SaveCopyToLibrary(documentUuid = "uuid"),
                DocumentActions(documentUuid = "uuid"),
                EditDocument(documentUuid = "uuid"),
                DeleteDocument(documentUuid = "uuid"),
                DeleteSelection,
                SelectionTags,
                MoveToFolder(isSelection = true),
                Settings,
                AppearanceSettings,
                ScanningSettings,
                DocumentViewerSettings,
                BackupSettings,
                RestoreBackup,
                RestoreConflicts,
                RestoreConflict(documentUuid = "uuid"),
                ImportDocuments(),
                ImportDocuments(folderUuid = "uuid"),
                AboutSettings,
            )
    }
}
