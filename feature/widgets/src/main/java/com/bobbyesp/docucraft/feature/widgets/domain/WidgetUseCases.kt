/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.domain

import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.repository.DocumentActivityRepository
import com.bobbyesp.docucraft.library.domain.usecase.RegisterLinkedDocumentUseCase
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The library's own documents used last, most recent first, for a widget to list.
 *
 * It leaves out two kinds that Recents shows. A document of another app is left out because the
 * home screen is read by anyone holding the phone. One whose file was missing is left out because a
 * row has no room to say why it would not open.
 */
class ObserveWidgetDocumentsUseCase(private val activity: DocumentActivityRepository) {

    operator fun invoke(limit: Int): Flow<List<WidgetDocument>> =
        activity
            // Recents is cut before it arrives, so enough is asked for that the documents of
            // other apps in it cannot take the library's places.
            .observeRecents(limit + RegisterLinkedDocumentUseCase.MAX_LINKED_DOCUMENTS)
            .map { recents ->
                recents
                    .filter { it.isReachable }
                    .mapNotNull { recent ->
                        (recent.document as? Document.Managed)?.let { document ->
                            WidgetDocument(
                                uuid = document.uuid,
                                name = document.name,
                                pageCount = document.pageCount,
                                lastUsedAtEpochMillis =
                                    recent.lastOpenedAtEpochMillis ?: document.createdAtEpochMillis,
                                thumbnail = document.thumbnail,
                            )
                        }
                    }
                    .take(limit)
            }
            .distinctUntilChanged()
}

/**
 * Keeps the home-screen widgets current while collected, which is the process's life.
 *
 * It waits for changes to settle because they come in bursts, such as a scan writing the document,
 * then its page count, then its title, and each refresh redraws every widget.
 */
class KeepWidgetsCurrentUseCase(
    private val observeWidgetDocuments: ObserveWidgetDocumentsUseCase,
    private val widgets: HomeScreenWidgets,
) {

    @OptIn(FlowPreview::class)
    suspend operator fun invoke(limit: Int = WIDGET_DOCUMENTS, settle: Duration = SETTLE) {
        // The first answer counts too, because the process may have ended between a change and
        // telling the widgets, and this is where they catch up.
        observeWidgetDocuments(limit).debounce(settle).collect { widgets.refresh() }
    }

    companion object {
        // As many as the tallest widget can show without much scrolling.
        const val WIDGET_DOCUMENTS = 10

        private val SETTLE = 750.milliseconds
    }
}
