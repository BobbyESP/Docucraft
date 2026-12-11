/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.content

import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.repository.DocumentsRepository
import com.bobbyesp.docucraft.library.domain.repository.PagesRepository
import com.bobbyesp.documentcontent.ContentOrigin
import com.bobbyesp.documentcontent.DocumentSource
import com.bobbyesp.documentcontent.PageContentProvider
import com.bobbyesp.documentcontent.PageContentResult
import com.bobbyesp.documentcontent.PageContentSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Recognized text for the viewer, as far as the user asked for it.
 *
 * Text recognition is the user's choice per document, so the viewer does not recognize whatever
 * page is on screen. It shows what was already recognized and stored, and recognizes a page itself
 * only when the document has recognition on and the background reading has not reached the page.
 *
 * A document that is not in the library, another app's or one in the bin, has no recognized text,
 * so every page answers [PageContentResult.Unsupported] and the document's own answer stands.
 *
 * @param recognition The engine, for the pages that have not been stored yet.
 */
class CatalogueRecognizedTextProvider(
    private val documents: DocumentsRepository,
    private val pages: PagesRepository,
    private val recognition: PageContentProvider,
) : PageContentProvider {

    override val origin: ContentOrigin = ContentOrigin.RECOGNIZED

    override suspend fun open(document: DocumentSource): PageContentSession {
        // Matches by location because that is all a viewer says of the document it shows.
        val managed =
            runCatching {
                documents.observeDocuments().first().firstOrNull {
                    it.location.value == document.value
                }
            }
                .getOrNull() ?: return NoRecognizedText
        return CatalogueSession(managed, document)
    }

    private inner class CatalogueSession(
        private val document: Document.Managed,
        private val source: DocumentSource,
    ) : PageContentSession {
        private val opening = Mutex()
        @Volatile private var live: PageContentSession? = null
        @Volatile private var closed = false

        override suspend fun page(index: Int): PageContentResult {
            pages.recognizedText(document.uuid, index)?.let { stored ->
                return PageContentResult.Available(text = stored, links = emptyList())
            }
            if (!document.ocrEnabled) return PageContentResult.Unsupported
            return live().page(index)
        }

        private suspend fun live(): PageContentSession =
            live
                ?: opening.withLock {
                    live
                        ?: recognition.open(source).also { session ->
                            live = session
                            // close() may have run while this opened, and then nobody else closes
                            // the session.
                            if (closed) session.close()
                        }
                }

        override fun close() {
            closed = true
            live?.close()
        }
    }
}

private object NoRecognizedText : PageContentSession {
    override suspend fun page(index: Int): PageContentResult = PageContentResult.Unsupported

    override fun close() = Unit
}
