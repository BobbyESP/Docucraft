/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.pdfviewer.domain.model

import kotlinx.serialization.Serializable

/**
 * Which document the viewer is showing, by identity only.
 *
 * A catalogued document is followed by its uuid, so a rename or a deletion reaches the open viewer.
 * An external one was handed over by another app and is known by where it is. The catalogue notes
 * it as it opens, but the viewer keeps showing what it was handed.
 */
@Serializable
sealed interface ViewerDocumentRef {

    @Serializable data class Catalogued(val uuid: String) : ViewerDocumentRef

    /**
     * @property uri The `content://` (rarely `file://`) location the other app granted.
     * @property displayName What the providing app calls it; the file name, usually.
     */
    @Serializable data class External(val uri: String, val displayName: String) : ViewerDocumentRef
}
