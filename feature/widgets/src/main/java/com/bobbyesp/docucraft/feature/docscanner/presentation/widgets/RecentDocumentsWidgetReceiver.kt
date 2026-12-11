/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.docscanner.presentation.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.bobbyesp.docucraft.feature.widgets.presentation.RecentDocumentsWidgetRenderer
import com.bobbyesp.docucraft.feature.widgets.presentation.placedWidgets
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named

/**
 * The home-screen widget that lists the documents used last.
 *
 * The system asks it to draw when a widget is placed or resized, and the app does when the library
 * changes. [RecentDocumentsWidgetRenderer] draws it off the main thread while the system waits. See
 * docs/widgets.md.
 */
class RecentDocumentsWidgetReceiver : AppWidgetProvider(), KoinComponent {

    private val renderer: RecentDocumentsWidgetRenderer by inject()
    private val scope: CoroutineScope by inject(named("AppMainSupervisedScope"))

    override fun onReceive(context: Context, intent: Intent) {
        // The rows are written in the app's language when drawn, so a language change redraws them.
        if (intent.action == Intent.ACTION_LOCALE_CHANGED) {
            placedWidgets(context)?.let { (_, ids) -> render(ids) }
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        render(appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        render(intArrayOf(appWidgetId))
    }

    private fun render(appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return

        // A receiver is done when it returns and its process may go with it, so this asks the
        // system to wait. It gives a few seconds, so the drawing gives up before they end.
        val pending: PendingResult? = goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(RENDER_BUDGET_MILLIS.milliseconds) {
                    renderer.render(appWidgetIds)
                } ?: Log.w(TAG, "The widget was not drawn in time and keeps what it showed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // An exception out of here ends the process, so the widget keeps what it showed.
                Log.w(TAG, "The recent documents widget could not be drawn", e)
            } finally {
                pending?.finish()
            }
        }
    }

    private companion object {
        const val TAG = "RecentDocumentsWidget"
        const val RENDER_BUDGET_MILLIS = 8_000L
    }
}
