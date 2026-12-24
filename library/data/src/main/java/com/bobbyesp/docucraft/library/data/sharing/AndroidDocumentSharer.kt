/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.sharing

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.bobbyesp.docucraft.library.domain.sharing.DocumentSharer
import com.bobbyesp.scanner.ContentRef

/** Shares through the system chooser. */
class AndroidDocumentSharer(private val context: Context) : DocumentSharer {

    override fun share(document: ContentRef) {
        val uri = document.value.toUri()
        choose(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri), listOf(uri))
    }

    override fun shareAll(documents: List<ContentRef>) {
        val uris = documents.mapTo(ArrayList()) { it.value.toUri() }
        choose(
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris),
            uris,
        )
    }

    private fun choose(send: Intent, uris: List<Uri>) {
        send.type = MIME_TYPE
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser is given access to what is in the clip only, and without it, it cannot ask
        // for
        // the documents' names and shows their uuids.
        send.clipData =
            ClipData(null, arrayOf(MIME_TYPE), ClipData.Item(uris.first())).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }

        context.startActivity(
            Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private companion object {
        const val MIME_TYPE = "application/pdf"
    }
}
