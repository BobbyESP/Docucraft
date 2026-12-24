/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.selection

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A list documents are selected in. */
sealed interface SelectionPlace {
    /** Home, whose documents may each be in a folder of its own. */
    data object Library : SelectionPlace

    /** @property uuid The folder, or `null` for the root of the library. */
    data class Folder(val uuid: String?) : SelectionPlace
}

/** @property uuids The documents selected, always one or more. */
data class Selection(val place: SelectionPlace, val uuids: Set<String>)

/**
 * The documents the user has selected, in one list at a time.
 *
 * It lives as long as the process. What acts on the selection is a destination of its own, and a
 * navigation key does not carry a list of documents.
 */
class DocumentSelection {

    private val _current = MutableStateFlow<Selection?>(null)

    /** `null` while nothing is selected. */
    val current: StateFlow<Selection?> = _current.asStateFlow()

    /** Selects or leaves out a document. Selecting in another list drops what this one had. */
    fun toggle(place: SelectionPlace, uuid: String) =
        change(place) {
            if (uuid in it) it - uuid else it + uuid
        }

    /** Selects all of [uuids] and nothing else. */
    fun select(place: SelectionPlace, uuids: Collection<String>) = change(place) { uuids.toSet() }

    /** Leaves out what is no longer among [shown], so nothing unseen is ever acted on. */
    fun retain(place: SelectionPlace, shown: Collection<String>) {
        if (_current.value?.place != place) return
        val stillShown = shown.toHashSet()
        change(place) { selected -> selected.filterTo(LinkedHashSet()) { it in stillShown } }
    }

    fun clear() {
        _current.value = null
    }

    /** Ends the selection if it is in [place]. */
    fun clear(place: SelectionPlace) {
        _current.update { it?.takeIf { selection -> selection.place != place } }
    }

    private fun change(place: SelectionPlace, change: (Set<String>) -> Set<String>) {
        _current.update { selection ->
            val uuids = change(selection?.takeIf { it.place == place }?.uuids.orEmpty())
            if (uuids.isEmpty()) selection?.takeIf { it.place != place }
            else Selection(place, uuids)
        }
    }
}
