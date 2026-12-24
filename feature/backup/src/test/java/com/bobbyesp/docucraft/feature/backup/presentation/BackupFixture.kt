/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.model.UserPreferences
import com.bobbyesp.docucraft.core.domain.notifications.InAppNotification
import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.repository.InAppNotificationsService
import com.bobbyesp.docucraft.core.domain.usecase.NotifyUserUseCase
import com.bobbyesp.docucraft.library.domain.backup.BackupLock
import com.bobbyesp.docucraft.library.domain.backup.CompareBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.CreateBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.DocumentSnapshot
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.ReadLibraryUseCase
import com.bobbyesp.docucraft.library.domain.backup.RestoreBackupUseCase
import com.bobbyesp.docucraft.library.domain.usecase.RestoreDocumentUseCase
import com.bobbyesp.docucraft.library.testing.FakeBackupArchive
import com.bobbyesp.docucraft.library.testing.FakeBackupCatalogue
import com.bobbyesp.docucraft.library.testing.FakeDocumentIndexQueue
import com.bobbyesp.docucraft.library.testing.FakeDocumentStorage
import com.bobbyesp.docucraft.library.testing.FakeDocumentsRepository
import com.bobbyesp.scanner.ContentRef
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/** A library with the session that backs it up and restores it, over the real use cases. */
internal class BackupFixture(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    val archive: FakeBackupArchive = FakeBackupArchive(FakeDocumentStorage()),
) {
    val storage = FakeDocumentStorage()
    val catalogue = FakeBackupCatalogue()
    val preferences = MutableStateFlow(UserPreferences())
    val events = mutableListOf<AnalyticsEvent>()
    val messages = mutableListOf<InAppNotification>()

    private val settings =
        mockk<SettingsRepository> {
            every { settings } returns preferences
            coEvery { replaceAll(any()) } answers { preferences.value = firstArg() }
        }
    val analytics =
        mockk<AnalyticsHelper>(relaxed = true) {
            every { logEvent(any()) } answers { events += firstArg<AnalyticsEvent>() }
        }
    private val notifications =
        mockk<InAppNotificationsService>(relaxed = true) {
            every { show(any()) } answers { messages += firstArg<InAppNotification>() }
        }
    private val readLibrary = ReadLibraryUseCase(catalogue, storage)

    val session =
        BackupSession(
            scope = scope,
            createBackup =
                CreateBackupUseCase(
                    readLibrary = readLibrary,
                    catalogue = catalogue,
                    archive = archive,
                    settings = settings,
                    lock = BackupLock(),
                    appVersion = "1.0",
                    now = { 1_000L },
                ),
            openBackup = OpenBackupUseCase(archive),
            compareBackup = CompareBackupUseCase(readLibrary),
            restoreBackup =
                RestoreBackupUseCase(
                    compare = CompareBackupUseCase(readLibrary),
                    catalogue = catalogue,
                    archive = archive,
                    storage = storage,
                    restoreFromBin =
                        RestoreDocumentUseCase(FakeDocumentsRepository(), FakeDocumentIndexQueue()),
                    indexQueue = FakeDocumentIndexQueue(),
                    settings = settings,
                    lock = BackupLock(),
                    now = { 2_000L },
                ),
            notifyUser = NotifyUserUseCase(mockk(relaxed = true), notifications),
            analytics = analytics,
            dispatcher = dispatcher,
        )

    fun keep(document: DocumentSnapshot) {
        val content = "The content of ${document.uuid}".toByteArray()
        val path = "documents/${document.uuid}.pdf"
        storage.put(path, content)
        catalogue.library =
            catalogue.library.copy(
                documents =
                    catalogue.library.documents +
                        document.copy(
                            file = path,
                            contentHash = FakeDocumentStorage.hashOf(content),
                            sizeBytes = content.size.toLong(),
                        )
            )
    }

    companion object {
        val BACKUP = ContentRef("content://backups/one.zip")
    }
}

/** The value of a parameter of the last event of a [type]. */
internal fun List<AnalyticsEvent>.lastValue(type: String, key: String): String? = last {
    it.type == type
}
    .extras
    .firstOrNull { it.key == key }
    ?.value
