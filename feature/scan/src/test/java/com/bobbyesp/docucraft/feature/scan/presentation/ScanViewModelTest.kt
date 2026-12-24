/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.presentation

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.model.UserPreferences
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.repository.ErrorReporter
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.feature.scan.domain.ScanRequestBus
import com.bobbyesp.docucraft.library.domain.usecase.SaveScanDraftUseCase
import com.bobbyesp.docucraft.library.testing.testSettings
import com.bobbyesp.scanner.ContentRef
import com.bobbyesp.scanner.DocumentScanner
import com.bobbyesp.scanner.ScanArtifact
import com.bobbyesp.scanner.ScanDraft
import com.bobbyesp.scanner.ScanError
import com.bobbyesp.scanner.ScanOutcome
import com.bobbyesp.scanner.ScanOutputFormat
import com.bobbyesp.scanner.ScanRequest
import com.bobbyesp.scanner.ScannerCapabilities
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// FakeDocumentScanner stands in for the engine behind the DocumentScanner port, so every outcome
// is reachable without a device or Play Services.
@OptIn(ExperimentalCoroutinesApi::class)
class ScanViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val documentScanner = FakeDocumentScanner()
    private val scanRequests = ScanRequestBus()
    private val saveScanDraftUseCase: SaveScanDraftUseCase = mockk()
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)
    private val errorReporter: ErrorReporter = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val scannedDraft =
        ScanDraft(
            artifacts = listOf(ScanArtifact.Pdf(ContentRef("content://scan"), 2)),
            capturedAtEpochMillis = 1_234L,
        )

    private fun completedScan() = ScanOutcome.Completed(scannedDraft)

    private fun createViewModel(
        saveResult: Result<String> = Result.success("doc-1"),
        savedState: SavedStateHandle = SavedStateHandle(),
        pendingScan: ScanOutcome? = null,
        reviewNewScans: Boolean = true,
    ): ScanViewModel {
        documentScanner.pending = pendingScan
        val stringProvider: StringProvider = mockk(relaxed = true)
        coEvery { saveScanDraftUseCase(any(), any()) } returns saveResult
        every { stringProvider.getError(any<Throwable>()) } returns "Something went wrong"
        every { stringProvider.get(any(), *anyVararg()) } returns "Something went wrong"

        return ScanViewModel(
            savedStateHandle = savedState,
            documentScanner = documentScanner,
            scanRequests = scanRequests,
            saveScanDraftUseCase = saveScanDraftUseCase,
            settings = testSettings(UserPreferences(reviewNewScans = reviewNewScans)),
            stringProvider = stringProvider,
            analyticsHelper = analyticsHelper,
            errorReporter = errorReporter,
        )
    }

    // Collects with an unconfined dispatcher because `advanceUntilIdle` does not wait for work in
    // the background scope, so a collector queued on the test dispatcher could miss messages.
    private fun TestScope.collectEvents(viewModel: ScanViewModel, events: MutableList<UiEvent>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.defaultEvents.toList(events)
        }
    }

    @Test
    fun `Start flips isScanning on immediately and starts a scan`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())

            // The intent handler sets it synchronously, before the scanner is reached.
            assertTrue(viewModel.state.value.isScanning)

            advanceUntilIdle()

            assertEquals(1, documentScanner.started)
            verify(exactly = 1) {
                analyticsHelper.logEvent(match { it.type == AnalyticsEvent.Types.SCAN_STARTED })
            }
        }

    @Test
    fun `Start while a scan is in flight is a no-op`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            assertEquals(1, documentScanner.started)
        }

    @Test
    fun `a completed scan clears isScanning and saves the document`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel(reviewNewScans = false)
            advanceUntilIdle()

            val events = mutableListOf<UiEvent>()
            collectEvents(viewModel, events)

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            documentScanner.finishWith(completedScan())
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isScanning)
            coVerify { saveScanDraftUseCase(scannedDraft, folderUuid = null) }
            assertTrue(
                events.any { it is UiEvent.ShowMessage && it.type == NotificationType.Success }
            )
            // Review is off in the settings, so the scan stays as it came and nothing is shown.
            assertNull(viewModel.state.value.toReview)
        }

    @Test
    fun `a saved scan waits to be reviewed, and is reviewed once`() =
        runTest(testDispatcher) {
            val savedState = SavedStateHandle()
            val viewModel = createViewModel(savedState = savedState)
            advanceUntilIdle()
            val events = mutableListOf<UiEvent>()
            collectEvents(viewModel, events)

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()
            documentScanner.finishWith(completedScan())
            advanceUntilIdle()

            assertEquals("doc-1", viewModel.state.value.toReview)
            assertEquals("doc-1", savedState.get<String>("scan_to_review"))
            // The review is what tells the user the scan is saved.
            assertTrue(events.isEmpty())

            viewModel.onSendIntent(ScanIntent.ReviewOpened)

            assertNull(viewModel.state.value.toReview)
            assertNull(savedState.get<String>("scan_to_review"))
        }

    @Test
    fun `a scan that was waiting for its review when the process died still gets it`() =
        runTest(testDispatcher) {
            val viewModel =
                createViewModel(savedState = SavedStateHandle(mapOf("scan_to_review" to "doc-9")))

            assertEquals("doc-9", viewModel.state.value.toReview)
        }

    @Test
    fun `a scan that failed to save has no review`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel(saveResult = Result.failure(IllegalStateException()))
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()
            documentScanner.finishWith(completedScan())
            advanceUntilIdle()

            assertNull(viewModel.state.value.toReview)
        }

    @Test
    fun `a save failure is reported instead of congratulating the user`() =
        runTest(testDispatcher) {
            val viewModel =
                createViewModel(saveResult = Result.failure(IllegalStateException("disk full")))
            advanceUntilIdle()

            val events = mutableListOf<UiEvent>()
            collectEvents(viewModel, events)

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()
            documentScanner.finishWith(completedScan())
            advanceUntilIdle()

            assertTrue(events.isNotEmpty())
            assertTrue(
                events.all { it is UiEvent.ShowMessage && it.type == NotificationType.Error }
            )
        }

    @Test
    fun `cancelling the scan is silent and saves nothing`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            val events = mutableListOf<UiEvent>()
            collectEvents(viewModel, events)

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            documentScanner.finishWith(ScanOutcome.Cancelled)
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isScanning)
            coVerify(exactly = 0) { saveScanDraftUseCase(any(), any()) }
            assertTrue("backing out of the scanner should not nag the user", events.isEmpty())
            verify(exactly = 1) {
                analyticsHelper.logEvent(match { it.type == AnalyticsEvent.Types.SCAN_CANCELLED })
            }
        }

    @Test
    fun `a failed scan tells the user and saves nothing`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            val events = mutableListOf<UiEvent>()
            collectEvents(viewModel, events)

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            documentScanner.finishWith(ScanOutcome.Failed(ScanError.EngineUnavailable))
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isScanning)
            coVerify(exactly = 0) { saveScanDraftUseCase(any(), any()) }
            assertTrue(
                events.any { it is UiEvent.ShowMessage && it.type == NotificationType.Error }
            )
            verify(exactly = 1) {
                analyticsHelper.logEvent(match { it.type == AnalyticsEvent.Types.SCAN_FAILED })
            }
            verify(exactly = 0) {
                analyticsHelper.logEvent(match { it.type == AnalyticsEvent.Types.SCAN_CANCELLED })
            }
        }

    @Test
    fun `an engine failure reports a fixed status, never the engine's message`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            val engineError = ScanError.Engine(IllegalStateException("/data/user/0/secret.pdf"))
            documentScanner.finishWith(ScanOutcome.Failed(engineError))
            advanceUntilIdle()

            verify(exactly = 1) {
                analyticsHelper.logEvent(
                    AnalyticsEvent(
                        type = AnalyticsEvent.Types.SCAN_FAILED,
                        extras =
                            listOf(
                                AnalyticsEvent.Param(
                                    AnalyticsEvent.ParamKeys.STATUS,
                                    "engine_error",
                                )
                            ),
                    )
                )
            }
        }

    @Test
    fun `an engine failure is recorded with its cause and reports the engine's code`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            val cause = IllegalStateException("scanner crashed")
            documentScanner.finishWith(ScanOutcome.Failed(ScanError.Engine(cause, code = 8)))
            advanceUntilIdle()

            verify(exactly = 1) { errorReporter.recordNonFatal(cause) }
            verify(exactly = 1) {
                analyticsHelper.logEvent(
                    AnalyticsEvent(
                        type = AnalyticsEvent.Types.SCAN_FAILED,
                        extras =
                            listOf(
                                AnalyticsEvent.Param(
                                    AnalyticsEvent.ParamKeys.STATUS,
                                    "engine_error",
                                ),
                                AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.ERROR_CODE, "8"),
                            ),
                    )
                )
            }
        }

    @Test
    fun `a failure that is not the engine's is not recorded as an error`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            documentScanner.finishWith(ScanOutcome.Failed(ScanError.PermissionDenied))
            advanceUntilIdle()

            verify(exactly = 0) { errorReporter.recordNonFatal(any()) }
        }

    @Test
    fun `an engine failure without a message reports the same status`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()

            documentScanner.finishWith(ScanOutcome.Failed(ScanError.Engine(RuntimeException())))
            advanceUntilIdle()

            verify(exactly = 1) {
                analyticsHelper.logEvent(
                    match {
                        it.type == AnalyticsEvent.Types.SCAN_FAILED &&
                            it.extras.single().value == "engine_error"
                    }
                )
            }
        }

    // Taking the request stops a second state holder from acting on the same one.
    @Test
    fun `an external scan request starts a scan and is taken`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            scanRequests.request()
            advanceUntilIdle()

            assertEquals(1, documentScanner.started)
            assertTrue(viewModel.state.value.isScanning)
            assertFalse("The request should have been taken", scanRequests.isPending.value)
        }

    // The widget may be what starts the app, so the request stands until the ViewModel exists and
    // is
    // then honored.
    @Test
    fun `a scan requested before the ViewModel existed is honored when it arrives`() =
        runTest(testDispatcher) {
            scanRequests.request()

            val viewModel = createViewModel()
            advanceUntilIdle()

            assertEquals(1, documentScanner.started)
            assertTrue(viewModel.state.value.isScanning)
        }

    @Test
    fun `a scan in flight is remembered where it survives process death`() =
        runTest(testDispatcher) {
            val savedState = SavedStateHandle()
            val viewModel = createViewModel(savedState = savedState)
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start())
            advanceUntilIdle()
            assertEquals(true, savedState.get<Boolean>("scan_in_flight"))

            documentScanner.finishWith(ScanOutcome.Cancelled)
            advanceUntilIdle()
            assertEquals(false, savedState.get<Boolean>("scan_in_flight"))
        }

    @Test
    fun `a scan that outlived the process is rejoined and saved`() =
        runTest(testDispatcher) {
            val viewModel =
                createViewModel(
                    savedState = SavedStateHandle(mapOf("scan_in_flight" to true)),
                    pendingScan = ScanOutcome.Completed(scannedDraft),
                )

            // The spinner returns with the session, before its outcome is known.
            assertTrue(viewModel.state.value.isScanning)

            advanceUntilIdle()

            assertEquals(1, documentScanner.resumed)
            assertEquals(0, documentScanner.started)
            coVerify { saveScanDraftUseCase(scannedDraft, folderUuid = null) }
            assertFalse(viewModel.state.value.isScanning)
        }

    @Test
    fun `a scan made from a folder is saved in it`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(ScanIntent.Start(folderUuid = "bills"))
            advanceUntilIdle()
            documentScanner.finishWith(completedScan())
            advanceUntilIdle()

            coVerify(exactly = 1) { saveScanDraftUseCase(scannedDraft, folderUuid = "bills") }
        }

    @Test
    fun `a scan that outlived the process still goes in its folder`() =
        runTest(testDispatcher) {
            val savedState = SavedStateHandle()
            createViewModel(savedState = savedState)
                .onSendIntent(ScanIntent.Start(folderUuid = "bills"))
            advanceUntilIdle()

            createViewModel(
                savedState =
                    SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) }),
                pendingScan = ScanOutcome.Completed(scannedDraft),
            )
            advanceUntilIdle()

            coVerify(exactly = 1) { saveScanDraftUseCase(scannedDraft, folderUuid = "bills") }
        }

    // A widget's scan is for no folder, whatever the scan before it was for.
    @Test
    fun `a scan from outside the UI does not follow the last one into its folder`() =
        runTest(testDispatcher) {
            val savedState = SavedStateHandle(mapOf("scan_folder" to "bills"))
            createViewModel(savedState = savedState)

            scanRequests.request()
            advanceUntilIdle()
            documentScanner.finishWith(completedScan())
            advanceUntilIdle()

            coVerify(exactly = 1) { saveScanDraftUseCase(scannedDraft, folderUuid = null) }
        }

    // The flag can be stale because the process may have died before anything launched.
    @Test
    fun `nothing left to rejoin just stops the spinner`() =
        runTest(testDispatcher) {
            val viewModel =
                createViewModel(
                    savedState = SavedStateHandle(mapOf("scan_in_flight" to true)),
                    pendingScan = null,
                )
            advanceUntilIdle()

            assertEquals(1, documentScanner.resumed)
            assertFalse(viewModel.state.value.isScanning)
            coVerify(exactly = 0) { saveScanDraftUseCase(any(), any()) }
        }

    @Test
    fun `a ViewModel with no scan in flight does not go looking for one`() =
        runTest(testDispatcher) {
            createViewModel()
            advanceUntilIdle()

            assertEquals(0, documentScanner.resumed)
        }

    private class FakeDocumentScanner : DocumentScanner {

        override val capabilities =
            ScannerCapabilities(
                supportedOutputs = setOf(ScanOutputFormat.PDF),
                supportsGalleryImport = true,
                maxPages = null,
                requiresCameraPermission = false,
            )

        private val session = CompletableDeferred<ScanOutcome>()

        var started = 0
            private set

        var resumed = 0
            private set

        var pending: ScanOutcome? = null

        override suspend fun scan(request: ScanRequest): ScanOutcome {
            started++
            return session.await()
        }

        override suspend fun resumePendingScan(): ScanOutcome? {
            resumed++
            return pending
        }

        fun finishWith(outcome: ScanOutcome) {
            session.complete(outcome)
        }
    }
}
