/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Carries "start a scan" from entry points outside the UI, such as the widget's intent.
 *
 * It is a standing request, not a one-shot signal, because two parts of the app act on it and
 * either may start listening late. The shell puts the catalogue on screen and the catalogue runs
 * the scan, each taking its own half. Sharing one half would let the catalogue, which listens
 * anywhere in the back stack, take it before the shell had brought the catalogue forward. See
 * docs/navigation.md.
 */
class ScanRequestBus {

    private val pending = MutableStateFlow(false)
    private val catalogueWanted = MutableStateFlow(false)

    val isPending: StateFlow<Boolean> = pending.asStateFlow()

    val isCatalogueWanted: StateFlow<Boolean> = catalogueWanted.asStateFlow()

    fun request() {
        catalogueWanted.value = true
        pending.value = true
    }

    /** Takes the request and returns false when there is none, so racing observers act once. */
    fun take(): Boolean = pending.getAndUpdate { false }

    /** Takes the shell's half, which is true once per request. */
    fun takeCatalogueWanted(): Boolean = catalogueWanted.getAndUpdate { false }
}
