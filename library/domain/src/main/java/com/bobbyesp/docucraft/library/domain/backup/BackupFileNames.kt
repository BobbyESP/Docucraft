/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

/**
 * Names the documents' files in a backup after what the user calls them and the folders they are
 * in, so that the backup is of use without the app.
 *
 * The names are only for people. Which file is whose is in the catalogue, and restoring never
 * writes to a path taken from a backup.
 */
object BackupFileNames {

    /** @return The entry of each document of [library], by its uuid. No two are the same. */
    fun of(library: LibrarySnapshot): Map<String, String> {
        val folders = library.folders.associateBy { it.uuid }
        val taken = HashSet<String>()
        return library.documents.associate { document ->
            val directory =
                if (document.trashedAt != null) BIN
                else (listOf(DOCUMENTS) + pathOf(document.folderUuid, folders)).joinToString("/")
            document.uuid to freeName("$directory/${tidy(document.name)}", taken)
        }
    }

    private fun pathOf(folderUuid: String?, folders: Map<String, FolderSnapshot>): List<String> {
        val path = ArrayDeque<String>()
        val seen = HashSet<String>()
        var folder = folders[folderUuid]
        while (folder != null && seen.add(folder.uuid)) {
            path.addFirst(tidy(folder.name))
            folder = folders[folder.parentUuid]
        }
        return path
    }

    // Compares without case because the archive may be extracted where case does not tell files
    // apart.
    private fun freeName(path: String, taken: MutableSet<String>): String {
        var candidate = "$path.pdf"
        var number = 2
        while (!taken.add(candidate.lowercase())) candidate = "$path (${number++}).pdf"
        return candidate
    }

    private fun tidy(name: String): String =
        name
            .replace(Forbidden, "_")
            .take(MAX_LENGTH)
            // A cut can leave half of a character that takes two.
            .trimEnd { it.isWhitespace() || it == '.' || it.isHighSurrogate() }
            .trimStart()
            .ifEmpty { UNNAMED }

    private const val DOCUMENTS = "documents"
    private const val BIN = "bin"
    private const val UNNAMED = "Document"
    private const val MAX_LENGTH = 80

    /** What Windows, the strictest of the systems a backup may be opened on, refuses in a name. */
    private val Forbidden = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
}
