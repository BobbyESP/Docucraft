/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.pdfviewer.navigation

import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.feature.pdfviewer.domain.model.ViewerDocumentRef
import kotlinx.serialization.Serializable

/**
 * A document another app handed over, shown by `PdfViewerActivity` as the root of its own back
 * stack. Known by location, because the catalogue registers it only once the viewer opens it.
 */
@Serializable data class ExternalPdfViewer(val uri: String, val displayName: String) : NavKey

/**
 * The details of a document open in a viewer, catalogued or external. A destination rather than a
 * sheet the viewer holds, so it survives rotation and process death and back closes it.
 */
@Serializable data class PdfDocumentDetails(val document: ViewerDocumentRef) : NavKey

/**
 * The question asked when a document being saved into the library is already in it, whether to save
 * a second copy. It names the document by its uuid in the catalogue, which a document handed over
 * by another app has by the time it can be saved.
 */
@Serializable data class SaveCopyToLibrary(val documentUuid: String) : NavKey

/**
 * *Go to page* for a document open in a viewer. A destination because it is a dialog the user can
 * open and leave; [currentPage] and [pageCount] travel with it, zero-based and total, so it needs
 * nothing from the viewer to show itself.
 */
@Serializable
data class GoToPage(val document: ViewerDocumentRef, val currentPage: Int, val pageCount: Int) :
    NavKey
