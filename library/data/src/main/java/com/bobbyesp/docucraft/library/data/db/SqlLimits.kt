/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db

/**
 * How many values one statement is given. SQLite takes 999 up to Android 11, and the rest of the
 * statement has parameters of its own.
 */
internal const val MaxValuesPerStatement = 900
