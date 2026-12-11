/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.pdfviewer.domain.actions

import com.bobbyesp.scanner.ContentRef

/** Opens a document in another app of the user's choosing. */
fun interface DocumentOpener {
    fun openWith(document: ContentRef)
}

/** Hands a document to the system print framework. */
fun interface DocumentPrinter {
    fun print(document: ContentRef, jobName: String)
}

/**
 * Whether [this] can be handed to another app, which only a `content://` location can.
 *
 * A `file://` document opened from outside is never re-exposed through the app's own provider,
 * because that would hand out an arbitrary path on a stranger's behalf.
 */
fun ContentRef.canBeHandedOff(): Boolean = value.startsWith(CONTENT_SCHEME)

private const val CONTENT_SCHEME = "content://"
