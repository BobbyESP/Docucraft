/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.docscanner.data.indexing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bobbyesp.docucraft.library.domain.usecase.IndexDocumentTextUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Reads the text of one document by running [IndexDocumentTextUseCase] under WorkManager.
 *
 * Every run succeeds whatever the document turned out to be, because what is left to read is found
 * again from the pages when the app starts, which does not depend on what WorkManager remembers.
 *
 * WorkManager stores this class's name with every queued run and fails a run it cannot find by it,
 * so the class keeps its name and package.
 */
class IndexDocumentWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters), KoinComponent {

    private val indexDocumentText: IndexDocumentTextUseCase by inject()

    override suspend fun doWork(): Result {
        val documentUuid = inputData.getString(KEY_DOCUMENT_UUID) ?: return Result.success()
        indexDocumentText(documentUuid)
        return Result.success()
    }

    internal companion object {
        const val KEY_DOCUMENT_UUID = "document_uuid"
    }
}
