/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackup
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** The automatic backup as one JSON value, so that what is known of it changes all at once. */
class DataStoreAutomaticBackupStore(private val dataStore: DataStore<Preferences>) :
    AutomaticBackupStore {

    override val automaticBackup: Flow<AutomaticBackup> =
        dataStore.data.map { it.automaticBackup() }.distinctUntilChanged()

    override suspend fun update(change: (AutomaticBackup) -> AutomaticBackup): AutomaticBackup {
        var result = AutomaticBackup()
        dataStore.edit { preferences ->
            result = change(preferences.automaticBackup())
            preferences[KEY] = json.encodeToString(AutomaticBackup.serializer(), result)
        }
        return result
    }

    private fun Preferences.automaticBackup(): AutomaticBackup =
        this[KEY]?.let {
            runCatching { json.decodeFromString(AutomaticBackup.serializer(), it) }.getOrNull()
        } ?: AutomaticBackup()

    private companion object {
        val KEY = stringPreferencesKey("automatic_backup")
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
