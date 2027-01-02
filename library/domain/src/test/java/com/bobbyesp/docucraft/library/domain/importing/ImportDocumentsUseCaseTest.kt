/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.importing

import com.bobbyesp.docucraft.library.testing.FakeDocumentIndexQueue
import com.bobbyesp.docucraft.library.testing.FakeDocumentStorage
import com.bobbyesp.docucraft.library.testing.FakeDocumentsRepository
import com.bobbyesp.docucraft.library.testing.testDocument
import com.bobbyesp.docucraft.library.testing.testSettings
import com.bobbyesp.scanner.ContentRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImportDocumentsUseCaseTest {

    private val storage = FakeDocumentStorage()
    private val repository = FakeDocumentsRepository()
    private val indexQueue = FakeDocumentIndexQueue()
    private var given = 0
    private val useCase =
        ImportDocumentsUseCase(
            storage,
            repository,
            indexQueue,
            testSettings(),
            newUuid = { "new-${++given}" },
        )

    private fun file(name: String, sizeBytes: Long? = 1_024L) =
        DeviceDocument(ContentRef("content://device/$name"), name, sizeBytes)

    @Test
    fun `a PDF enters the library with its name, in the folder it is for`() = runTest {
        val report = useCase(listOf(file("Lease 2026.PDF")), folderUuid = "home")

        assertEquals(ImportReport(imported = 1), report)
        val imported = repository.imported.single()
        assertEquals("new-1", imported.uuid)
        assertEquals("Lease 2026", imported.originalName)
        assertEquals("home", imported.folderUuid)
        assertEquals(3, imported.pageCount)
        assertEquals("documents/new-1.pdf", imported.filePath)
        assertEquals(listOf("new-1"), indexQueue.queued)
    }

    @Test
    fun `one that the library has is left out, and its copy is removed`() = runTest {
        repository.documents.value = listOf(testDocument(uuid = "mine"))
        repository.hashes["mine"] = "hash-of-new-1"

        val report = useCase(listOf(file("Again.pdf"), file("New.pdf")), folderUuid = null)

        assertEquals(ImportReport(imported = 1, alreadyThere = 1), report)
        assertEquals(listOf("New"), repository.imported.map { it.originalName })
        assertEquals(listOf("documents/new-1.pdf"), storage.deleted)
        assertEquals(listOf("new-2"), indexQueue.queued)
    }

    // Room lets go of a cancelled caller only after it has written, and the document is there then.
    @Test
    fun `cancelling as a document is written down keeps its file and stops the rest`() = runTest {
        launch {
            repository.onImported = {
                this@launch.cancel()
                yield()
            }
            useCase(listOf(file("One.pdf"), file("Two.pdf")), folderUuid = null)
        }
            .join()

        assertEquals(listOf("One"), repository.imported.map { it.originalName })
        assertEquals(emptyList<String>(), storage.deleted)
    }

    @Test
    fun `one that cannot be read does not stop the rest`() = runTest {
        val lost = file("Lost.pdf")
        storage.outOfReach += lost.location

        val report = useCase(listOf(lost, file("Found.pdf")), folderUuid = null)

        assertEquals(ImportReport(imported = 1, unreadable = listOf("Lost.pdf")), report)
    }

    // The platform cannot count the pages of a damaged PDF or of one with a password.
    @Test
    fun `one that cannot be opened is not kept`() = runTest {
        storage.pageCount = null

        val report = useCase(listOf(file("Locked.pdf")), folderUuid = null)

        assertEquals(ImportReport(unreadable = listOf("Locked.pdf")), report)
        assertTrue(repository.imported.isEmpty())
        assertEquals(listOf("documents/new-1.pdf"), storage.deleted)
    }

    @Test
    fun `one that cannot be catalogued leaves no file behind`() = runTest {
        repository.addFailure = IllegalStateException("database is locked")

        val report = useCase(listOf(file("One.pdf")), folderUuid = null)

        assertEquals(listOf("One.pdf"), report.unreadable)
        assertEquals(listOf("documents/new-1.pdf"), storage.deleted)
    }

    @Test
    fun `one that does not fit is not copied, and a smaller one is`() = runTest {
        storage.usableBytes = 2_000L

        val report = useCase(listOf(file("Big.pdf", sizeBytes = 5_000L), file("Small.pdf")), null)

        assertEquals(ImportReport(imported = 1, withoutSpace = listOf("Big.pdf")), report)
        assertEquals(listOf("documents/new-1.pdf"), storage.files)
    }

    @Test
    fun `what was imported before stopping stays`() = runTest {
        val seen = mutableListOf<ImportReport>()
        val second = CompletableDeferred<Unit>()
        val stopping =
            ImportDocumentsUseCase(storage, repository, indexQueue, testSettings()) {
                "new-${++given}"
            }
        val job = launch {
            stopping(listOf(file("One.pdf")), folderUuid = null) { seen += it }
            second.await()
        }
        runCurrent()
        job.cancelAndJoin()

        assertEquals(listOf(ImportReport(imported = 1)), seen)
        assertEquals(1, repository.imported.size)
    }
}
