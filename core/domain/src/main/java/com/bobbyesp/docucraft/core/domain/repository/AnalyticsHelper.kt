/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.repository

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent

/** Reports what the user does in the app to the analytics backend. */
interface AnalyticsHelper {
    fun logEvent(event: AnalyticsEvent)
}

fun AnalyticsHelper.logScreenView(screenName: String) {
    logEvent(
        AnalyticsEvent(
            type = AnalyticsEvent.Types.SCREEN_VIEW,
            extras = listOf(AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.SCREEN_NAME, screenName)),
        )
    )
}
