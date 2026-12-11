/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.repository

import com.bobbyesp.docucraft.core.domain.notifications.InAppNotification

/** Shows and dismisses the messages the app draws over its own screens. */
interface InAppNotificationsService {
    fun show(notification: InAppNotification)

    fun dismiss(id: String)

    fun dismissAll()
}
