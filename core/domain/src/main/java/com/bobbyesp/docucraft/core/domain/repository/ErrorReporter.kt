/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.repository

/** Records a failure the app survived, with its cause, so that it can be diagnosed later. */
interface ErrorReporter {
    fun recordNonFatal(cause: Throwable)
}
