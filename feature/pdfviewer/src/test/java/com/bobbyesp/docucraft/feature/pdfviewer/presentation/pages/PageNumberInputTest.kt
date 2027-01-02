/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.pdfviewer.presentation.pages

import androidx.compose.foundation.text.input.TextFieldState
import org.junit.Assert.assertEquals
import org.junit.Test

class PageNumberInputTest {

    @Test
    fun `only digits are kept`() {
        assertEquals("12", typed("a1-2."))
    }

    @Test
    fun `no more than six digits are kept`() {
        assertEquals("123456", typed("1234567"))
    }

    private fun typed(text: String): String {
        val field = TextFieldState()
        field.edit {
            append(text)
            with(PageNumberInput) { transformInput() }
        }
        return field.text.toString()
    }
}
