/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent.ParamKeys
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent.Types
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.feature.backup.presentation.BackupFixture.Companion.BACKUP
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice
import com.bobbyesp.docucraft.library.domain.backup.RestoreReport
import com.bobbyesp.docucraft.library.testing.FakeBackupArchive
import com.bobbyesp.docucraft.library.testing.FakeDocumentStorage
import com.bobbyesp.docucraft.library.testing.testFolderSnapshot
import com.bobbyesp.docucraft.library.testing.testSnapshot
import com.bobbyesp.scanner.ContentRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RestoreTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.library(archive: FakeBackupArchive? = null) =
        if (archive == null) {
            // The archive reads the files of the library it is of.
            BackupFixture(backgroundScope, dispatcher)
        } else {
            BackupFixture(backgroundScope, dispatcher, archive)
        }

    /** Where a library with [prepare] applied was backed up to. */
    private fun TestScope.backupOf(prepare: BackupFixture.() -> Unit): FakeBackupArchive {
        val storage = FakeDocumentStorage()
        val archive = FakeBackupArchive(storage)
        val old = library(archive)
        old.prepare()
        old.storage.contents.forEach { (path, content) -> storage.put(path, content) }
        old.session.create(BACKUP)
        runCurrent()
        assertEquals(NotificationType.Success, old.messages.single().type)
        return archive
    }

    private fun BackupFixture.restoring(ownsBackup: Boolean = true) =
        RestoreViewModel(
            ownsBackup = ownsBackup,
            session = session,
            now = { 2_000L },
            dispatcher = dispatcher,
        )

    @Test
    fun `a backup in an empty library brings everything back, settings too`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            val viewModel = new.restoring()

            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()
            val deciding = viewModel.state.value.deciding!!
            assertTrue(deciding.decisions.includeSettings)
            assertTrue(viewModel.state.value.hasChanges)

            viewModel.onSendIntent(RestoreIntent.Restore)
            runCurrent()

            assertEquals(
                RestoreStage.Finished(RestoreReport(added = 1)),
                viewModel.state.value.stage,
            )
            assertEquals("one", new.catalogue.library.documents.single().uuid)
            assertEquals("restored", new.events.lastValue(Types.RESTORE_FINISHED, ParamKeys.STATUS))
            assertEquals(
                "1",
                new.events.lastValue(Types.RESTORE_FINISHED, ParamKeys.DOCUMENT_COUNT),
            )
        }

    @Test
    fun `settings are left alone in a library that has documents`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            new.keep(testSnapshot("two"))
            val viewModel = new.restoring()

            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()

            assertFalse(viewModel.state.value.deciding!!.decisions.includeSettings)
        }

    @Test
    fun `a backup of what is already here leaves nothing to restore`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            new.keep(testSnapshot("one"))
            val viewModel = new.restoring()

            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()

            assertFalse(viewModel.state.value.hasChanges)
        }

    @Test
    fun `a conflict shows both versions and follows what is chosen for it`() =
        runTest(dispatcher) {
            val archive = backupOf {
                keep(testSnapshot("one", title = "Theirs", folderUuid = "may", updatedAt = 5_000))
                catalogue.library =
                    catalogue.library.copy(
                        folders =
                            listOf(
                                testFolderSnapshot("bills", "Bills"),
                                testFolderSnapshot("may", "May", parentUuid = "bills"),
                            )
                    )
            }
            val new = library(archive)
            new.keep(testSnapshot("one", title = "Mine"))
            val viewModel = new.restoring()

            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()
            val conflict = viewModel.state.value.conflicts.single()
            assertEquals("Mine", conflict.mine.title)
            assertNull(conflict.mine.folder)
            assertEquals("Theirs", conflict.theirs.title)
            assertEquals("Bills / May", conflict.theirs.folder)

            viewModel.onSendIntent(RestoreIntent.ChooseForDocument("one", ConflictChoice.MINE))
            viewModel.onSendIntent(RestoreIntent.Restore)
            runCurrent()

            assertEquals("Mine", new.catalogue.document("one").title)
            assertEquals(
                "1",
                new.events.lastValue(Types.RESTORE_FINISHED, ParamKeys.CONFLICT_COUNT),
            )
        }

    @Test
    fun `a file that is not a backup says so and another can be chosen`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            val other = ContentRef("content://backups/photos.zip")
            new.archive.archives[other] = mutableListOf("photo.jpg" to ByteArray(1))
            val viewModel = new.restoring()

            viewModel.onSendIntent(RestoreIntent.Open(other))
            runCurrent()
            assertEquals(
                RestoreStage.Choosing(OpenProblem.NOT_A_BACKUP),
                viewModel.state.value.stage,
            )

            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()
            assertEquals(1, viewModel.state.value.deciding!!.comparison.added.size)
        }

    @Test
    fun `a restoration without room is not started and can be decided again`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            new.storage.usableBytes = 1
            val viewModel = new.restoring()

            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()
            viewModel.onSendIntent(RestoreIntent.Restore)
            runCurrent()

            assertTrue(viewModel.state.value.deciding!!.problem is RestoreProblem.NotEnoughSpace)
            assertTrue(new.catalogue.library.documents.isEmpty())
        }

    @Test
    fun `a restoration that ends with nobody looking is told in a message`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })

            new.session.open(BACKUP)
            runCurrent()
            new.session.restore()
            runCurrent()

            assertEquals(NotificationType.Success, new.messages.single().type)
        }

    @Test
    fun `closing lets go of the backup that is open`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            val viewModel = new.restoring()
            viewModel.onSendIntent(RestoreIntent.Open(BACKUP))
            runCurrent()

            viewModel.onSendIntent(RestoreIntent.Close)
            runCurrent()

            assertEquals(RestoreStage.Choosing(), viewModel.state.value.stage)
        }

    @Test
    fun `cancelling a backup leaves nothing behind`() =
        runTest(dispatcher) {
            val old = library()
            old.keep(testSnapshot("one"))

            old.session.create(BACKUP)
            old.session.cancelCreation()
            runCurrent()

            assertNull(old.session.creation.value)
            assertTrue(old.archive.archives.isEmpty())
            assertTrue(old.messages.isEmpty())
        }

    @Test
    fun `cancelling a restoration goes back to choosing a backup`() =
        runTest(dispatcher) {
            val new = library(backupOf { keep(testSnapshot("one")) })
            new.session.open(BACKUP)
            runCurrent()

            new.session.restore()
            new.session.cancelRestoration()
            runCurrent()

            assertEquals(RestoreStage.Choosing(), new.session.restoration.value)
        }
}
