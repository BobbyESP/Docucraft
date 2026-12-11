/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.presentation

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.feature.widgets.R
import com.bobbyesp.docucraft.feature.widgets.domain.WidgetDocument

/**
 * The views the recent-documents widget sends the launcher for the documents it has room for.
 *
 * It is apart from [RecentDocumentsWidgetRenderer] so a test can inflate it as a launcher would
 * from a plain list of documents.
 */
internal class RecentDocumentsWidgetViews(private val context: Context) {

    /** @param previews the first page of each document that has one ready, by its uuid */
    fun of(documents: List<WidgetDocument>, previews: Map<String, Bitmap>): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_recents).apply {
            // Set from here because the launcher reads a layout's strings in the system language
            // and the rows are written in the app's.
            setTextViewText(
                R.id.widget_recents_title,
                context.getString(DesignsystemR.string.recents),
            )
            setTextViewText(
                R.id.widget_recents_empty,
                context.getString(R.string.widget_recents_empty),
            )
            setContentDescription(
                R.id.widget_recents_search,
                context.getString(DesignsystemR.string.search_documents),
            )
            setContentDescription(
                R.id.widget_recents_scan,
                context.getString(R.string.widget_scan_title),
            )

            setOnClickPendingIntent(R.id.widget_recents_title, WidgetIntents.openApp(context))
            setOnClickPendingIntent(R.id.widget_recents_search, WidgetIntents.search(context))
            setOnClickPendingIntent(R.id.widget_recents_scan, WidgetIntents.scan(context))

            val empty = documents.isEmpty()
            setViewVisibility(R.id.widget_recents_empty, if (empty) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widget_recents_rows, if (empty) View.GONE else View.VISIBLE)

            // The launcher applies these views over the ones it already has, so the previous rows
            // are removed before the new ones are added.
            removeAllViews(R.id.widget_recents_rows)
            documents.forEach { document ->
                addView(R.id.widget_recents_rows, row(document, previews[document.uuid]))
            }
        }

    private fun row(document: WidgetDocument, preview: Bitmap?): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_recents_row).apply {
            setTextViewText(R.id.widget_row_title, document.name)
            setTextViewText(R.id.widget_row_subtitle, subtitleOf(document))
            if (preview != null) setImageViewBitmap(R.id.widget_row_thumbnail, preview)
            setOnClickPendingIntent(
                R.id.widget_row,
                WidgetIntents.openDocument(context, document.uuid),
            )
        }

    /**
     * The document's length and the day it was last used. It is a date, not "2 hours ago", because
     * the widget is drawn only when the library changes and relative words would go stale.
     */
    private fun subtitleOf(document: WidgetDocument): String {
        val date =
            DateUtils.formatDateTime(
                context,
                document.lastUsedAtEpochMillis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
            )
        val pages =
            document.pageCount?.let {
                context.resources.getQuantityString(DesignsystemR.plurals.doc_n_pages, it, it)
            }
        return listOfNotNull(pages, date).joinToString(SEPARATOR)
    }

    private companion object {
        const val SEPARATOR = " · "
    }
}
