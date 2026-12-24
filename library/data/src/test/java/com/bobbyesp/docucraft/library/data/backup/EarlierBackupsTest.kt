/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import com.bobbyesp.docucraft.library.domain.backup.BackupFormat
import com.bobbyesp.docucraft.library.domain.backup.DocumentSnapshot
import com.bobbyesp.docucraft.library.domain.backup.FolderSnapshot
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupOutcome
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.OpenedBackup
import com.bobbyesp.docucraft.library.domain.backup.RecognizedPage
import com.bobbyesp.docucraft.library.domain.backup.SettingsSnapshot
import com.bobbyesp.docucraft.library.domain.backup.TagSnapshot
import com.bobbyesp.scanner.ContentRef
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

// A backup outlives the app that made it. The sample is one as version 1 of the format writes them,
// and is never made again. If this fails, backups that people keep can no longer be restored.
class EarlierBackupsTest {

    private val sample = ContentRef("backup/version-1.zip")
    private val archive =
        ZipBackupArchive(
            object : ArchiveFiles {
                override fun openToRead(archive: ContentRef): InputStream =
                    checkNotNull(javaClass.classLoader?.getResourceAsStream(archive.value))

                override fun openToWrite(archive: ContentRef) = error("The sample is only read")

                override fun delete(archive: ContentRef) = error("The sample is only read")

                override fun documentAt(filePath: String): File = error("The sample is only read")
            }
        )

    @Test
    fun `everything a version 1 backup says is read`() {
        val backup = open()

        assertEquals(1, backup.manifest.version)
        assertEquals("1.3.0", backup.manifest.appVersion)
        assertEquals(TAKEN_AT + DAY, backup.manifest.createdAt)
        assertEquals(
            listOf(
                FolderSnapshot(
                    uuid = BILLS,
                    name = "Bills",
                    color = "red",
                    icon = "receipt_long",
                    pinnedAt = TAKEN_AT - 5 * DAY,
                    sortCriteria = "NAME",
                    sortOrder = "ASC",
                    createdAt = TAKEN_AT - 9 * DAY,
                    updatedAt = TAKEN_AT - 8 * DAY,
                ),
                FolderSnapshot(
                    uuid = YEAR,
                    name = "2026",
                    parentUuid = BILLS,
                    createdAt = TAKEN_AT - 9 * DAY,
                    updatedAt = TAKEN_AT - 8 * DAY,
                ),
            ),
            backup.library.folders,
        )
        assertEquals(
            listOf(
                TagSnapshot(
                    HOME,
                    "Home",
                    "green",
                    homePosition = 0,
                    createdAt = TAKEN_AT - 9 * DAY,
                ),
                TagSnapshot(WORK, "Work", createdAt = TAKEN_AT - 9 * DAY),
            ),
            backup.library.tags,
        )
        assertEquals(
            DocumentSnapshot(
                uuid = ELECTRICITY,
                file = "documents/Bills/2026/Electricity.pdf",
                contentHash = "HASH",
                sizeBytes = 3346,
                pageCount = 3,
                origin = "SCAN",
                originalName = "Scan_20260922_1015",
                title = "Electricity",
                description = "September",
                documentDate = TAKEN_AT - 10 * DAY,
                folderUuid = YEAR,
                tagUuids = listOf(HOME),
                isFavorite = true,
                createdAt = TAKEN_AT - 9 * DAY,
                updatedAt = TAKEN_AT,
                contentUpdatedAt = TAKEN_AT - 9 * DAY,
                lastOpenedAt = TAKEN_AT,
                lastActivityAt = TAKEN_AT,
                readingPage = 1,
                readingOffset = 0.25f,
            ),
            backup.library.documents.first().copy(contentHash = "HASH"),
        )
        assertEquals(
            listOf("Electricity", "Contract", "Scan_20260922_1015", "Lost"),
            backup.library.documents.map { it.name },
        )
        assertEquals(TAKEN_AT - 2 * DAY, backup.library.documents[2].trashedAt)
        assertEquals(
            SettingsSnapshot(
                theme = "DARK",
                dynamicColoring = false,
                seedColor = -16738680,
                paletteStyle = "TonalSpot",
                highContrast = false,
                viewerDefaultsEnabled = true,
                viewerFitMode = "BOTH",
                viewerNightMode = true,
                rememberReadingPosition = true,
                recognizeTextInNewDocuments = false,
                reviewNewScans = false,
            ),
            backup.settings,
        )
    }

    @Test
    fun `every document of a version 1 backup and its text are where it says`() = runBlocking {
        val expected =
            open().library.documents.mapNotNull { document ->
                document.file?.let { it to document.contentHash }
            }

        val hashes = mutableListOf<Pair<String, String?>>()
        val texts = mutableMapOf<String, List<RecognizedPage>>()
        archive.read(sample) { entry ->
            val textOf = BackupFormat.documentOfTextEntry(entry.name)
            when {
                textOf != null ->
                    texts[textOf] =
                        BackupFormat.decodeText(entry.content.readBytes().decodeToString()).pages
                entry.name.startsWith("documents/") ->
                    hashes += entry.name to sha256(entry.content.readBytes())
            }
            true
        }

        assertEquals(expected, hashes)
        assertEquals(setOf(CONTRACT), texts.keys)
        assertEquals("Contract of lease", texts.getValue(CONTRACT).first().text)
    }

    private fun open(): OpenedBackup = runBlocking {
        (OpenBackupUseCase(archive)(sample) as OpenBackupOutcome.Opened).backup
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val DAY = 86_400_000L
        const val TAKEN_AT = 1_790_000_000_000L
        const val ELECTRICITY = "00000000-0000-4000-8000-000000000001"
        const val CONTRACT = "00000000-0000-4000-8000-000000000002"
        const val BILLS = "00000000-0000-4000-8000-000000000101"
        const val YEAR = "00000000-0000-4000-8000-000000000102"
        const val HOME = "00000000-0000-4000-8000-000000000201"
        const val WORK = "00000000-0000-4000-8000-000000000202"
    }
}
