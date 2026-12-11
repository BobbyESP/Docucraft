/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain

import androidx.annotation.StringRes

/** Resolves string resources for code that holds no `Context`. */
interface StringProvider {
    fun get(@StringRes id: Int, vararg args: Any): String

    fun getError(throwable: Throwable): String

    fun getError(@StringRes id: Int, vararg args: Any, throwable: Throwable): String
}
