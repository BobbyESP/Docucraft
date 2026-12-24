/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What a backup says of itself, in `manifest.json`, the first entry of the archive.
 *
 * @property version The version of the format it was written in.
 * @property minimumReaderVersion The oldest version of the format whose reader can restore it. It
 *   only rises when an older app would restore the backup wrongly, not when a field is added.
 * @property totalBytes The size of the documents' files together.
 */
@Serializable
data class BackupManifest(
    val format: String,
    val version: Int,
    val minimumReaderVersion: Int,
    val appVersion: String,
    val createdAt: Long,
    val documentCount: Int,
    val folderCount: Int,
    val tagCount: Int,
    val totalBytes: Long,
)

/**
 * The names, the versions and the JSON of a backup. The archive around them is the data layer's.
 */
object BackupFormat {
    const val NAME = "docucraft-backup"
    const val VERSION = 1
    const val MINIMUM_READER_VERSION = 1

    const val EXTENSION = "zip"
    const val MIME_TYPE = "application/zip"

    const val MANIFEST = "manifest.json"
    const val CATALOGUE = "catalogue.json"
    const val SETTINGS = "settings.json"

    fun textEntry(documentUuid: String) = "$TEXT_DIRECTORY$documentUuid.json"

    /** The document whose recognized text the entry called [name] holds, or `null`. */
    fun documentOfTextEntry(name: String): String? =
        name
            .takeIf { it.startsWith(TEXT_DIRECTORY) && it.endsWith(".json") }
            ?.removePrefix(TEXT_DIRECTORY)
            ?.removeSuffix(".json")

    fun encode(manifest: BackupManifest): String =
        json.encodeToString(BackupManifest.serializer(), manifest)

    fun encode(library: LibrarySnapshot): String =
        json.encodeToString(LibrarySnapshot.serializer(), library)

    fun encode(settings: SettingsSnapshot): String =
        json.encodeToString(SettingsSnapshot.serializer(), settings)

    fun encode(text: RecognizedText): String =
        json.encodeToString(RecognizedText.serializer(), text)

    fun decodeManifest(text: String): BackupManifest =
        json.decodeFromString(BackupManifest.serializer(), text)

    fun decodeLibrary(text: String): LibrarySnapshot =
        json.decodeFromString(LibrarySnapshot.serializer(), text)

    fun decodeSettings(text: String): SettingsSnapshot =
        json.decodeFromString(SettingsSnapshot.serializer(), text)

    fun decodeText(text: String): RecognizedText =
        json.decodeFromString(RecognizedText.serializer(), text)

    private const val TEXT_DIRECTORY = "text/"

    private val json = Json {
        // A field added by a newer version is not a reason to refuse the backup.
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }
}
