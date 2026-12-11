/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.storage

import com.bobbyesp.docucraft.library.domain.model.DocumentThumbnail
import com.bobbyesp.scanner.ContentRef

/**
 * The previews of the documents. A cache, so anything in it can be thrown away and drawn again and
 * a missing one is never an error.
 */
interface DocumentThumbnails {

    /**
     * Where the preview [thumbnail] names is, drawing it first if it is not there yet.
     *
     * @return `null` when it cannot be drawn because the document or its file is gone, or the file
     *   cannot be rendered.
     */
    suspend fun get(thumbnail: DocumentThumbnail): ContentRef?

    /**
     * Forgets the previews of every document that is not one of [documentUuids], and whatever other
     * versions of the app left where previews are kept.
     */
    suspend fun retainOnly(documentUuids: Set<String>)

    /** Forgets every preview of the document [documentUuid], whichever version. */
    suspend fun discard(documentUuid: String)
}
