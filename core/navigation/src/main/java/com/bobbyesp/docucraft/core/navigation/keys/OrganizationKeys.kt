/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

// Organizing the library with folders and tags. As with a document's actions, every sheet and
// dialog here is a key of the one back stack and carries identities rather than what they identify.

/** What a folder holds, or the root of the library when [folderUuid] is `null`. */
@Serializable data class FolderContents(val folderUuid: String? = null) : NavKey

/**
 * A folder's name, color and icon, for [folderUuid] or for a new folder inside [parentUuid] when
 * there is none.
 */
@Serializable
data class FolderEditor(val folderUuid: String? = null, val parentUuid: String? = null) : NavKey

/** What can be done to one folder. */
@Serializable data class FolderActions(val folderUuid: String) : NavKey

/** Confirming a folder's deletion. */
@Serializable data class DeleteFolder(val folderUuid: String) : NavKey

/**
 * Choosing the folder something goes into, which is one document, a folder, or the documents that
 * are selected.
 */
@Serializable
data class MoveToFolder(
    val documentUuid: String? = null,
    val folderUuid: String? = null,
    val isSelection: Boolean = false,
) : NavKey

/** The tags of one document. */
@Serializable data class DocumentTags(val documentUuid: String) : NavKey

/** The tags of the documents that are selected. */
@Serializable data object SelectionTags : NavKey

/** Every tag, to rename, color and delete them and to choose which have a section in Home. */
@Serializable data object ManageTags : NavKey

/** A tag's name and color, for [tagUuid] or for a new tag when there is none. */
@Serializable data class TagEditor(val tagUuid: String? = null) : NavKey

/** Confirming a tag's deletion. */
@Serializable data class DeleteTag(val tagUuid: String) : NavKey
