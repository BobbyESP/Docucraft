/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.library.domain.model.normalizedNameOf
import java.util.UUID

/**
 * A folder of the backup, and the one it is here.
 *
 * @property mine `null` when this library has no such folder.
 * @property theirs As the backup has it, with the uuid and the parent it has in this library.
 */
data class FolderMatch(val mine: FolderSnapshot?, val theirs: FolderSnapshot)

/** A tag of the backup, and the one it is here. See [FolderMatch]. */
data class TagMatch(val mine: TagSnapshot?, val theirs: TagSnapshot)

/**
 * A document of the backup that is not in this library.
 *
 * @property sourceUuid The uuid it has in the backup, which its recognized text is filed under.
 * @property document With the uuid, the folder and the tags it has in this library. Its file is the
 *   name of the backup's entry.
 */
data class DocumentAddition(val sourceUuid: String, val document: DocumentSnapshot)

/** What the user can have changed of a document, and so what two versions of it can differ in. */
enum class DocumentDifference {
    TITLE,
    DESCRIPTION,
    FOLDER,
    TAGS,
    FAVORITE,
    TEXT_RECOGNITION,
}

/**
 * A document that is in both libraries and is not the same in both.
 *
 * @property theirs The backup's version, with the uuid, the folder and the tags it has here.
 * @property copy What keeping both adds, or `null` when the backup does not have the file.
 */
data class DocumentConflict(
    val mine: DocumentSnapshot,
    val theirs: DocumentSnapshot,
    val differences: Set<DocumentDifference>,
    val copy: DocumentAddition?,
) {
    val isBackupNewer: Boolean
        get() = theirs.updatedAt > mine.updatedAt
}

/**
 * A document whose file is missing here and is in the backup.
 *
 * @property documentUuid The document in this library.
 * @property entry The name of the backup's entry.
 */
data class DocumentRepair(
    val documentUuid: String,
    val entry: String,
    val contentHash: String?,
    val sizeBytes: Long?,
)

/**
 * How a backup and this library differ. It decides nothing and changes nothing: what is done about
 * each difference is a [RestorePlan].
 *
 * @property folders Every folder of the backup, each after the one it is in.
 * @property binnedHere Documents that are in the bin here and in the library of the backup.
 * @property unchanged How many documents are already here as the backup has them.
 * @property withoutFile How many documents the backup lists without their file, and are not here.
 * @property current The library the backup was compared with.
 */
data class LibraryComparison(
    val folders: List<FolderMatch>,
    val tags: List<TagMatch>,
    val added: List<DocumentAddition>,
    val conflicts: List<DocumentConflict>,
    val binnedHere: List<DocumentSnapshot>,
    val repairs: List<DocumentRepair>,
    val unchanged: Int,
    val withoutFile: Int,
    val current: LibrarySnapshot,
) {
    companion object {
        /**
         * @param mine This library, where a document whose file is missing has no file.
         * @param backup The backup's, with nothing in it taken for granted: it can have repeated
         *   uuids, folders inside themselves and references to what it does not hold.
         */
        fun between(mine: LibrarySnapshot, backup: LibrarySnapshot): LibraryComparison =
            LibraryComparer(mine, backup).compare()

        /**
         * The uuid of the second document that keeping both versions of one leaves. It is always
         * the same for the same version, so that restoring a backup twice does not add it twice.
         */
        internal fun copyUuidOf(document: DocumentSnapshot): String =
            UUID.nameUUIDFromBytes("${document.uuid}/${document.updatedAt}".toByteArray())
                .toString()
    }
}

