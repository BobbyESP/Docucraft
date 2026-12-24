/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

private const val BUFFER_SIZE = 64 * 1024

/**
 * The most a JSON entry can take. A library of tens of thousands of documents is well under it, and
 * without it a small archive could unpack into more than the memory there is.
 */
private const val MAX_TEXT_BYTES = 32 * 1024 * 1024

/** @throws IOException if the entry is longer than any the app writes. */
internal fun BackupEntry.readText(): String {
    val bytes = ByteArrayOutputStream()
    LimitedInputStream(content, MAX_TEXT_BYTES.toLong()).copyTo(bytes, BUFFER_SIZE)
    return bytes.toString(Charsets.UTF_8.name())
}

/** The hash of what is left to read, in hexadecimal. */
internal fun InputStream.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(BUFFER_SIZE)
    while (true) {
        val read = read(buffer)
        if (read == -1) break
        digest.update(buffer, 0, read)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** Reads [source] and fails once it gives more than [limit] bytes. It does not close it. */
internal class LimitedInputStream(source: InputStream, private val limit: Long) :
    FilterInputStream(source) {
    private var count = 0L

    override fun read(): Int = super.read().also { if (it != -1) count(1) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { if (it > 0) count(it) }

    override fun close() = Unit

    private fun count(bytes: Int) {
        count += bytes
        if (count > limit) throw IOException("More than the $limit bytes expected")
    }
}
