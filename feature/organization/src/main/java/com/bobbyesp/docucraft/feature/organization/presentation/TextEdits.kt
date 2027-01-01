/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop

/**
 * Calls [onEdited] each time the text of [field] changes, so what was said about the old text can
 * be taken back. The text the field starts with, or is restored with, is not a change.
 */
@Composable
internal fun OnTextEdited(field: TextFieldState, onEdited: () -> Unit) {
    val currentOnEdited by rememberUpdatedState(onEdited)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.drop(1).collect { currentOnEdited() }
    }
}
