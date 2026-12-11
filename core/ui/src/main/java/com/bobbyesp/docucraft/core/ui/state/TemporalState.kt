/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.ui.state

/**
 * Whether a value of type [T] is present at this moment, as a ViewModel holds it while data loads
 * or changes.
 *
 * [NotPresent] covers a value not loaded yet, cleared or nonexistent. Naming the two cases keeps a
 * `null` from standing for both.
 */
sealed interface TemporalState<out T> {
    object NotPresent : TemporalState<Nothing>

    data class Present<out T>(val value: T) : TemporalState<T>
}
