/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.widgets.presentation

// What `MainActivity` can be asked from outside the app's screens. The Activity is exported, so
// any app can send these, and the only thing they carry is a uuid looked up in the catalogue.

/**
 * The class name of `MainActivity`, named because the widgets do not depend on the app module.
 * Launchers and placed widgets know it by this name, so it is never renamed. `EntryActivityTest`
 * checks that the two agree.
 */
const val ENTRY_ACTIVITY = "com.bobbyesp.docucraft.MainActivity"

const val ACTION_SCAN_DOCUMENT = "com.bobbyesp.docucraft.ACTION_SCAN_DOCUMENT"

/** Opens the document named by [EXTRA_DOCUMENT_UUID]. */
const val ACTION_OPEN_DOCUMENT = "com.bobbyesp.docucraft.ACTION_OPEN_DOCUMENT"

const val ACTION_SEARCH_DOCUMENTS = "com.bobbyesp.docucraft.ACTION_SEARCH_DOCUMENTS"

const val EXTRA_DOCUMENT_UUID = "com.bobbyesp.docucraft.extra.DOCUMENT_UUID"
