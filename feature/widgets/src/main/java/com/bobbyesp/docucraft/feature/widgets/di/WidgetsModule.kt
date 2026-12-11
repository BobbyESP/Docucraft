/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.di

import android.content.ComponentName
import com.bobbyesp.docucraft.feature.docscanner.presentation.widgets.RecentDocumentsWidgetReceiver
import com.bobbyesp.docucraft.feature.widgets.data.AppWidgetHomeScreenWidgets
import com.bobbyesp.docucraft.feature.widgets.domain.HomeScreenWidgets
import com.bobbyesp.docucraft.feature.widgets.domain.KeepWidgetsCurrentUseCase
import com.bobbyesp.docucraft.feature.widgets.domain.ObserveWidgetDocumentsUseCase
import com.bobbyesp.docucraft.feature.widgets.presentation.RecentDocumentsWidgetRenderer
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val widgetsModule = module {
    // Lists the widgets that show the library, which are redrawn when it changes.
    single<HomeScreenWidgets> {
        AppWidgetHomeScreenWidgets(
            context = androidContext(),
            libraryWidgets =
                listOf(ComponentName(androidContext(), RecentDocumentsWidgetReceiver::class.java)),
        )
    }
    factory {
        RecentDocumentsWidgetRenderer(
            context = androidContext(),
            observeWidgetDocuments = get(),
            thumbnails = get(),
            imageLoader = get(),
        )
    }
    factory { ObserveWidgetDocumentsUseCase(activity = get()) }
    factory { KeepWidgetsCurrentUseCase(observeWidgetDocuments = get(), widgets = get()) }
}
