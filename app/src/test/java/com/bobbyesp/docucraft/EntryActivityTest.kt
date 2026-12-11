/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft

import com.bobbyesp.docucraft.feature.widgets.presentation.ENTRY_ACTIVITY
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryActivityTest {

    // The widgets open MainActivity by name, so a moved class leaves a press on a widget with
    // nothing to open.
    @Test
    fun `the entry the widgets name is MainActivity`() {
        assertEquals(MainActivity::class.java.name, ENTRY_ACTIVITY)
    }
}
