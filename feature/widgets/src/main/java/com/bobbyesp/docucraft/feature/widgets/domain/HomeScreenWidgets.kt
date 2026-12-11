/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.domain

/**
 * The home-screen widgets that show the library.
 *
 * A widget is a picture the launcher keeps, so it must be told when what it shows is stale.
 */
interface HomeScreenWidgets {

    /**
     * Redraws every widget that shows the library. It does nothing when none is placed and never
     * fails, because a widget that cannot be reached keeps what it showed.
     */
    fun refresh()
}
