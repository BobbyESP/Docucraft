/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.library.domain.model.FolderTree
import com.bobbyesp.docucraft.library.domain.model.normalizedNameOf
import com.bobbyesp.docucraft.library.domain.model.tidyNameOf

/** Which version of something that is in both libraries stays. */
enum class ConflictChoice {
    /** The one changed last. */
    NEWEST,
    MINE,
    BACKUP,

    /** Mine stays as it is and the backup's is added beside it. Only documents can be two. */
    BOTH,
}

/**
 * What the user chose to do with the differences.
 *
 * @property default For every difference the user did not decide one by one.
 * @property perDocument By the uuid of the document in this library.
 * @property recoverBinned Whether documents in the bin here come back when the backup has them in
 *   its library.
 */
data class RestoreDecisions(
    val default: ConflictChoice = ConflictChoice.NEWEST,
    val perDocument: Map<String, ConflictChoice> = emptyMap(),
    val recoverBinned: Boolean = true,
    val includeSettings: Boolean = false,
) {
    fun choiceFor(conflict: DocumentConflict): ConflictChoice {
        val choice = perDocument[conflict.mine.uuid] ?: default
        // Without a second file there cannot be two documents.
        return if (choice == ConflictChoice.BOTH && conflict.copy == null) ConflictChoice.NEWEST
        else choice
    }
}

/**
 * What restoring a backup does to this library. There is nothing in it that deletes a document.
 *
 * @property folders The folders to create or change, as they are to be, each after the one it is
 *   in. Written in this order, no two in the same place ever share a name.
 * @property tags The tags to create or change, as they are to be.
 * @property updates The documents whose details change, as they are to be.
 * @property recover The documents to bring back from the bin.
 */
data class RestorePlan(
    val folders: List<FolderSnapshot>,
    val tags: List<TagSnapshot>,
    val updates: List<DocumentSnapshot>,
    val recover: List<String>,
    val additions: List<DocumentAddition>,
    val repairs: List<DocumentRepair>,
) {
    val isEmpty: Boolean
        get() =
            folders.isEmpty() &&
                tags.isEmpty() &&
                updates.isEmpty() &&
                recover.isEmpty() &&
                additions.isEmpty() &&
                repairs.isEmpty()

    /** The bytes the files to add take. */
    val bytesToAdd: Long
        get() =
            additions.sumOf { it.document.sizeBytes ?: 0L } + repairs.sumOf { it.sizeBytes ?: 0L }

    companion object {
        /** @param now In epoch milliseconds. */
        fun of(
            comparison: LibraryComparison,
            decisions: RestoreDecisions,
            now: Long,
        ): RestorePlan {
            val choices = comparison.conflicts.map { it to decisions.choiceFor(it) }
            return RestorePlan(
                folders = foldersOf(comparison, decisions.default),
                tags = tagsOf(comparison, decisions.default),
                updates =
                    choices
                        .filter { (conflict, choice) ->
                            takesBackup(choice, conflict.isBackupNewer)
                        }
                        .map { (conflict, _) -> conflict.withTheirDetails() },
                recover =
                    if (decisions.recoverBinned) comparison.binnedHere.map { it.uuid }
                    else emptyList(),
                additions =
                    comparison.added.map { addition ->
                        // The bin's days start again, or a document could be deleted for good on
                        // the day it is restored.
                        if (addition.document.trashedAt == null) addition
                        else addition.copy(document = addition.document.copy(trashedAt = now))
                    } +
                        choices
                            .filter { (_, choice) -> choice == ConflictChoice.BOTH }
                            .mapNotNull { (conflict, _) -> conflict.copy },
                repairs = comparison.repairs,
            )
        }

        private fun takesBackup(choice: ConflictChoice, isBackupNewer: Boolean): Boolean =
            when (choice) {
                ConflictChoice.NEWEST -> isBackupNewer
                ConflictChoice.BACKUP -> true
                ConflictChoice.MINE,
                ConflictChoice.BOTH -> false
            }

        /** Where the reader is, and what the document is, stay as they are here. */
        private fun DocumentConflict.withTheirDetails(): DocumentSnapshot =
            mine.copy(
                title = theirs.title,
                description = theirs.description,
                folderUuid = theirs.folderUuid,
                tagUuids = theirs.tagUuids,
                isFavorite = theirs.isFavorite,
                ocrEnabled = theirs.ocrEnabled,
                updatedAt = theirs.updatedAt,
            )

        /** A folder that is here keeps its place, and its name and looks follow the choice. */
        private fun foldersOf(
            comparison: LibraryComparison,
            choice: ConflictChoice,
        ): List<FolderSnapshot> {
            // There cannot be two of a folder, so keeping both is keeping the newest.
            val folderChoice = if (choice == ConflictChoice.BOTH) ConflictChoice.NEWEST else choice
            val taken =
                comparison.current.folders
                    .groupBy { it.parentUuid }
                    .mapValuesTo(HashMap()) { (_, siblings) ->
                        siblings.mapTo(HashSet()) { normalizedNameOf(it.name) }
                    }

            return comparison.folders.mapNotNull { (mine, theirs) ->
                val name = tidyNameOf(theirs.name).ifEmpty { theirs.uuid }
                if (mine == null) {
                    val siblings = taken.getOrPut(theirs.parentUuid) { HashSet() }
                    val free = FolderTree.freeName(name, siblings)
                    siblings += normalizedNameOf(free)
                    return@mapNotNull theirs.copy(name = free)
                }
                if (!takesBackup(folderChoice, theirs.updatedAt > mine.updatedAt)) {
                    return@mapNotNull null
                }
                val siblings = taken.getOrPut(mine.parentUuid) { HashSet() }
                val before = normalizedNameOf(mine.name)
                val after = normalizedNameOf(name)
                val isFree = after == before || after !in siblings
                if (isFree) {
                    siblings -= before
                    siblings += after
                }
                theirs
                    .copy(
                        name = if (isFree) name else mine.name,
                        parentUuid = mine.parentUuid,
                        createdAt = mine.createdAt,
                    )
                    .takeIf { it != mine }
            }
        }

        /**
         * A tag that is here stays as it is unless the user asked for the backup's, since nothing
         * says when a tag was changed. The sections of new ones go after those Home has.
         */
        private fun tagsOf(
            comparison: LibraryComparison,
            choice: ConflictChoice,
        ): List<TagSnapshot> {
            var nextPosition =
                (comparison.current.tags.mapNotNull { it.homePosition }.maxOrNull() ?: -1) + 1
            val positions =
                comparison.tags
                    .filter { it.mine == null && it.theirs.homePosition != null }
                    .sortedBy { it.theirs.homePosition }
                    .associate { it.theirs.uuid to nextPosition++ }

            return comparison.tags.mapNotNull { (mine, theirs) ->
                when {
                    mine == null ->
                        theirs.copy(
                            name = tidyNameOf(theirs.name).ifEmpty { theirs.uuid },
                            homePosition = positions[theirs.uuid],
                        )
                    choice == ConflictChoice.BACKUP && theirs.color != mine.color ->
                        mine.copy(color = theirs.color)
                    else -> null
                }
            }
        }
    }
}
