/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.navigation

import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.keys.DeleteDocument
import com.bobbyesp.docucraft.core.navigation.keys.DocumentActions
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.core.navigation.keys.Settings
import com.bobbyesp.docucraft.feature.home.navigation.Home
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which document the list marks as selected, read off the back stack.
 *
 * The open document is not the top of the stack, since an overlay sits above the layout without
 * replacing it, so a sheet or a dialog leaves the viewer on screen underneath.
 */
class OpenDocumentHighlightTest {

    @Test
    fun `nothing is selected with no document open`() {
        assertNull(stack(Home).openDocumentId())
    }

    @Test
    fun `an open document is selected`() {
        assertEquals("doc-1", stack(Home, document).openDocumentId())
    }

    // The sheet is about that document, so the document stays highlighted.
    @Test
    fun `an overlay over the viewer does not clear the selection`() {
        val backStack = stack(Home, document, DocumentActions(documentUuid = "doc-1"))

        assertEquals("doc-1", backStack.openDocumentId())
    }

    @Test
    fun `an overlay stacked on another overlay does not clear it either`() {
        val backStack =
            stack(
                Home,
                document,
                DocumentActions(documentUuid = "doc-1"),
                DeleteDocument(documentUuid = "doc-1"),
            )

        assertEquals("doc-1", backStack.openDocumentId())
    }

    // Settings takes the list off screen, so the highlight goes unseen, and it must be right again
    // when the list animates back in.
    @Test
    fun `a destination that replaces the layout leaves the selection standing`() {
        assertEquals("doc-1", stack(Home, document, Settings).openDocumentId())
    }

    @Test
    fun `the most recently opened document wins`() {
        val backStack = stack(Home, document, PdfViewer(documentUuid = "doc-2"))

        assertEquals("doc-2", backStack.openDocumentId())
    }

    @Test
    fun `acting on a document without opening it selects nothing`() {
        assertNull(stack(Home, DocumentActions(documentUuid = "doc-1")).openDocumentId())
    }

    private fun stack(vararg keys: NavKey): List<NavKey> = keys.toList()

    private companion object {
        val document = PdfViewer(documentUuid = "doc-1")
    }
}
