/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.importing.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.usecase.NotifyUserUseCase
import com.bobbyesp.docucraft.feature.importing.R
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocument
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocuments
import com.bobbyesp.docucraft.library.domain.importing.ImportDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.importing.ImportReport
import com.bobbyesp.scanner.ContentRef
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where bringing PDFs into the library is. */
sealed interface ImportStage {
    /** @property isFolderUnreadable Whether the folder just chosen could not be searched. */
    data class Choosing(val isFolderUnreadable: Boolean = false) : ImportStage

    /**
     * What a folder and those inside it have.
     *
     * @property isSearching Whether there may be more.
     */
    data class Selecting(
        val found: List<DeviceDocument> = emptyList(),
        val selected: Set<ContentRef> = emptySet(),
        val isSearching: Boolean = true,
    ) : ImportStage

    data class Importing(val done: Int, val total: Int) : ImportStage

    data class Finished(val report: ImportReport) : ImportStage
}

/**
 * The import in progress, for as long as the process lives. It is no screen's, because copying many
 * files takes a while and leaving the screen must not stop it.
 *
 * @param scope What the work belongs to, which outlives every screen.
 */
class ImportSession(
    private val scope: CoroutineScope,
    private val device: DeviceDocuments,
    private val importDocuments: ImportDocumentsUseCase,
    private val notifyUser: NotifyUserUseCase,
    private val analytics: AnalyticsHelper,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _stage = MutableStateFlow<ImportStage>(ImportStage.Choosing())
    val stage: StateFlow<ImportStage> = _stage.asStateFlow()

    private var job: Job? = null

    /** Looks for PDFs in [folder], for the user to choose among. */
    fun search(folder: String) {
        if (_stage.value is ImportStage.Importing) return
        val previous = job
        previous?.cancel()
        _stage.value = ImportStage.Selecting()
        job =
            scope.launch(dispatcher) {
                // What another search finds until it ends is not of this folder.
                previous?.join()
                changeSelection { ImportStage.Selecting() }
                try {
                    device.findIn(folder).collect { more ->
                        changeSelection { it.copy(found = it.found + more) }
                    }
                    changeSelection { it.copy(isSearching = false) }
                } catch (_: IOException) {
                    _stage.value = ImportStage.Choosing(isFolderUnreadable = true)
                }
            }
    }

    /** Stops looking, and keeps what was found. */
    fun stopSearching() {
        if (_stage.value !is ImportStage.Selecting) return
        job?.cancel()
        changeSelection { it.copy(isSearching = false) }
    }

    fun toggle(document: ContentRef) = changeSelection {
        it.copy(
            selected =
                if (document in it.selected) it.selected - document else it.selected + document
        )
    }

    /** Selects all that was found, or none of it. */
    fun selectAll(isSelected: Boolean) = changeSelection {
        it.copy(
            selected = if (isSelected) it.found.mapTo(HashSet()) { d -> d.location } else setOf()
        )
    }

    /** Imports what is selected. */
    fun importSelected(folderUuid: String?) {
        val selecting = _stage.value as? ImportStage.Selecting ?: return
        val files = selecting.found.filter { it.location in selecting.selected }
        if (files.isNotEmpty()) import(files.size, folderUuid) { files }
    }

    /** Imports the files the user picked one by one. */
    fun importFiles(files: List<ContentRef>, folderUuid: String?) {
        if (files.isNotEmpty()) {
            import(files.size, folderUuid) { files.map { device.describe(it) } }
        }
    }

    /** Stops the import. What was imported before it stays. */
    fun cancel() {
        if (_stage.value is ImportStage.Importing) job?.cancel()
    }

    /** Starts over, unless files are being imported. */
    fun close() {
        if (_stage.value is ImportStage.Importing) return
        job?.cancel()
        _stage.value = ImportStage.Choosing()
    }

    private fun import(
        total: Int,
        folderUuid: String?,
        describe: suspend () -> List<DeviceDocument>,
    ) {
        if (_stage.value is ImportStage.Importing) return
        job?.cancel()
        _stage.value = ImportStage.Importing(done = 0, total = total)
        var soFar = ImportReport()
        val importing =
            scope.launch(dispatcher) {
                val report =
                    importDocuments(describe(), folderUuid) {
                        soFar = it
                        _stage.value = ImportStage.Importing(done = it.handled, total = total)
                    }
                log(report, if (report.isWhole) "complete" else "incomplete")
                val isWatched = _stage.subscriptionCount.value > 0
                _stage.value = ImportStage.Finished(report)
                if (!isWatched) announce(report)
            }
        job = importing
        // It is still importing only when it was cancelled.
        importing.invokeOnCompletion {
            if (_stage.value !is ImportStage.Importing) return@invokeOnCompletion
            log(soFar, "cancelled")
            _stage.value =
                if (soFar.handled == 0) ImportStage.Choosing() else ImportStage.Finished(soFar)
        }
    }

    private fun changeSelection(change: (ImportStage.Selecting) -> ImportStage.Selecting) {
        _stage.update { if (it is ImportStage.Selecting) change(it) else it }
    }

    private fun announce(report: ImportReport) {
        if (report.isWhole) notifyUser(R.string.import_done, type = NotificationType.Success)
        else notifyUser(R.string.import_incomplete, type = NotificationType.Warning)
    }

    private fun log(report: ImportReport, status: String) =
        analytics.logEvent(
            AnalyticsEvent(
                AnalyticsEvent.Types.DOCUMENTS_IMPORTED,
                listOf(
                    AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.STATUS, status),
                    AnalyticsEvent.Param(
                        AnalyticsEvent.ParamKeys.DOCUMENT_COUNT,
                        "${report.imported}",
                    ),
                ),
            )
        )
}
