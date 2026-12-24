/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Carries "start a scan" from entry points outside the UI, such as the widget's intent.
 *
 * It is a standing request, not a one-shot signal, because two parts of the shell act on it and
 * either may start listening late. One puts the catalogue on screen and the other runs the scan,
 * each taking its own half, since with one between them the first to look would leave the other
 * without it. See docs/navigation.md.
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
