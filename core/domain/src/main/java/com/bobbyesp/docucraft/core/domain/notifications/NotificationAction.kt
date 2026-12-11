/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.notifications

/** The button of an in-app notification, and what pressing it does. */
data class NotificationAction(
    val label: String,
    val dismissOnClick: Boolean = true,
    val onAction: () -> Unit,
)
