/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.core.domain.model.ThemeConfig
import com.bobbyesp.docucraft.core.domain.model.UserPreferences
import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.library.domain.usecase.RestoreDocumentUseCase
import com.bobbyesp.docucraft.library.testing.FakeBackupArchive
import com.bobbyesp.docucraft.library.testing.FakeBackupCatalogue
import com.bobbyesp.docucraft.library.testing.FakeDocumentIndexQueue
import com.bobbyesp.docucraft.library.testing.FakeDocumentStorage
import com.bobbyesp.docucraft.library.testing.FakeDocumentsRepository
import com.bobbyesp.docucraft.library.testing.testFolderSnapshot
import com.bobbyesp.docucraft.library.testing.testSnapshot
import com.bobbyesp.docucraft.library.testing.testTagSnapshot
import com.bobbyesp.scanner.ContentRef
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupUseCasesTest {

    private val storage = FakeDocumentStorage()
    private val archive = FakeBackupArchive(storage)
    private val old = Phone(storage, archive)

    @Test
    fun `a backup restored on an empty phone gives the same library`() = runTest {
        old.keep(
            testSnapshot(
                "one",
                title = "Factura",
                folderUuid = "bills",
                tagUuids = listOf("home"),
                isFavorite = true,
                ocrEnabled = true,
            )
        )
        old.keep(testSnapshot("two"))
        old.catalogue.library =
            old.catalogue.library.copy(
                folders = listOf(testFolderSnapshot("bills", "Facturas", color = "red")),
                tags = listOf(testTagSnapshot("home", "Casa", homePosition = 0)),
            )
        old.catalogue.texts["one"] =
            RecognizedText(listOf(RecognizedPage(index = 0, text = "Total", extractorVersion = 1)))
        old.preferences.value = UserPreferences(themeConfig = ThemeConfig.DARK)

        assertTrue(old.create(BACKUP)() is CreateBackupOutcome.Created)
        val new = Phone(FakeDocumentStorage(), archive)
        val report = new.restore(BACKUP, RestoreDecisions(includeSettings = true))

        assertEquals(RestoreReport(added = 2), report)
        assertEquals(old.catalogue.library, new.catalogue.library)
        assertEquals(old.catalogue.texts, new.catalogue.texts)
        assertEquals(ThemeConfig.DARK, new.preferences.value.themeConfig)
        assertEquals(listOf("one", "two"), new.queue.queued)
        assertTrue(
            new.storage.contents
                .getValue("documents/one.pdf")
                .contentEquals(storage.contents.getValue("documents/one.pdf"))
        )
    }

    @Test
    fun `the files of a backup are named after the documents and their folders`() = runTest {
        old.keep(testSnapshot("one", title = "Ticket: 1/2", folderUuid = "bills"))
        old.keep(testSnapshot("two", title = "ticket_ 1_2", folderUuid = "bills"))
        old.keep(testSnapshot("three", title = "Old", trashedAt = 5))
        old.catalogue.library =
            old.catalogue.library.copy(folders = listOf(testFolderSnapshot("bills", "Facturas")))

        val _ = old.create(BACKUP)()

        assertEquals(
            listOf(
                "manifest.json",
                "catalogue.json",
                "settings.json",
                "documents/Facturas/Ticket_ 1_2.pdf",
                "documents/Facturas/ticket_ 1_2 (2).pdf",
                "bin/Old.pdf",
            ),
            archive.archives.getValue(BACKUP).map { it.first },
        )
    }

    @Test
    fun `a document whose file is missing does not stop the backup`() = runTest {
        old.keep(testSnapshot("one"))
        old.keep(testSnapshot("lost"))
        storage.delete("documents/lost.pdf")

        val outcome = old.create(BACKUP)() as CreateBackupOutcome.Created

        assertEquals(1, outcome.withoutFile)
        assertEquals(2, outcome.manifest.documentCount)
    }

    @Test
    fun `a document that was never hashed is read before it is backed up`() = runTest {
        old.keep(testSnapshot("one"))
        val hash = old.catalogue.document("one").contentHash
        old.catalogue.library =
            old.catalogue.library.let { library ->
                library.copy(documents = library.documents.map { it.copy(contentHash = null) })
            }

        val _ = old.create(BACKUP)()

        assertEquals(hash, old.catalogue.document("one").contentHash)
    }

    @Test
    fun `a file that is not what the catalogue says is backed up as it is`() = runTest {
        old.keep(testSnapshot("one"))
        storage.put("documents/one.pdf", "changed".toByteArray())

        assertTrue(old.create(BACKUP)() is CreateBackupOutcome.Created)
        assertEquals(1, Phone(FakeDocumentStorage(), archive).restore(BACKUP).added)
    }

    @Test
    fun `a backup that does not read back as it was written is removed`() = runTest {
        old.keep(testSnapshot("one"))
        archive.onWrite = { name, content ->
            if (name.endsWith(".pdf")) content.copyOf(content.size - 1) else content
        }

        assertTrue(old.create(BACKUP)() is CreateBackupOutcome.Failed)
        assertEquals(listOf(BACKUP), archive.deleted)
    }

    @Test
    fun `cancelling a backup removes what was written`() = runTest {
        old.keep(testSnapshot("one"))
        archive.onWrite = { name, content ->
            if (name.endsWith(".pdf")) throw CancellationException() else content
        }

        try {
            val _ = old.create(BACKUP)()
            fail("It is still cancelled")
        } catch (_: CancellationException) {}
        assertEquals(listOf(BACKUP), archive.deleted)
    }

    @Test
    fun `a damaged document is reported and the others are restored`() = runTest {
        old.keep(testSnapshot("one", title = "One"))
        old.keep(testSnapshot("two", title = "Two"))
        val _ = old.create(BACKUP)()
        archive.replace(BACKUP, "documents/One.pdf", "other".toByteArray())

        val new = Phone(FakeDocumentStorage(), archive)
        val report = new.restore(BACKUP)

        assertEquals(RestoreReport(added = 1, notRestored = listOf("One")), report)
        assertEquals(listOf("two"), new.catalogue.library.documents.map { it.uuid })
        assertEquals(setOf("documents/two.pdf"), new.storage.contents.keys)
    }

    @Test
    fun `a cut backup restores what it has and goes on when it is whole`() = runTest {
        old.keep(testSnapshot("one", title = "One"))
        old.keep(testSnapshot("two", title = "Two"))
        val _ = old.create(BACKUP)()
        val new = Phone(FakeDocumentStorage(), archive)

        archive.readableEntries = 4
        val cut = new.restore(BACKUP)
        archive.readableEntries = Int.MAX_VALUE
        val whole = new.restore(BACKUP)

        assertEquals(RestoreReport(added = 1, notRestored = listOf("Two")), cut)
        assertEquals(RestoreReport(added = 1), whole)
        assertEquals(RestoreReport(), new.restore(BACKUP))
    }

    // Its file has the name the restored one would get, so it would be replaced and then deleted.
    @Test
    fun `a document that appears while restoring keeps its file`() = runTest {
        old.keep(testSnapshot("one", title = "One"))
        val _ = old.create(BACKUP)()
        val new = Phone(FakeDocumentStorage(), archive)
        val mine = "Written here".toByteArray()

        val outcome =
            new.restoring(BACKUP) { progress ->
                if (
                    progress.step == BackupProgress.Step.RESTORING && new.storage.contents.isEmpty()
                ) {
                    new.keep(testSnapshot("one", title = "Mine"))
                    new.storage.put("documents/one.pdf", mine)
                }
            }

        val report = (outcome as RestoreOutcome.Finished).report
        assertEquals(RestoreReport(notRestored = listOf("One")), report)
        assertArrayEquals(mine, new.storage.contents["documents/one.pdf"])
    }

    // Room lets go of a cancelled caller only after it has written, and the document is there then.
    @Test
    fun `cancelling as a document is written down keeps its file`() = runTest {
        old.keep(testSnapshot("one"))
        val _ = old.create(BACKUP)()
        val new = Phone(FakeDocumentStorage(), archive)

        launch {
            new.catalogue.onAdded = {
                this@launch.cancel()
                yield()
            }
            new.restoring(BACKUP)
        }
            .join()

        assertEquals(listOf("one"), new.catalogue.library.documents.map { it.uuid })
        assertEquals(setOf("documents/one.pdf"), new.storage.contents.keys)
    }

    @Test
    fun `nothing is touched when the documents do not fit`() = runTest {
        old.keep(testSnapshot("one"))
        val _ = old.create(BACKUP)()
        val new = Phone(FakeDocumentStorage().apply { usableBytes = 10 }, archive)

        val outcome = new.restoring(BACKUP)

        assertTrue(outcome is RestoreOutcome.NotEnoughSpace)
        assertEquals(LibrarySnapshot(), new.catalogue.library)
    }

    @Test
    fun `a document gets back the file it lost`() = runTest {
        old.keep(testSnapshot("one"))
        val _ = old.create(BACKUP)()
        storage.delete("documents/one.pdf")

        assertEquals(RestoreReport(repaired = 1), old.restore(BACKUP))
        assertTrue("documents/one.pdf" in storage.contents)
    }

    @Test
    fun `a file that is not a backup is told apart from a damaged one`() = runTest {
        val _ = old.create(BACKUP)()

        assertEquals(OpenBackupOutcome.NotABackup, old.open(ContentRef("content://nothing")))

        archive.replace(BACKUP, "catalogue.json", "{".toByteArray())
        assertEquals(OpenBackupOutcome.Damaged, old.open(BACKUP))

        archive.replace(BACKUP, "manifest.json", "[]".toByteArray())
        assertEquals(OpenBackupOutcome.NotABackup, old.open(BACKUP))
    }

    @Test
    fun `a backup of a later format asks for a newer app`() = runTest {
        val _ = old.create(BACKUP)()
        val manifest = (old.open(BACKUP) as OpenBackupOutcome.Opened).backup.manifest
        val later = manifest.copy(version = 9, minimumReaderVersion = 9)
        archive.replace(BACKUP, "manifest.json", BackupFormat.encode(later).toByteArray())
        archive.replace(BACKUP, "catalogue.json", "something else".toByteArray())

        assertEquals(OpenBackupOutcome.NeedsNewerApp, old.open(BACKUP))
    }

    @Test
    fun `an identity that is a path is left out`() = runTest {
        val _ = old.create(BACKUP)()
        val library =
            LibrarySnapshot(
                documents = listOf(testSnapshot("../../databases/x"), testSnapshot("a"))
            )
        archive.replace(BACKUP, "catalogue.json", BackupFormat.encode(library).toByteArray())

        val opened = old.open(BACKUP) as OpenBackupOutcome.Opened

        assertEquals(listOf("a"), opened.backup.library.documents.map { it.uuid })
    }

    @Test
    fun `settings stay unless they are asked for`() = runTest {
        old.preferences.value = UserPreferences(themeConfig = ThemeConfig.DARK)
        val _ = old.create(BACKUP)()
        val new = Phone(FakeDocumentStorage(), archive)

        new.restore(BACKUP)

        assertEquals(UserPreferences(), new.preferences.value)
    }

    @Test
    fun `a library that cannot be organized gets no documents`() = runTest {
        old.keep(testSnapshot("one"))
        val _ = old.create(BACKUP)()
        val new = Phone(FakeDocumentStorage(), archive)
        new.catalogue.organizeFailure = IllegalStateException()

        assertTrue(new.restoring(BACKUP) is RestoreOutcome.Failed)
        assertFalse(new.storage.contents.isNotEmpty())
    }

    /** One installation of the app. */
    private class Phone(val storage: FakeDocumentStorage, private val archive: FakeBackupArchive) {
        val catalogue = FakeBackupCatalogue()
        val queue = FakeDocumentIndexQueue()
        val preferences = MutableStateFlow(UserPreferences())
        private val settings =
            mockk<SettingsRepository> {
                every { settings } returns preferences
                coEvery { replaceAll(any()) } answers { preferences.value = firstArg() }
            }
        private val readLibrary = ReadLibraryUseCase(catalogue, storage)

        fun keep(document: DocumentSnapshot) {
            val content = "The content of ${document.uuid}".toByteArray()
            val path = "documents/${document.uuid}.pdf"
            storage.put(path, content)
            catalogue.library =
                catalogue.library.copy(
                    documents =
                        catalogue.library.documents +
                            document.copy(
                                file = path,
                                contentHash = FakeDocumentStorage.hashOf(content),
                                sizeBytes = content.size.toLong(),
                            )
                )
        }

        fun create(destination: ContentRef): suspend () -> CreateBackupOutcome = {
            CreateBackupUseCase(
                readLibrary = readLibrary,
                catalogue = catalogue,
                archive = archive,
                settings = settings,
                lock = BackupLock(),
                appVersion = "1.0",
                now = { 1_000L },
            )(destination)
        }

        suspend fun open(source: ContentRef) = OpenBackupUseCase(archive)(source)

        suspend fun restoring(
            source: ContentRef,
            decisions: RestoreDecisions = RestoreDecisions(),
            onProgress: (BackupProgress) -> Unit = {},
        ): RestoreOutcome {
            val opened = open(source) as OpenBackupOutcome.Opened
            return RestoreBackupUseCase(
                compare = CompareBackupUseCase(readLibrary),
                catalogue = catalogue,
                archive = archive,
                storage = storage,
                restoreFromBin = RestoreDocumentUseCase(FakeDocumentsRepository(), queue),
                indexQueue = queue,
                settings = settings,
                lock = BackupLock(),
                now = { 2_000L },
            )(opened.backup, decisions, onProgress)
        }

        suspend fun restore(
            source: ContentRef,
            decisions: RestoreDecisions = RestoreDecisions(),
        ): RestoreReport = (restoring(source, decisions) as RestoreOutcome.Finished).report
    }

    private companion object {
        val BACKUP = ContentRef("content://backups/one.zip")
    }
}
