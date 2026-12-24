/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.testing

import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackup
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupSchedule
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupStore
import com.bobbyesp.docucraft.library.domain.backup.BackupArchive
import com.bobbyesp.docucraft.library.domain.backup.BackupCatalogue
import com.bobbyesp.docucraft.library.domain.backup.BackupEntry
import com.bobbyesp.docucraft.library.domain.backup.BackupFolders
import com.bobbyesp.docucraft.library.domain.backup.BackupWriter
import com.bobbyesp.docucraft.library.domain.backup.DocumentSnapshot
import com.bobbyesp.docucraft.library.domain.backup.FolderSnapshot
import com.bobbyesp.docucraft.library.domain.backup.LibrarySnapshot
import com.bobbyesp.docucraft.library.domain.backup.RecognizedText
import com.bobbyesp.docucraft.library.domain.backup.TagSnapshot
import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import com.bobbyesp.scanner.ContentRef
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow

/** A document as a backup describes it, for a test that only cares about some of what it has. */
fun testSnapshot(
    uuid: String = "doc-1",
    title: String? = null,
    file: String? = "documents/$uuid.pdf",
    contentHash: String? = "hash-of-$uuid",
    folderUuid: String? = null,
    tagUuids: List<String> = emptyList(),
    isFavorite: Boolean = false,
    ocrEnabled: Boolean = false,
    updatedAt: Long = 1_000L,
    trashedAt: Long? = null,
) =
    DocumentSnapshot(
        uuid = uuid,
        file = file,
        contentHash = contentHash,
        sizeBytes = 2_048L,
        pageCount = 1,
        origin = "SCAN",
        originalName = "Scan_$uuid",
        title = title,
        folderUuid = folderUuid,
        tagUuids = tagUuids,
        isFavorite = isFavorite,
        ocrEnabled = ocrEnabled,
        createdAt = 1_000L,
        updatedAt = updatedAt,
        contentUpdatedAt = 1_000L,
        trashedAt = trashedAt,
        lastActivityAt = 1_000L,
    )

fun testFolderSnapshot(
    uuid: String,
    name: String = uuid,
    parentUuid: String? = null,
    color: String? = null,
    updatedAt: Long = 1_000L,
) =
    FolderSnapshot(
        uuid = uuid,
        name = name,
        parentUuid = parentUuid,
        color = color,
        createdAt = 1_000L,
        updatedAt = updatedAt,
    )

fun testTagSnapshot(
    uuid: String,
    name: String = uuid,
    color: String? = null,
    homePosition: Int? = null,
) = TagSnapshot(uuid, name, color, homePosition, createdAt = 1_000L)

/** A catalogue that is a snapshot, changed as the real one is. */
class FakeBackupCatalogue(var library: LibrarySnapshot = LibrarySnapshot()) : BackupCatalogue {

    /** The recognized text of each document that has some. */
    val texts = mutableMapOf<String, RecognizedText>()

    var organizeFailure: Exception? = null

    /** Runs once a document is written down, before its caller goes on. */
    var onAdded: suspend () -> Unit = {}

    fun document(uuid: String): DocumentSnapshot = library.documents.first { it.uuid == uuid }

    override suspend fun snapshot(): LibrarySnapshot = library

    override suspend fun recordFile(documentUuid: String, file: MeasuredFile) =
        change(documentUuid) { it.copy(contentHash = file.contentHash, sizeBytes = file.sizeBytes) }

    override suspend fun recognizedText(documentUuid: String): RecognizedText? = texts[documentUuid]

    override suspend fun organize(
        folders: List<FolderSnapshot>,
        tags: List<TagSnapshot>,
        documents: List<DocumentSnapshot>,
    ) {
        organizeFailure?.let { throw it }
        library =
            library.copy(
                folders = merged(library.folders, folders) { it.uuid },
                tags = merged(library.tags, tags) { it.uuid },
            )
        documents.forEach { changed -> change(changed.uuid) { changed } }
    }

    override suspend fun holds(documentUuid: String): Boolean =
        library.documents.any { it.uuid == documentUuid }

    override suspend fun add(document: DocumentSnapshot, stored: StoredDocument) {
        check(library.documents.none { it.uuid == document.uuid }) { "Already there" }
        library =
            library.copy(documents = library.documents + document.copy(file = stored.filePath))
        onAdded()
    }

    override suspend fun repair(documentUuid: String, stored: StoredDocument) =
        change(documentUuid) { it.copy(file = stored.filePath, contentHash = stored.contentHash) }

