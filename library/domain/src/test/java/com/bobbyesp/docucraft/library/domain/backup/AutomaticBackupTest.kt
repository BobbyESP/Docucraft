/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.core.domain.model.UserPreferences
import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.library.testing.FakeAutomaticBackupSchedule
import com.bobbyesp.docucraft.library.testing.FakeAutomaticBackupStore
import com.bobbyesp.docucraft.library.testing.FakeBackupArchive
import com.bobbyesp.docucraft.library.testing.FakeBackupCatalogue
import com.bobbyesp.docucraft.library.testing.FakeBackupFolders
import com.bobbyesp.docucraft.library.testing.FakeDocumentStorage
import com.bobbyesp.docucraft.library.testing.testSnapshot
import com.bobbyesp.scanner.ContentRef
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AutomaticBackupTest {

    private val storage = FakeDocumentStorage()
    private val archive = FakeBackupArchive(storage)
    private val catalogue = FakeBackupCatalogue()
    private val folders = FakeBackupFolders(archive)
    private val store = FakeAutomaticBackupStore()
    private val schedule = FakeAutomaticBackupSchedule()
    private val settings =
        mockk<SettingsRepository> { every { settings } returns flowOf(UserPreferences()) }
    private var clock = 100.days

    private val set = SetAutomaticBackupUseCase(store, folders, schedule)
    private val run =
        ReadLibraryUseCase(catalogue, storage).let { readLibrary ->
            RunAutomaticBackupUseCase(
                store = store,
                folders = folders,
                archive = archive,
                createBackup =
                    CreateBackupUseCase(
                        readLibrary = readLibrary,
                        catalogue = catalogue,
                        archive = archive,
                        settings = settings,
                        lock = BackupLock(),
                        appVersion = "1.0",
                        now = { clock.inWholeMilliseconds },
                    ),
                readLibrary = readLibrary,
                settings = settings,
                now = { clock.inWholeMilliseconds },
            )
        }

    @Test
    fun `it does nothing until it is turned on`() = runTest {
        assertEquals(AutomaticBackupOutcome.NotDue, run())
        assertTrue(archive.archives.isEmpty())
    }

    @Test
    fun `turning it on makes a backup, and the next waits its time`() = runTest {
        set.turnOn(FOLDER)

        assertEquals(1, schedule.turns)
        assertTrue(run() is AutomaticBackupOutcome.Created)
        addDocument("one")
        clock += 6.days
        assertEquals(AutomaticBackupOutcome.NotDue, run())
        // A turn comes when the system finds it a good moment, a little early too.
        clock += 20.hours
        assertTrue(run() is AutomaticBackupOutcome.Created)
    }

    @Test
    fun `a library that did not change is not backed up again`() = runTest {
        addDocument("one")
        set.turnOn(FOLDER)
        run()
        clock += 7.days

        assertEquals(AutomaticBackupOutcome.Unchanged, run())
        assertEquals(1, archive.archives.size)
        assertEquals(clock.inWholeMilliseconds, store.automaticBackup.value.lastCheckedAt)
    }

    @Test
    fun `a backup the user deleted is made again though nothing changed`() = runTest {
        set.turnOn(FOLDER)
        run()
        archive.archives.clear()
        clock += 7.days

        assertTrue(run() is AutomaticBackupOutcome.Created)
    }

    @Test
    fun `only its own oldest backups are removed`() = runTest {
        val manual = ContentRef("$FOLDER/Docucraft-1970-01-01-0000.zip")
        archive.archives[manual] = mutableListOf()
        set.turnOn(FOLDER)
        set.setKeep(2)

        repeat(4) {
            addDocument("doc-$it")
            assertTrue(run() is AutomaticBackupOutcome.Created)
            clock += 7.days
        }

        assertEquals(3, archive.archives.size)
        assertTrue(manual in archive.archives)
        assertEquals(2, store.automaticBackup.value.written.size)
        assertTrue(folders.names.none { "unfinished" in it })
    }

    @Test
    fun `a failure keeps the backups there are and is tried again the next day`() = runTest {
        set.turnOn(FOLDER)
        set.setKeep(1)
        run()
        val good = archive.archives.keys.toList()
        addDocument("one")
        clock += 7.days
        archive.onWrite = { _, _ -> throw IOException("Full") }

        assertEquals(AutomaticBackupOutcome.Failed(AutomaticBackupFailure.OTHER), run())
        assertEquals(good, archive.archives.keys.toList())

        clock += 1.days
        archive.onWrite = { _, content -> content }
        assertTrue(run() is AutomaticBackupOutcome.Created)
        assertNull(store.automaticBackup.value.failure)
    }

    @Test
    fun `a folder that is gone is reported once`() = runTest {
        set.turnOn(FOLDER)
        folders.accessible.clear()

        assertEquals(
            AutomaticBackupOutcome.Failed(AutomaticBackupFailure.FOLDER_UNAVAILABLE),
            run(),
        )
        assertFalse(store.automaticBackup.value.isFailureSeen)

        store.update { it.copy(isFailureSeen = true) }
        clock += 1.days
        run()
        assertTrue(store.automaticBackup.value.isFailureSeen)
    }

    @Test
    fun `a backup the system stops waits until the next day`() = runTest {
        set.turnOn(FOLDER)
        archive.onWrite = { _, _ -> throw CancellationException() }

        try {
            run()
            fail("It is still cancelled")
        } catch (_: CancellationException) {}
        archive.onWrite = { _, content -> content }

        assertEquals(AutomaticBackupFailure.INTERRUPTED, store.automaticBackup.value.failure)
        assertEquals(AutomaticBackupOutcome.NotDue, run())
        clock += 1.days
        assertTrue(run() is AutomaticBackupOutcome.Created)
    }

    @Test
    fun `what a backup left when the app died is removed by the next`() = runTest {
        set.turnOn(FOLDER)
        val leftover = folders.createFile(FOLDER, "leftover.zip")
        store.update { it.copy(unfinished = leftover) }

        run()

        assertFalse(folders.exists(leftover))
    }

    @Test
    fun `another folder starts anew and leaves the first as it is`() = runTest {
        set.turnOn(FOLDER)
        set.setFrequency(BackupFrequency.DAILY)
        run()

        set.turnOn("content://other")
        val automatic = store.automaticBackup.value

        assertEquals(BackupFrequency.DAILY, automatic.frequency)
        assertTrue(automatic.written.isEmpty())
        assertEquals(setOf("content://other"), folders.accessible)
        assertEquals(1, archive.archives.size)
        assertTrue(run() is AutomaticBackupOutcome.Created)
    }

    private fun addDocument(uuid: String) {
        val content = uuid.toByteArray()
        storage.put("documents/$uuid.pdf", content)
        val document =
            testSnapshot(uuid, contentHash = FakeDocumentStorage.hashOf(content))
                .copy(sizeBytes = content.size.toLong())
        catalogue.library =
            catalogue.library.copy(documents = catalogue.library.documents + document)
    }

    private companion object {
        const val FOLDER = "content://folder"
    }
}
