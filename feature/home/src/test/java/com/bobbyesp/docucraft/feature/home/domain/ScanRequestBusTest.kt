/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// A scan asked for from outside the UI must reach the catalogue exactly once, whatever the user
// was looking at. A one-shot channel reaches only its first reader and fires late and unasked.

class ScanRequestBusTest {

    @Test
    fun `nothing is pending to begin with`() {
        assertFalse(ScanRequestBus().isPending.value)
    }

    @Test
    fun `a request stands until somebody takes it`() {
        val bus = ScanRequestBus()

        bus.request()

        assertTrue("A request nobody has taken is still pending", bus.isPending.value)
        assertTrue(bus.take())
    }

    @Test
    fun `taking a request clears it`() {
        val bus = ScanRequestBus()
        bus.request()

        bus.take()

        assertFalse(bus.isPending.value)
    }

    // The shell and the catalogue both observe the bus, so losing the race must be visible.
    @Test
    fun `only one caller can take a request`() {
        val bus = ScanRequestBus()
        bus.request()

        assertTrue(bus.take())
        assertFalse("The second taker must be told there was nothing left", bus.take())
    }

    @Test
    fun `taking when nothing was asked for does nothing`() {
        assertFalse(ScanRequestBus().take())
    }

    @Test
    fun `asking twice before anyone takes it is one request`() {
        val bus = ScanRequestBus()

        bus.request()
        bus.request()

        assertTrue(bus.take())
        assertFalse(bus.take())
    }

    // The catalogue listens anywhere in the back stack and so takes the scan first, but the shell
    // must still learn that the catalogue is wanted on screen.
    @Test
    fun `taking the scan leaves the catalogue still wanted`() {
        val bus = ScanRequestBus()
        bus.request()

        bus.take()

        assertTrue(bus.isCatalogueWanted.value)
        assertTrue(bus.takeCatalogueWanted())
    }

    @Test
    fun `the catalogue is brought forward once for each request`() {
        val bus = ScanRequestBus()
        bus.request()

        assertTrue(bus.takeCatalogueWanted())
        assertFalse(bus.takeCatalogueWanted())
        assertTrue("Bringing the catalogue forward is not running the scan", bus.isPending.value)
    }
}
