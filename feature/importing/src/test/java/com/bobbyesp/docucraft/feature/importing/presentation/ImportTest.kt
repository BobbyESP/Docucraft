/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.importing.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.notifications.InAppNotification
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.repository.InAppNotificationsService
import com.bobbyesp.docucraft.core.domain.usecase.NotifyUserUseCase
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocument
import com.bobbyesp.docucraft.library.domain.importing.ImportDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.importing.ImportReport
import com.bobbyesp.docucraft.library.testing.FakeDeviceDocuments
import com.bobbyesp.docucraft.library.testing.FakeDocumentIndexQueue
import com.bobbyesp.docucraft.library.testing.FakeDocumentStorage
import com.bobbyesp.docucraft.library.testing.FakeDocumentsRepository
import com.bobbyesp.docucraft.library.testing.FakeFoldersRepository
import com.bobbyesp.docucraft.library.testing.testFolder
import com.bobbyesp.docucraft.library.testing.testSettings
import com.bobbyesp.scanner.ContentRef
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The screen's ViewModel and the session under it, over the real use case. */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportTest {

    private val dispatcher = StandardTestDispatcher()
    private val device = FakeDeviceDocuments()
    private val storage = FakeDocumentStorage()
    private val documents = FakeDocumentsRepository()
    private val events = mutableListOf<AnalyticsEvent>()
    private val messages = mutableListOf<InAppNotification>()
    private var given = 0
    private lateinit var session: ImportSession

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.session(): ImportSession {
        val analytics =
            mockk<AnalyticsHelper>(relaxed = true) {
                every { logEvent(any()) } answers { events += firstArg<AnalyticsEvent>() }
            }
        val notifications =
            mockk<InAppNotificationsService>(relaxed = true) {
                every { show(any()) } answers { messages += firstArg<InAppNotification>() }
            }
        return ImportSession(
                scope = backgroundScope,
                device = device,
                importDocuments =
                    ImportDocumentsUseCase(
                        storage,
                        documents,
                        FakeDocumentIndexQueue(),
                        testSettings(),
                        newUuid = { "new-${++given}" },
                    ),
                notifyUser = NotifyUserUseCase(mockk(relaxed = true), notifications),
                analytics = analytics,
                dispatcher = dispatcher,
            )
            .also { session = it }
    }

    private fun TestScope.viewModel(folderUuid: String? = null): ImportViewModel =
        ImportViewModel(
                folderUuid = folderUuid,
                session = session(),
                folders = FakeFoldersRepository(listOf(testFolder("home", name = "Home"))),
            )
            .also { runCurrent() }

    private fun TestScope.send(viewModel: ImportViewModel, intent: ImportIntent) {
        viewModel.onSendIntent(intent)
        runCurrent()
    }

    private fun file(name: String) = DeviceDocument(ContentRef("content://device/$name"), name)

    private fun status() =
        events.last().extras.first { it.key == AnalyticsEvent.ParamKeys.STATUS }.value

    @Test
    fun `the files picked are imported into the folder it was opened from`() =
        runTest(dispatcher) {
            val viewModel = viewModel(folderUuid = "home")
            assertEquals("Home", viewModel.state.value.folderName)

            send(viewModel, ImportIntent.ImportFiles(listOf(file("a.pdf").location)))

            assertEquals(
                ImportStage.Finished(ImportReport(imported = 1)),
                viewModel.state.value.stage,
            )
            assertEquals("home", documents.imported.single().folderUuid)
            assertEquals("complete", status())
            assertTrue(messages.isEmpty())
        }

    @Test
    fun `picking nothing changes nothing`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            send(viewModel, ImportIntent.ImportFiles(emptyList()))

            assertEquals(ImportStage.Choosing(), viewModel.state.value.stage)
        }

    @Test
    fun `what a folder has shows as it is found, and only what is selected is imported`() =
        runTest(dispatcher) {
            val rest = CompletableDeferred<Unit>()
            device.folders["tree"] = flow {
                emit(listOf(file("a.pdf"), file("b.pdf")))
                rest.await()
                emit(listOf(file("c.pdf")))
            }
            val viewModel = viewModel()

            send(viewModel, ImportIntent.SearchFolder("tree"))
            val searching = viewModel.state.value.stage as ImportStage.Selecting
            assertEquals(2, searching.found.size)
            assertTrue(searching.isSearching)

            // Selecting does not wait for the search to end.
            send(viewModel, ImportIntent.Toggle(file("b.pdf").location))
            rest.complete(Unit)
            runCurrent()
            send(viewModel, ImportIntent.Toggle(file("c.pdf").location))
            send(viewModel, ImportIntent.ImportSelected)

            assertEquals(listOf("b", "c"), documents.imported.map { it.originalName })
        }

    @Test
    fun `everything found can be selected and left out again`() =
        runTest(dispatcher) {
            device.folders["tree"] = flowOf(listOf(file("a.pdf")), listOf(file("b.pdf")))
            val viewModel = viewModel()
            send(viewModel, ImportIntent.SearchFolder("tree"))

            send(viewModel, ImportIntent.SelectAll(true))
            assertEquals(2, (session.stage.value as ImportStage.Selecting).selected.size)

            send(viewModel, ImportIntent.SelectAll(false))
            assertEquals(0, (session.stage.value as ImportStage.Selecting).selected.size)
        }

    @Test
    fun `stopping the search keeps what was found`() =
        runTest(dispatcher) {
            device.folders["tree"] = flow {
                emit(listOf(file("a.pdf")))
                CompletableDeferred<Unit>().await()
            }
            val viewModel = viewModel()
            send(viewModel, ImportIntent.SearchFolder("tree"))

            send(viewModel, ImportIntent.StopSearching)

            assertEquals(
                ImportStage.Selecting(found = listOf(file("a.pdf")), isSearching = false),
                viewModel.state.value.stage,
            )
        }

    @Test
    fun `a folder that cannot be read says so where another can be chosen`() =
        runTest(dispatcher) {
            device.folders["tree"] = flow { throw IOException() }
            val viewModel = viewModel()

            send(viewModel, ImportIntent.SearchFolder("tree"))

            assertEquals(
                ImportStage.Choosing(isFolderUnreadable = true),
                viewModel.state.value.stage,
            )
        }

    @Test
    fun `cancelling before anything was imported goes back to choosing`() =
        runTest(dispatcher) {
            val session = session()

            // Before the work has had a turn to start.
            session.importFiles(listOf(file("a.pdf").location), folderUuid = null)
            session.cancel()
            runCurrent()

            assertEquals(ImportStage.Choosing(), session.stage.value)
            assertEquals("cancelled", status())
            assertTrue(documents.imported.isEmpty())
        }

    // The screen is gone, so its report would be seen by nobody.
    @Test
    fun `an import that ends with nobody watching is announced`() =
        runTest(dispatcher) {
            val session = session()

            session.importFiles(listOf(file("a.pdf").location), folderUuid = null)
            runCurrent()

            assertEquals(1, messages.size)
            assertEquals(ImportStage.Finished(ImportReport(imported = 1)), session.stage.value)
        }

    @Test
    fun `one left out makes it incomplete, and the event counts what was imported`() =
        runTest(dispatcher) {
            storage.outOfReach += file("lost.pdf").location
            val viewModel = viewModel()

            send(
                viewModel,
                ImportIntent.ImportFiles(
                    listOf(file("lost.pdf").location, file("found.pdf").location)
                ),
            )

            assertEquals("incomplete", status())
            assertEquals(
                "1",
                events
                    .last()
                    .extras
                    .first { it.key == AnalyticsEvent.ParamKeys.DOCUMENT_COUNT }
                    .value,
            )
        }
}
