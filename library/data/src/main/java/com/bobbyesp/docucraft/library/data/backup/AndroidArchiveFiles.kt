/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toFile
import androidx.core.net.toUri
import com.bobbyesp.scanner.ContentRef
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/**
 * Archives where the user said, through the `ContentResolver`, and documents where the app does.
 */
class AndroidArchiveFiles(private val context: Context) : ArchiveFiles {

    private val resolver: ContentResolver = context.contentResolver

    override fun openToWrite(archive: ContentRef): OutputStream {
        val uri = archive.value.toUri()
        return try {
            resolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            // Some providers know no other mode than this. What is being written is a new file.
            resolver.openOutputStream(uri, "w")
        } ?: throw FileNotFoundException("The provider of the archive gave nothing to write to")
    }

    override fun openToRead(archive: ContentRef): InputStream =
        resolver.openInputStream(archive.value.toUri())
            ?: throw FileNotFoundException("The provider of the archive gave nothing to read")

    override fun delete(archive: ContentRef) {
        val uri: Uri = archive.value.toUri()
        if (uri.scheme == ContentResolver.SCHEME_FILE) uri.toFile().delete()
        else DocumentsContract.deleteDocument(resolver, uri)
    }

    override fun documentAt(filePath: String): File = File(context.filesDir, filePath)
}
