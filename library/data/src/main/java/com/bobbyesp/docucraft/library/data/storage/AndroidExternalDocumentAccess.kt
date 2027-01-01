/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.bobbyesp.docucraft.library.domain.storage.ExternalDocumentAccess
import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.scanner.ContentRef
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Other apps' files through the `ContentResolver`, and their permissions through its grants. */
class AndroidExternalDocumentAccess(context: Context) : ExternalDocumentAccess {

    private val resolver = context.applicationContext.contentResolver

    override fun keep(document: ContentRef): Boolean {
        val uri = document.value.toUri()
        // A file path is not lent, so there is nothing to keep.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false

        // A provider that does not offer it says so by throwing.
        val _ = runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Asks for the grant rather than assuming it from the call above, since what counts is
        // whether it is held.
        return resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
    }

    override fun release(document: ContentRef) {
        val _ = runCatching {
            resolver.releasePersistableUriPermission(
                document.value.toUri(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    override suspend fun measure(document: ContentRef): MeasuredFile? =
        withContext(Dispatchers.IO) {
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                val input =
                    resolver.openInputStream(document.value.toUri()) ?: return@runCatching null
                input.use { stream ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read == -1) break
                        digest.update(buffer, 0, read)
                        size += read
                    }
                }
                MeasuredFile(size, digest.digest().joinToString("") { "%02x".format(it) })
            }
                .getOrNull()
        }

    private companion object {
        const val BUFFER_SIZE = 8192
    }
}
