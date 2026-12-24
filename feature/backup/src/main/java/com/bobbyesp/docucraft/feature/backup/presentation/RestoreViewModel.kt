/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice
import com.bobbyesp.docucraft.library.domain.backup.DocumentDifference
import com.bobbyesp.docucraft.library.domain.backup.DocumentSnapshot
import com.bobbyesp.docucraft.library.domain.backup.LibraryComparison
import com.bobbyesp.docucraft.library.domain.backup.RestorePlan
import com.bobbyesp.scanner.ContentRef
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

sealed interface RestoreIntent {
    data class Open(val source: ContentRef) : RestoreIntent

    /** Decides every difference that is not decided one by one. */
    data class ChooseForAll(val choice: ConflictChoice) : RestoreIntent

    /** @property choice `null` to follow what is chosen for all. */
    data class ChooseForDocument(val documentUuid: String, val choice: ConflictChoice?) :
        RestoreIntent

    data class SetRecoverBinned(val recover: Boolean) : RestoreIntent

    data class SetIncludeSettings(val include: Boolean) : RestoreIntent

    data object Restore : RestoreIntent

    data object Cancel : RestoreIntent

    /** Goes back to choosing a backup. */
    data object Close : RestoreIntent
}

/** What one side of a conflict has. The folder is its path, `null` at the top of the library. */
data class DocumentVersion(
    val title: String?,
    val description: String?,
    val folder: String?,
    val tags: List<String>,
    val isFavorite: Boolean,
    val recognizesText: Boolean,
    val updatedAt: Long,
)

/** @property canKeepBoth Whether the backup has the file a second document needs. */
data class Conflict(
    val documentUuid: String,
    val name: String,
    val differences: Set<DocumentDifference>,
    val mine: DocumentVersion,
    val theirs: DocumentVersion,
    val canKeepBoth: Boolean,
)

/** @property hasChanges Whether restoring as it is decided would do anything. */
data class RestoreUiState(
    val stage: RestoreStage = RestoreStage.Opening,
    val conflicts: List<Conflict> = emptyList(),
    val bytesToAdd: Long = 0L,
    val hasChanges: Boolean = false,
) {
    val deciding: RestoreStage.Deciding?
        get() = stage as? RestoreStage.Deciding
}

/**
 * Serves the screens a restoration is decided and followed in, which all stand on the backup that
 * [session] has open.
 *
 * @param ownsBackup Whether the backup is let go of along with this, which is so for the screen
 *   that chooses it and not for those opened over it.
 */
class RestoreViewModel(
    private val ownsBackup: Boolean,
    private val session: BackupSession,
    private val now: () -> Long = System::currentTimeMillis,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) :
    BaseViewModel<RestoreIntent, RestoreUiState, Nothing>(
        RestoreUiState(session.restoration.value)
    ) {

    // Kept while the user decides, since only their decisions change then.
    private var described: Pair<LibraryComparison, List<Conflict>>? = null

    init {
        launch {
            session.restoration.map(::describe).conflate().flowOn(dispatcher).collect {
                setState { it }
            }
        }
    }

    override fun onHandleIntent(intent: RestoreIntent) {
        when (intent) {
            is RestoreIntent.Open -> session.open(intent.source)
            is RestoreIntent.ChooseForAll -> session.decide { it.copy(default = intent.choice) }
            is RestoreIntent.ChooseForDocument ->
                session.decide {
                    val choice = intent.choice
                    it.copy(
                        perDocument =
                            if (choice == null) it.perDocument - intent.documentUuid
                            else it.perDocument + (intent.documentUuid to choice)
                    )
                }
            is RestoreIntent.SetRecoverBinned ->
                session.decide { it.copy(recoverBinned = intent.recover) }
            is RestoreIntent.SetIncludeSettings ->
                session.decide { it.copy(includeSettings = intent.include) }
            RestoreIntent.Restore -> session.restore()
            RestoreIntent.Cancel -> session.cancelRestoration()
            RestoreIntent.Close -> session.close()
        }
    }

    override fun onCleared() {
        if (ownsBackup) session.close()
    }

    private fun describe(stage: RestoreStage): RestoreUiState {
        if (stage !is RestoreStage.Deciding) return RestoreUiState(stage)
        val plan = RestorePlan.of(stage.comparison, stage.decisions, now())
        return RestoreUiState(
            stage = stage,
            conflicts = conflictsOf(stage.comparison),
            bytesToAdd = plan.bytesToAdd,
            hasChanges = !plan.isEmpty || stage.decisions.includeSettings,
        )
    }

    private fun conflictsOf(comparison: LibraryComparison): List<Conflict> {
        described?.let { (of, conflicts) -> if (of === comparison) return conflicts }

        val folders =
            comparison.folders.associate { it.theirs.uuid to it.theirs } +
                comparison.current.folders.associateBy { it.uuid }
        val tags =
            comparison.tags.associate { it.theirs.uuid to it.theirs.name } +
                comparison.current.tags.associate { it.uuid to it.name }

        fun DocumentSnapshot.version() =
            DocumentVersion(
                title = title,
                description = description,
                folder =
                    generateSequence(folderUuid?.let(folders::get)) { folder ->
                            folder.parentUuid?.let(folders::get)
                        }
                        // The library's folders and the backup's are looked up together, and a
                        // folder moved between the two could then be found inside itself.
                        .take(MAX_DEPTH)
                        .toList()
                        .asReversed()
                        .joinToString(" / ") { it.name }
                        .ifEmpty { null },
                tags = tagUuids.mapNotNull(tags::get).sorted(),
                isFavorite = isFavorite,
                recognizesText = ocrEnabled,
                updatedAt = updatedAt,
            )

        return comparison.conflicts
            .map { conflict ->
                Conflict(
                    documentUuid = conflict.mine.uuid,
                    name = conflict.mine.name,
                    differences = conflict.differences,
                    mine = conflict.mine.version(),
                    theirs = conflict.theirs.version(),
                    canKeepBoth = conflict.copy != null,
                )
            }
            .also { described = comparison to it }
    }

    private companion object {
        const val MAX_DEPTH = 32
    }
}