    override suspend fun addRecognizedText(documentUuid: String, text: RecognizedText) {
        texts[documentUuid] = text
    }

    private fun change(uuid: String, change: (DocumentSnapshot) -> DocumentSnapshot) {
        library =
            library.copy(
                documents = library.documents.map { if (it.uuid == uuid) change(it) else it }
            )
    }

    private fun <T> merged(present: List<T>, written: List<T>, uuid: (T) -> String): List<T> {
        val byUuid = written.associateBy(uuid)
        val known = present.mapTo(HashSet(), uuid)
        return present.map { byUuid[uuid(it)] ?: it } + written.filter { uuid(it) !in known }
    }
}

/** Archives that are lists of entries in memory. Their files come from [storage]. */
class FakeBackupArchive(private val storage: FakeDocumentStorage) : BackupArchive {

    /** The entries of each archive, by where it is. */
    val archives = mutableMapOf<ContentRef, MutableList<Pair<String, ByteArray>>>()

    /** What happens to the bytes of an entry on their way to the archive. */
    var onWrite: (name: String, content: ByteArray) -> ByteArray = { _, content -> content }

    /** How many entries can be read before the archive turns out to be cut. */
    var readableEntries = Int.MAX_VALUE

    val deleted = mutableListOf<ContentRef>()

    fun replace(archive: ContentRef, name: String, content: ByteArray) {
        archives.getValue(archive).replaceAll { if (it.first == name) name to content else it }
    }

    override suspend fun write(
        destination: ContentRef,
        content: suspend BackupWriter.() -> Unit,
    ) {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        archives[destination] = entries
        object : BackupWriter {
                override suspend fun text(name: String, content: String) {
                    entries += name to onWrite(name, content.toByteArray())
                }

                override suspend fun file(name: String, filePath: String): MeasuredFile? {
                    val bytes = storage.contents[filePath] ?: return null
                    entries += name to onWrite(name, bytes)
                    return MeasuredFile(bytes.size.toLong(), FakeDocumentStorage.hashOf(bytes))
                }
            }
            .content()
    }

    override suspend fun read(source: ContentRef, onEntry: suspend (BackupEntry) -> Boolean) {
        val entries = archives[source] ?: throw IOException("Nothing at $source")
        entries.forEachIndexed { index, (name, bytes) ->
            if (index >= readableEntries) throw IOException("The archive is cut")
            val entry =
                object : BackupEntry {
                    override val name = name
                    override val content: InputStream = ByteArrayInputStream(bytes)
                }
            if (!onEntry(entry)) return
        }
    }

    override suspend fun delete(archive: ContentRef) {
        archives -= archive
        deleted += archive
    }
}

class FakeAutomaticBackupStore(automaticBackup: AutomaticBackup = AutomaticBackup()) :
    AutomaticBackupStore {

    override val automaticBackup = MutableStateFlow(automaticBackup)

    override suspend fun update(change: (AutomaticBackup) -> AutomaticBackup): AutomaticBackup {
        automaticBackup.value = change(automaticBackup.value)
        return automaticBackup.value
    }
}

/** Folders whose files are the archives of [archive]. */
class FakeBackupFolders(private val archive: FakeBackupArchive) : BackupFolders {

    /** The folders the app has access to. */
    val accessible = mutableSetOf<String>()

    /** The names of the files in every folder. */
    val names: List<String>
        get() = archive.archives.keys.map { it.value.substringAfterLast('/') }

    override fun keepAccess(folder: String) {
        accessible += folder
    }

    override fun releaseAccess(folder: String) {
        accessible -= folder
    }

    override suspend fun isUsable(folder: String): Boolean = folder in accessible

    override suspend fun nameOf(folder: String): String? = folder.substringAfterLast('/')

    override suspend fun createFile(folder: String, name: String): String {
        val file = "$folder/$name"
        archive.archives[ContentRef(file)] = mutableListOf()
        return file
    }

    override suspend fun rename(file: String, name: String): String {
        val renamed = file.substringBeforeLast('/') + "/$name"
        archive.archives.remove(ContentRef(file))?.let {
            archive.archives[ContentRef(renamed)] = it
        }
        return renamed
    }

    override suspend fun exists(file: String): Boolean = ContentRef(file) in archive.archives
}

class FakeAutomaticBackupSchedule : AutomaticBackupSchedule {
    var isScheduled = false

    /** How many times it was given a turn right away. */
    var turns = 0

    override fun schedule(now: Boolean) {
        isScheduled = true
        if (now) turns++
    }

    override fun cancel() {
        isScheduled = false
    }
}
