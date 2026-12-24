/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.selection

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper

/** What was done to several documents at once. The values are recorded, so none is renamed. */
enum class SelectionAction(val value: String) {
    MOVED("moved"),
    TAGGED("tagged"),
    UNTAGGED("untagged"),
    FAVORITED("favorited"),
    UNFAVORITED("unfavorited"),
    SHARED("shared"),
    DELETED("deleted"),
}

fun AnalyticsHelper.logSelectionUsed(action: SelectionAction, documentCount: Int) =
    logEvent(
        AnalyticsEvent(
            AnalyticsEvent.Types.SELECTION_USED,
            listOf(
                AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.STATUS, action.value),
                AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.DOCUMENT_COUNT, "$documentCount"),
            ),
        )
    )
