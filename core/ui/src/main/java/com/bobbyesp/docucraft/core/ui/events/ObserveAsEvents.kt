/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.ui.events

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.Flow

/**
 * Collects a [Flow] of one-off events from a ViewModel and runs [onEvent] for each of them.
 *
 * The collection is active only while the lifecycle is [Lifecycle.State.STARTED], and restarts when
 * the flow or any of [keys] change.
 */
@Suppress("ModifierRequired")
@Composable
fun <T> Flow<T>.CollectEventsEffect(vararg keys: Any?, onEvent: suspend (T) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val flow = this

    LaunchedEffect(flow, *keys) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect(onEvent) }
    }
}