private class LibraryComparer(
    private val mine: LibrarySnapshot,
    private val backup: LibrarySnapshot,
) {
    // The uuid here of each folder and tag of the backup, by the one it has there. They are filled
    // in as folders and tags are matched, so they are declared first.
    private val folderUuids = HashMap<String, String>()
    private val tagUuids = HashMap<String, String>()

    private val folders = matchFolders()
    private val tags = matchTags()

    fun compare(): LibraryComparison {
        val theirs = backup.documents.distinctBy { it.uuid }
        val matches = matchDocuments(theirs)
        val here = mine.documents.mapTo(HashSet()) { it.uuid }

        val added = mutableListOf<DocumentAddition>()
        val conflicts = mutableListOf<DocumentConflict>()
        val binnedHere = mutableListOf<DocumentSnapshot>()
        val repairs = mutableListOf<DocumentRepair>()
        var unchanged = 0
        var withoutFile = 0

        for (source in theirs) {
            val ours = matches[source.uuid]
            if (ours == null) {
                // The uuid is taken here by a document with another content.
                val uuid =
                    if (source.uuid in here) LibraryComparison.copyUuidOf(source) else source.uuid
                when {
                    uuid in here -> unchanged++
                    source.file == null -> withoutFile++
                    else -> added += DocumentAddition(source.uuid, translated(source, uuid))
                }
                continue
            }

            val isBroken = ours.file == null && source.file != null
            if (isBroken) {
                repairs +=
                    DocumentRepair(ours.uuid, source.file, source.contentHash, source.sizeBytes)
            }

            val version = translated(source, ours.uuid)
            val differences = differencesBetween(ours, version)
            val copyUuid = LibraryComparison.copyUuidOf(source)
            when {
                ours.trashedAt != null && source.trashedAt == null -> binnedHere += ours
                // Being in the bin of the backup is no reason to touch a document that is here.
                ours.trashedAt != null || source.trashedAt != null -> unchanged++
                differences.isEmpty() || copyUuid in here -> unchanged++
                else ->
                    conflicts +=
                        DocumentConflict(
                            mine = ours,
                            theirs = version,
                            differences = differences,
                            copy =
                                version
                                    .takeIf { it.file != null && !isBroken }
                                    ?.let {
                                        DocumentAddition(source.uuid, it.copy(uuid = copyUuid))
                                    },
                        )
            }
        }

        return LibraryComparison(
            folders = folders,
            tags = tags,
            added = added,
            conflicts = conflicts,
            binnedHere = binnedHere,
            repairs = repairs,
            unchanged = unchanged,
            withoutFile = withoutFile,
            current = mine,
        )
    }

    /**
     * A folder is the same by its uuid, or else by having the same name in the same place, which is
     * how two installations that never shared anything come to have the same folder.
     */
    private fun matchFolders(): List<FolderMatch> {
        val byUuid = mine.folders.associateBy { it.uuid }
        val inBackup = backup.folders.mapTo(HashSet()) { it.uuid }
        val byPlace =
            mine.folders
                .filter { it.uuid !in inBackup }
                .associateByTo(HashMap()) { it.parentUuid to normalizedNameOf(it.name) }
        return parentsFirst(backup.folders).map { folder ->
            val parent = folder.parentUuid?.let(folderUuids::get)
            val ours =
                byUuid[folder.uuid] ?: byPlace.remove(parent to normalizedNameOf(folder.name))
            val uuid = ours?.uuid ?: folder.uuid
            folderUuids[folder.uuid] = uuid
            FolderMatch(ours, folder.copy(uuid = uuid, parentUuid = parent))
        }
    }

    /**
     * Each folder after its parent. A folder inside itself, or in one that is not there, goes last.
     */
    private fun parentsFirst(folders: List<FolderSnapshot>): List<FolderSnapshot> {
        val byUuid = folders.distinctBy { it.uuid }.associateByTo(LinkedHashMap()) { it.uuid }
        val ordered = LinkedHashMap<String, FolderSnapshot>()
        for (folder in byUuid.values) {
            val pending = LinkedHashMap<String, FolderSnapshot>()
            var next: FolderSnapshot? = folder
            while (next != null && next.uuid !in ordered && next.uuid !in pending) {
                pending[next.uuid] = next
                next = byUuid[next.parentUuid]
            }
            pending.values.reversed().forEach { ordered[it.uuid] = it }
        }
        return ordered.values.toList()
    }

    /** A tag is its name to the user, so two with the same one are the same tag. */
    private fun matchTags(): List<TagMatch> {
        val byUuid = mine.tags.associateBy { it.uuid }
        val byName = mine.tags.associateByTo(HashMap()) { normalizedNameOf(it.name) }
        val added = HashMap<String, String>()
        return backup.tags
            .distinctBy { it.uuid }
            .mapNotNull { tag ->
                val name = normalizedNameOf(tag.name)
                val ours = byUuid[tag.uuid] ?: byName[name]
                val repeated = if (ours == null) added[name] else null
                tagUuids[tag.uuid] = ours?.uuid ?: repeated ?: tag.uuid
                if (repeated != null) return@mapNotNull null
                if (ours == null) added[name] = tag.uuid
                TagMatch(ours, tag.copy(uuid = ours?.uuid ?: tag.uuid))
            }
    }

    /**
     * The document here that each one of [theirs] is, by its uuid in the backup: the one with the
     * same uuid and content, or else one with the same content. Each one here is only one there.
     */
    private fun matchDocuments(theirs: List<DocumentSnapshot>): Map<String, DocumentSnapshot> {
        val byUuid = mine.documents.associateBy { it.uuid }
        val matches = HashMap<String, DocumentSnapshot>()
        for (document in theirs) {
            val ours = byUuid[document.uuid] ?: continue
            if (haveSameContent(ours, document)) matches[document.uuid] = ours
        }

        // What an earlier restore added to keep both versions stands for no other document.
        val taken = theirs.mapTo(HashSet()) { LibraryComparison.copyUuidOf(it) }
        matches.values.mapTo(taken) { it.uuid }
        val byContent =
            mine.documents
                .filter { it.uuid !in taken && it.contentHash != null }
                .sortedBy { it.trashedAt != null }
                .groupByTo(HashMap()) { it.contentHash }
        for (document in theirs) {
            if (document.uuid in matches || document.contentHash == null) continue
            val ours = byContent[document.contentHash]?.removeFirstOrNull() ?: continue
            matches[document.uuid] = ours
        }
        return matches
    }

    /** With a content that was never read, the uuid is enough. */
    private fun haveSameContent(one: DocumentSnapshot, other: DocumentSnapshot): Boolean =
        one.contentHash == null || other.contentHash == null || one.contentHash == other.contentHash

    private fun translated(document: DocumentSnapshot, uuid: String): DocumentSnapshot =
        document.copy(
            uuid = uuid,
            folderUuid = document.folderUuid?.let(folderUuids::get),
            tagUuids = document.tagUuids.mapNotNull(tagUuids::get).distinct(),
        )

    private fun differencesBetween(
        one: DocumentSnapshot,
        other: DocumentSnapshot,
    ): Set<DocumentDifference> = buildSet {
        if (one.title.orEmpty() != other.title.orEmpty()) add(DocumentDifference.TITLE)
        if (one.description.orEmpty() != other.description.orEmpty()) {
            add(DocumentDifference.DESCRIPTION)
        }
        if (one.folderUuid != other.folderUuid) add(DocumentDifference.FOLDER)
        if (one.tagUuids.toSet() != other.tagUuids.toSet()) add(DocumentDifference.TAGS)
        if (one.isFavorite != other.isFavorite) add(DocumentDifference.FAVORITE)
        if (one.ocrEnabled != other.ocrEnabled) add(DocumentDifference.TEXT_RECOGNITION)
    }
}
