/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.model

/**
 * A PDF brought into the library whose file is already stored, about to enter the catalogue.
 *
 * @property originalName What the file was called, without extension.
 * @property filePath Where the file is, relative to the app's files directory.
 * @property contentHash SHA-256 of the file, in hexadecimal.
 * @property pageCount Pages in the document: at least one.
 * @property folderUuid The folder it goes in, or `null` for none.
 * @property recognizeText Whether the text of its pages is to be recognized where the PDF has none.
 */
data class NewImport(
    val uuid: String,
    val originalName: String,
    val filePath: String,
    val sizeBytes: Long,
    val contentHash: String,
    val pageCount: Int,
    val folderUuid: String? = null,
    val recognizeText: Boolean = false,
) {
    init {
        require(pageCount >= 1) { "A document has at least one page, not $pageCount" }
    }
}
