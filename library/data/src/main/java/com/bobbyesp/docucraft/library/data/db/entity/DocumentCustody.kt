/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db.entity

/**
 * Who keeps a document's file, which tells the two kinds of row in `documents` apart. It changes
 * once at most, when saving a linked document into the library makes it managed.
 */
enum class DocumentCustody {
    /** The file is in the app's own storage, and the app answers for it. */
    MANAGED,

    /** The file belongs to another app; only a reference to it is kept. */
    LINKED,
}
