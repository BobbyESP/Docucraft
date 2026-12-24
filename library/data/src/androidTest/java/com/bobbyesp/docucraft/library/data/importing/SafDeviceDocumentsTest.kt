/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.importing

import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocument
import com.bobbyesp.scanner.ContentRef
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Searches [TestDocumentsProvider], which answers as a storage app does. */
@RunWith(AndroidJUnit4::class)
class SafDeviceDocumentsTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val device = SafDeviceDocuments(context)

    @Before
    fun fillTheProvider() {
        TestDocumentsProvider.unreadable.clear()
        TestDocumentsProvider.queries.set(0)
        TestDocumentsProvider.children.clear()
        TestDocumentsProvider.children +=
            mapOf(
                "Download" to
                    listOf(
                        directory("Download/Bills"),
                        directory("Download/.trash"),
                        pdf("Download/zebra.pdf"),
                        pdf("Download/Apple.pdf", size = 2_048),
                        Entry("Download/photo.jpg", "image/jpeg"),
                        // As some apps give every file.
                        Entry("Download/odd.PDF", "application/octet-stream"),
                    ),
                "Download/Bills" to
                    listOf(
                        directory("Download/Bills/2026"),
                        directory("Download/Bills/Locked"),
                        // A folder that is inside itself.
                        Entry("Download", DocumentsContract.Document.MIME_TYPE_DIR),
                    ),
                "Download/Bills/2026" to listOf(pdf("Download/Bills/2026/power.pdf")),
                "Download/.trash" to listOf(pdf("Download/.trash/old.pdf")),
            )
    }

    @Test
    fun everyPdfIsFoundOnceWithTheFoldersItIsIn() = runBlocking {
        TestDocumentsProvider.unreadable += "Download/Bills/Locked"

        val found = device.findIn(tree("Download")).toList()

        assertEquals(
            listOf(
                listOf("Download/Apple.pdf", "Download/odd.PDF", "Download/zebra.pdf"),
                listOf("Download \u203A Bills \u203A 2026/power.pdf"),
            ),
            found.map { folder -> folder.map { "${it.folder}/${it.name}" } },
        )
        assertEquals(2_048L, found.first().first().sizeBytes)
    }

    // Asking file by file is what makes a search of a full device take minutes.
    @Test
    fun aFolderIsReadWithOneQueryHoweverManyFilesItHas() = runBlocking {
        TestDocumentsProvider.children["Download"] =
            (1..500).map { pdf("Download/$it.pdf") } + directory("Download/Empty")
        TestDocumentsProvider.children["Download/Empty"] = emptyList()

        assertEquals(500, device.findIn(tree("Download")).first().size)
        device.findIn(tree("Download")).toList()

        // Two searches of at most two folders each, and the name of the first one.
        assert(TestDocumentsProvider.queries.get() <= 6) { TestDocumentsProvider.queries.get() }
    }

    @Test
    fun whatIsFoundCanBeRead() = runBlocking {
        val found = device.findIn(tree("Download")).first().first()

        val bytes =
            context.contentResolver
                .openInputStream(android.net.Uri.parse(found.location.value))!!
                .use {
                    it.readBytes()
                }

        assertEquals("Download/Apple.pdf", bytes.decodeToString())
    }

    @Test
    fun aFolderThatCannotBeReadIsAFailure() {
        TestDocumentsProvider.unreadable += "Download"

        assertThrows(IOException::class.java) {
            runBlocking { device.findIn(tree("Download")).toList() }
        }
    }

    @Test
    fun aFileChosenByItselfIsDescribed() = runBlocking {
        val file =
            ContentRef(
                DocumentsContract.buildDocumentUri(
                        TestDocumentsProvider.AUTHORITY,
                        "Download/Apple.pdf",
                    )
                    .toString()
            )

        assertEquals(DeviceDocument(file, "Apple.pdf", 2_048L), device.describe(file))

        val gone = ContentRef("content://nobody/lost.pdf")
        assertEquals(DeviceDocument(gone, "lost.pdf"), device.describe(gone))
    }

    private fun tree(id: String) =
        DocumentsContract.buildTreeDocumentUri(TestDocumentsProvider.AUTHORITY, id).toString()

    private fun pdf(id: String, size: Long? = null) = Entry(id, "application/pdf", size)

    private fun directory(id: String) = Entry(id, DocumentsContract.Document.MIME_TYPE_DIR)
}
