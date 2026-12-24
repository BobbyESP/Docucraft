/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import androidx.core.net.toUri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bobbyesp.docucraft.core.domain.model.UserPreferences
import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.library.data.db.DatabaseTriggers
import com.bobbyesp.docucraft.library.data.db.DocumentsDatabase
import com.bobbyesp.docucraft.library.data.repository.DocumentActivityRepositoryImpl
import com.bobbyesp.docucraft.library.data.repository.DocumentsRepositoryImpl
import com.bobbyesp.docucraft.library.data.repository.FoldersRepositoryImpl
import com.bobbyesp.docucraft.library.data.repository.PagesRepositoryImpl
import com.bobbyesp.docucraft.library.data.repository.TagsRepositoryImpl
import com.bobbyesp.docucraft.library.data.search.Fts4SearchIndex
import com.bobbyesp.docucraft.library.data.service.DocumentOperationsServiceImpl
import com.bobbyesp.docucraft.library.data.storage.DocumentLocations
import com.bobbyesp.docucraft.library.data.storage.DocumentStorageImpl
import com.bobbyesp.docucraft.library.domain.SortOption
import com.bobbyesp.docucraft.library.domain.backup.BackupLock
import com.bobbyesp.docucraft.library.domain.backup.CompareBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice
import com.bobbyesp.docucraft.library.domain.backup.CreateBackupOutcome
import com.bobbyesp.docucraft.library.domain.backup.CreateBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupOutcome
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.ReadLibraryUseCase
import com.bobbyesp.docucraft.library.domain.backup.RestoreBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.RestoreDecisions
import com.bobbyesp.docucraft.library.domain.backup.RestoreOutcome
import com.bobbyesp.docucraft.library.domain.backup.RestoreReport
import com.bobbyesp.docucraft.library.domain.indexing.DocumentIndexQueue
import com.bobbyesp.docucraft.library.domain.model.NewScan
import com.bobbyesp.docucraft.library.domain.model.PageTextStatus
import com.bobbyesp.docucraft.library.domain.model.ReadingPosition
import com.bobbyesp.docucraft.library.domain.repository.PageTextRecord
import com.bobbyesp.docucraft.library.domain.usecase.RestoreDocumentUseCase
import com.bobbyesp.documentcontent.ContentOrigin
import com.bobbyesp.documentcontent.NormalizedRect
import com.bobbyesp.documentcontent.TextLine
import com.bobbyesp.documentcontent.TextWord
import com.bobbyesp.scanner.ContentRef
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Runs the whole feature on a real catalogue, real files and a real archive, since what has to hold
// is that nothing of a library is lost between them.
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val documentsDirectory = File(context.filesDir, "documents")
    private val backupFile = File(context.cacheDir, "round-trip.zip")
    private val backup = ContentRef(backupFile.toUri().toString())
    private val storage = DocumentStorageImpl(context, DocumentOperationsServiceImpl(context))
    private val archive = ZipBackupArchive(AndroidArchiveFiles(context))

    private val phones = mutableListOf<Phone>()

    @Before
    fun startEmpty() {
        documentsDirectory.deleteRecursively()
        backupFile.delete()
    }

    @After
    fun cleanUp() {
        phones.forEach { it.database.close() }
        documentsDirectory.deleteRecursively()
        backupFile.delete()
    }

    @Test
    fun aLibraryIsTheSameAfterBeingRestoredOnAnEmptyPhone() = runBlocking {
        val old = Phone()
        old.fill()
        val before = old.library()
        val outcome = old.create()

        documentsDirectory.deleteRecursively()
        val new = Phone()
        val report = new.restore()

        assertTrue("$outcome", outcome is CreateBackupOutcome.Created)
        assertEquals(RestoreReport(added = 3), report)
        // Going to the bin again is what the date of a document in the bin says.
        val after = new.library()
        assertEquals(before.folders.toSet(), after.folders.toSet())
        assertEquals(before.tags.toSet(), after.tags.toSet())
        assertEquals(
            before.documents.map { it.copy(trashedAt = null) }.toSet(),
            after.documents.map { it.copy(trashedAt = null) }.toSet(),
        )
        assertEquals(RESTORED_AT, after.documents.single { it.uuid == "binned" }.trashedAt)
    }

    @Test
    fun whatWasRecognizedNeedsNoRecognitionAndCanBeFound() = runBlocking {
        val old = Phone()
        old.fill()
        old.create()
        documentsDirectory.deleteRecursively()

        val new = Phone()
        new.restore()

        assertEquals(
            listOf(PageTextStatus.EXTRACTED, PageTextStatus.NO_TEXT, PageTextStatus.PENDING),
            new.pages.pagesOf("bill").map { it.textStatus },
        )
        assertEquals(LINES, new.pages.recognizedText("bill", 0)?.lines)
        assertEquals(
            listOf("bill"),
            Fts4SearchIndex(new.database.searchDao()).search("kilovatios").map { it.documentUuid },
        )
    }

    @Test
    fun restoringTwiceChangesNothingTheSecondTime() = runBlocking {
        val old = Phone()
        old.fill()
        old.create()
        documentsDirectory.deleteRecursively()
        val new = Phone()
        new.restore()
        val once = new.library()

        assertEquals(RestoreReport(), new.restore())
        assertEquals(once, new.library())
    }

    @Test
    fun theBackupsVersionReplacesTheDetailsAndNothingElse() = runBlocking {
        val phone = Phone()
        phone.fill()
        phone.create()
        phone.documents.modifyFields("bill", title = "Changed", description = null)
        phone.folders.moveDocuments(listOf("bill"), folderUuid = null)
        phone.tags.untag("bill", "home")
        phone.pages.setTextRecognition("bill", false)

        val report = phone.restore(RestoreDecisions(ConflictChoice.BACKUP))

        val bill = phone.library().documents.single { it.uuid == "bill" }
        assertEquals(RestoreReport(updated = 1), report)
        assertEquals("Factura", bill.title)
        assertEquals("year", bill.folderUuid)
        assertEquals(listOf("home"), bill.tagUuids)
        assertTrue(bill.ocrEnabled)
        assertEquals(
            List(3) { PageTextStatus.PENDING },
            phone.pages.pagesOf("bill").map { it.textStatus },
        )
    }

    @Test
    fun keepingBothLeavesTwoDocuments() = runBlocking {
        val phone = Phone()
        phone.fill()
        phone.create()
        phone.documents.modifyFields("bill", title = "Changed", description = null)

        val report = phone.restore(RestoreDecisions(ConflictChoice.BOTH))
        val again = phone.restore(RestoreDecisions(ConflictChoice.BOTH))

        val titles = phone.library().documents.mapNotNull { it.title }.toSet()
        assertEquals(RestoreReport(added = 1), report)
        assertEquals(RestoreReport(), again)
        assertEquals(setOf("Changed", "Factura"), titles)
    }

    @Test
    fun aDocumentWhoseFileWasLostOpensAgain() = runBlocking {
        val phone = Phone()
        phone.fill()
        phone.create()
        storage.delete("documents/bill.pdf")

        assertEquals(RestoreReport(repaired = 1), phone.restore())
        assertEquals(3, storage.pageCount("documents/bill.pdf"))
    }

    // The app gives every document an activity. Without one it must not be taken for missing,
    // because
    // the backup would lose it, and restoring would write over its file.
    @Test
    fun aDocumentWithNoActivityIsStillInTheLibrary() = runBlocking {
        val phone = Phone()
        phone.fill()
        phone.create()
        val before = phone.library().documents.map { it.uuid }.toSet()
        phone.database.openHelper.writableDatabase.execSQL("DELETE FROM document_activity")

        assertEquals(before, phone.library().documents.map { it.uuid }.toSet())
        assertEquals(RestoreReport(), phone.restore())
        assertEquals(3, storage.pageCount("documents/bill.pdf"))
    }

    @Test
    fun aBackupThatIsCutRestoresWhatItHas() = runBlocking {
        val old = Phone()
        old.fill()
        old.create()
        documentsDirectory.deleteRecursively()
        val whole = backupFile.readBytes()
        backupFile.writeBytes(whole.copyOf(whole.size * 2 / 3))

        val report = Phone().restore()

        assertEquals(3, report.added + report.notRestored.size)
        assertFalse(report.notRestored.isEmpty())
        assertEquals(report.added, documentsDirectory.listFiles().orEmpty().size)
    }

    /** One installation of the app. They share the files directory, as there is only one. */
    private inner class Phone {
        val database =
            Room.inMemoryDatabaseBuilder(context, DocumentsDatabase::class.java)
                .addCallback(DatabaseTriggers.CreateOnNewDatabase)
                .build()
                .also { phones += this }
        private val locations = DocumentLocations(context)
        private var clock = 1_000L
        val documents =
            DocumentsRepositoryImpl(database.documentDao(), locations, now = { clock++ })
        val folders = FoldersRepositoryImpl(database, locations, now = { clock++ })
        val tags = TagsRepositoryImpl(database, locations, now = { clock++ })
        val pages = PagesRepositoryImpl(database.pageDao(), now = { clock++ })
        private val activity =
            DocumentActivityRepositoryImpl(database.activityDao(), locations, now = { clock++ })
        private val catalogue = RoomBackupCatalogue(database, now = { clock++ })
        private val readLibrary = ReadLibraryUseCase(catalogue, storage)
        private val queue =
            object : DocumentIndexQueue {
                override fun enqueue(documentUuid: String) = Unit
            }

        suspend fun library() = readLibrary()

        suspend fun fill() {
            folders.create("bills", "Facturas", parentUuid = null)
            folders.create("year", "2026", parentUuid = "bills")
            folders.setAppearance("bills", color = "teal", icon = "receipt")
            folders.setPinned("year", true)
            folders.setSort("bills", SortOption.NameAsc)
            tags.getOrCreate("home", "Casa")
            tags.setColor("home", "red")
            tags.setHomeSections(listOf("home"))

            save("bill", recognizeText = true)
            documents.modifyFields("bill", title = "Factura", description = "Luz")
            documents.setFavorite("bill", true)
            folders.moveDocuments(listOf("bill"), "year")
            tags.tag("bill", "home")
            pages.storeText(
                "bill",
                pageIndex = 0,
                text =
                    PageTextRecord(
                        text = "Consumo en kilovatios",
                        origin = ContentOrigin.RECOGNIZED,
                        confidence = 0.75f,
                        engine = "mlkit-latin",
                        language = "es",
                        layout = LINES,
                    ),
                extractorVersion = 1,
            )
            pages.storeWithoutText("bill", 1, PageTextStatus.NO_TEXT, extractorVersion = 1)
            activity.recordOpened("bill")
            activity.rememberReadingPosition("bill", ReadingPosition(2, 0.25f))

            save("plain")
            save("binned")
            documents.moveToBin("binned")
        }

        private suspend fun save(uuid: String, recognizeText: Boolean = false) {
            // A different file for each, because the same content is the same document.
            val fixture =
                when (uuid) {
                    "bill" -> "text-and-links.pdf"
                    "plain" -> "rotated-mixed-sizes.pdf"
                    else -> "scanned-image-only.pdf"
                }
            val stored =
                instrumentation.context.assets.open("fixtures/$fixture").use {
                    storage.storeDocument(it, uuid)
                }
            documents.addScan(
                NewScan(
                    uuid = uuid,
                    originalName = "Scan_$uuid",
                    filePath = stored.filePath,
                    sizeBytes = stored.sizeBytes,
                    contentHash = stored.contentHash,
                    pageCount = checkNotNull(stored.pageCount),
                    capturedAtEpochMillis = 500L,
                    recognizeText = recognizeText,
                )
            )
        }

        suspend fun create(): CreateBackupOutcome =
            CreateBackupUseCase(
                readLibrary = readLibrary,
                catalogue = catalogue,
                archive = archive,
                settings = settings,
                lock = BackupLock(),
                appVersion = "test",
            )(backup)

        suspend fun restore(decisions: RestoreDecisions = RestoreDecisions()): RestoreReport {
            val opened = OpenBackupUseCase(archive)(backup) as OpenBackupOutcome.Opened
            val outcome =
                RestoreBackupUseCase(
                    compare = CompareBackupUseCase(readLibrary),
                    catalogue = catalogue,
                    archive = archive,
                    storage = storage,
                    restoreFromBin = RestoreDocumentUseCase(documents, queue),
                    indexQueue = queue,
                    settings = settings,
                    lock = BackupLock(),
                    now = { RESTORED_AT },
                )(opened.backup, decisions)
            return (outcome as RestoreOutcome.Finished).report
        }
    }

    /** Preferences that can only be read, which is all these tests ask of them. */
    private val settings =
        Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(SettingsRepository::class.java),
        ) { _, method, _ ->
            check(method.name == "getSettings") { "Unexpected ${method.name}" }
            flowOf(UserPreferences())
        } as SettingsRepository

    private companion object {
        const val RESTORED_AT = 9_000L

        val LINES =
            listOf(TextLine(listOf(TextWord("Consumo", NormalizedRect(0.1f, 0.1f, 0.3f, 0.2f)))))
    }
}
