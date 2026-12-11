/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.ui.events

/**
 * Content that is taken once, so that several observers do not act on the same one-off event.
 *
 * [getContentIfNotHandled] returns the content the first time and `null` afterwards, and
 * [peekContent] reads it without marking the event as handled.
 */
open class Event<out T>(private val content: T) {
    private var hasBeenHandled = false

    fun getContentIfNotHandled(): T? {
        return if (hasBeenHandled) null
        else {
            hasBeenHandled = true
            content
        }
    }

    fun peekContent(): T = content
}
