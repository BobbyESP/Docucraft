/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import com.bobbyesp.docucraft.library.domain.backup.BackupArchive
import com.bobbyesp.docucraft.library.domain.backup.BackupEntry
import com.bobbyesp.docucraft.library.domain.backup.BackupWriter
import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.scanner.ContentRef
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Opens the files an archive is made of. Apart from the archive so that it runs without Android.
 */
interface ArchiveFiles {
    /** Empties [archive] and writes it from the start. */
    fun openToWrite(archive: ContentRef): OutputStream

    fun openToRead(archive: ContentRef): InputStream

    fun delete(archive: ContentRef)

    /** The file of the documents' storage at [filePath], whether or not it is there. */
    fun documentAt(filePath: String): File
}

/**
 * Backups as ZIP files, which any system can open.
 *
 * They are written and read from start to end, never by position, because the place the user picks
 * is another app's and may only offer a stream. A PDF is stored as it is, since it is compressed
 * inside already.
 */
class ZipBackupArchive(private val files: ArchiveFiles) : BackupArchive {

    override suspend fun write(destination: ContentRef, content: suspend BackupWriter.() -> Unit) =
        withContext(Dispatchers.IO) {
            ZipOutputStream(files.openToWrite(destination).buffered(BUFFER_SIZE)).use { zip ->
                Writer(zip).content()
            }
        }

    override suspend fun read(source: ContentRef, onEntry: suspend (BackupEntry) -> Boolean) =
        withContext(Dispatchers.IO) {
            ZipInputStream(files.openToRead(source).buffered(BUFFER_SIZE)).use { zip ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (!onEntry(Entry(entry.name, zip))) break
                }
            }
        }

    override suspend fun delete(archive: ContentRef) =
        withContext(Dispatchers.IO) { files.delete(archive) }

    /** The stream of a [ZipInputStream] ends at the end of the entry it is on. */
    private class Entry(override val name: String, override val content: InputStream) : BackupEntry

    private inner class Writer(private val zip: ZipOutputStream) : BackupWriter {

        override suspend fun text(name: String, content: String) {
            currentCoroutineContext().ensureActive()
            entry(name, Deflater.DEFAULT_COMPRESSION) { zip.write(content.toByteArray()) }
        }

        override suspend fun file(name: String, filePath: String): MeasuredFile? {
            val file = files.documentAt(filePath)
            if (!file.isFile) return null
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            file.inputStream().use { input ->
                entry(name, Deflater.NO_COMPRESSION) {
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val length = input.read(buffer)
                        if (length == -1) break
                        zip.write(buffer, 0, length)
                        digest.update(buffer, 0, length)
                        size += length
                    }
                }
            }
            return MeasuredFile(size, digest.digest().joinToString("") { "%02x".format(it) })
        }

        // Stored entries would need their size and checksum before their content, so a PDF is a
        // deflated entry at level 0, which costs five bytes for every 64 KB.
        private inline fun entry(name: String, level: Int, write: () -> Unit) {
            zip.setLevel(level)
            zip.putNextEntry(ZipEntry(name))
            write()
            zip.closeEntry()
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
