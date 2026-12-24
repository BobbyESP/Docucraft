/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.selection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentSelectionTest {

    private val selection = DocumentSelection()
    private val folder = SelectionPlace.Folder("a")

    private val uuids
        get() = selection.current.value?.uuids

    @Test
    fun `leaving out the last document ends the selection`() {
        selection.toggle(SelectionPlace.Library, "one")
        selection.toggle(SelectionPlace.Library, "two")
        selection.toggle(SelectionPlace.Library, "one")
        assertEquals(setOf("two"), uuids)

        selection.toggle(SelectionPlace.Library, "two")
        assertNull(selection.current.value)
    }

    @Test
    fun `selecting in another list drops what the first one had`() {
        selection.select(SelectionPlace.Library, listOf("one", "two"))

        selection.toggle(folder, "three")

        assertEquals(Selection(folder, setOf("three")), selection.current.value)
    }

    @Test
    fun `a document that leaves the list leaves the selection`() {
        selection.select(folder, listOf("one", "two"))

        selection.retain(folder, listOf("two", "three"))
        assertEquals(setOf("two"), uuids)

        selection.retain(folder, emptyList())
        assertNull(selection.current.value)
    }

    @Test
    fun `a list neither narrows nor ends the selection of another`() {
        selection.select(folder, listOf("one"))

        selection.retain(SelectionPlace.Library, emptyList())
        selection.clear(SelectionPlace.Library)
        assertEquals(setOf("one"), uuids)

        selection.clear(folder)
        assertNull(selection.current.value)
    }
}
