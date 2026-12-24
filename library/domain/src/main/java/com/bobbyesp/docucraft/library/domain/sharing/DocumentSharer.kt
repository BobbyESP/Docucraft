/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.sharing

import com.bobbyesp.scanner.ContentRef

/** Hands documents to whatever the user picks to receive them. */
interface DocumentSharer {
    fun share(document: ContentRef)

    fun shareAll(documents: List<ContentRef>)
}
