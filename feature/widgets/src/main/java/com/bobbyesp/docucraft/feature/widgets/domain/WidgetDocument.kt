/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.domain

import com.bobbyesp.docucraft.library.domain.model.DocumentThumbnail

/**
 * A document as a widget lists it, holding only what a row shows so that the widget is redrawn only
 * when one of these changes.
 *
 * @property lastUsedAtEpochMillis when it was last opened, or saved if it never was
 * @property pageCount `null` while its pages have not been counted
 */
data class WidgetDocument(
    val uuid: String,
    val name: String,
    val pageCount: Int?,
    val lastUsedAtEpochMillis: Long,
    val thumbnail: DocumentThumbnail,
)
