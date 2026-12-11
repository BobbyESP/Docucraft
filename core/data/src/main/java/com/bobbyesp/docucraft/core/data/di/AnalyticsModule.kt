/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.data.di

import com.bobbyesp.docucraft.core.data.remote.analytics.CrashlyticsErrorReporter
import com.bobbyesp.docucraft.core.data.remote.analytics.FirebaseAnalyticsHelperImpl
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.repository.ErrorReporter
import com.google.firebase.Firebase
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.crashlytics.crashlytics
import org.koin.dsl.module

val analyticsModule = module {
    single<FirebaseAnalytics> { Firebase.analytics }
    single<AnalyticsHelper> { FirebaseAnalyticsHelperImpl(firebaseAnalytics = get()) }
    single<FirebaseCrashlytics> { Firebase.crashlytics }
    single<ErrorReporter> { CrashlyticsErrorReporter(crashlytics = get()) }
}
