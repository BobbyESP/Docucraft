/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.data.remote.analytics

import com.bobbyesp.docucraft.core.domain.repository.ErrorReporter
import com.google.firebase.crashlytics.FirebaseCrashlytics

class CrashlyticsErrorReporter(private val crashlytics: FirebaseCrashlytics) : ErrorReporter {
    override fun recordNonFatal(cause: Throwable) {
        crashlytics.recordException(cause)
    }
}
