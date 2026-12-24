/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.tags

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.organization.R
import com.bobbyesp.docucraft.library.domain.model.LabelColor
import com.bobbyesp.docucraft.library.domain.model.Tag
import com.bobbyesp.docucraft.library.domain.repository.TagChange
import com.bobbyesp.docucraft.library.domain.repository.TagsRepository
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.selection.SelectionAction
import com.bobbyesp.docucraft.library.domain.selection.logSelectionUsed
import com.bobbyesp.docucraft.library.domain.usecase.ArrangeHomeSectionsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SaveTagUseCase
import com.bobbyesp.docucraft.library.domain.usecase.TagDocumentByNameUseCase
import com.bobbyesp.docucraft.library.ui.organization.NameError
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

sealed interface DocumentTagsIntent {
    data class Toggle(val tagUuid: String) : DocumentTagsIntent

    /** Creates the tag when none has this name. */
    data class AddByName(val name: String) : DocumentTagsIntent
}

/**
 * @property tags every tag, by name
 * @property assigned the uuids of the tags the document carries, or all the documents do
 * @property partly the uuids of the tags that only some of the documents carry
 */
data class DocumentTagsUiState(
    val tags: List<Tag> = emptyList(),
    val assigned: Set<String> = emptySet(),
    val partly: Set<String> = emptySet(),
    val isLoading: Boolean = true,
)

/** Which tags a document carries. Each tap is written at once. */
class DocumentTagsViewModel(
    private val documentUuid: String,
    private val tags: TagsRepository,
    private val tagByName: TagDocumentByNameUseCase,
) :
    BaseViewModel<DocumentTagsIntent, DocumentTagsUiState, Nothing>(
        initialState = DocumentTagsUiState()
    ) {

    init {
        launch {
            combine(tags.observeTags(), tags.observeTagsOf(documentUuid)) { all, assigned ->
                    DocumentTagsUiState(
                        tags = all,
                        assigned = assigned.mapTo(HashSet()) { it.uuid },
                        isLoading = false,
                    )
                }
                .collect { state -> setState { state } }
        }
    }

    override fun onHandleIntent(intent: DocumentTagsIntent) {
        when (intent) {
            is DocumentTagsIntent.Toggle ->
                launch {
                    if (intent.tagUuid in currentState.assigned) {
                        tags.untag(documentUuid, intent.tagUuid)
                    } else {
                        tags.tag(documentUuid, intent.tagUuid)
                    }
                }

            is DocumentTagsIntent.AddByName -> launch { tagByName(documentUuid, intent.name) }
        }
    }
}

/**
 * Which tags the selected documents carry. A tap puts a tag on all of them, or takes it off once
 * they all have it.
 */
class SelectionTagsViewModel(
    private val selection: DocumentSelection,
    private val tags: TagsRepository,
    private val tagByName: TagDocumentByNameUseCase,
    private val analytics: AnalyticsHelper,
) :
    BaseViewModel<DocumentTagsIntent, SelectionTagsUiState, Nothing>(
        initialState =
            SelectionTagsUiState(documentCount = selection.current.value?.uuids.orEmpty().size)
    ) {

    init {
        launch {
            selection.current
                .map { it?.uuids.orEmpty() }
                .distinctUntilChanged()
                .collectLatest { documents ->
                    combine(tags.observeTags(), tags.observeTagCounts(documents)) { all, counts ->
                            val (assigned, partly) =
                                counts.entries.partition { it.value == documents.size }
                            SelectionTagsUiState(
                                documentCount = documents.size,
                                tags =
                                    DocumentTagsUiState(
                                        tags = all,
                                        assigned = assigned.mapTo(HashSet()) { it.key },
                                        partly = partly.mapTo(HashSet()) { it.key },
                                        isLoading = false,
                                    ),
                            )
                        }
                        .collect { state -> setState { state } }
                }
        }
    }

    override fun onHandleIntent(intent: DocumentTagsIntent) {
        val documents = selection.uuids()
        when (intent) {
            is DocumentTagsIntent.Toggle ->
                launch {
                    val isOnAll = intent.tagUuid in currentState.tags.assigned
                    if (isOnAll) tags.untag(documents, intent.tagUuid)
                    else tags.tag(documents, intent.tagUuid)
                    analytics.logSelectionUsed(
                        if (isOnAll) SelectionAction.UNTAGGED else SelectionAction.TAGGED,
                        documents.size,
                    )
                }

            is DocumentTagsIntent.AddByName ->
                launch {
                    tagByName(documents, intent.name) ?: return@launch
                    analytics.logSelectionUsed(SelectionAction.TAGGED, documents.size)
                }
        }
    }

    private fun DocumentSelection.uuids(): List<String> = current.value?.uuids.orEmpty().toList()
}

/** @property documentCount how many documents are selected, none once the selection is over */
data class SelectionTagsUiState(
    val documentCount: Int = 0,
    val tags: DocumentTagsUiState = DocumentTagsUiState(),
)

sealed interface TagsIntent {
    data class Save(val name: String, val color: LabelColor?) : TagsIntent

    /** Clears the name error, because the name was typed in again. */
    data object NameEdited : TagsIntent

    /** Adds the tag's section at the end of Home's, or removes it. */
    data class SetShownInHome(val tagUuid: String, val shown: Boolean) : TagsIntent

    /** Moves a tag's section by [by] places, up when negative. */
    data class MoveSection(val tagUuid: String, val by: Int) : TagsIntent

    /** Deletes the tag, which the documents that carry it lose. */
    data object ConfirmDelete : TagsIntent
}

sealed interface TagsEffect {
    data object Close : TagsEffect

    /** The tag is gone, so every overlay standing on it closes. */
    data object CloseAll : TagsEffect
}

/**
 * @property homeSections the tags with a Home section, in Home's order
 * @property otherTags the rest, by name
 * @property tag the tag an overlay acts on, if any
 */
data class TagsUiState(
    val homeSections: List<Tag> = emptyList(),
    val otherTags: List<Tag> = emptyList(),
    val tag: Tag? = null,
    val isLoading: Boolean = true,
    val nameError: NameError? = null,
) {
    val isEmpty: Boolean
        get() = !isLoading && homeSections.isEmpty() && otherTags.isEmpty()
}

/**
 * Serves the list of tags and, when an overlay acts on one, that tag.
 *
 * @param tagUuid the tag acted on, or `null` for the list and for a tag being created
 */
class TagsViewModel(
    private val tagUuid: String?,
    private val tags: TagsRepository,
    private val saveTag: SaveTagUseCase,
    private val arrangeHomeSections: ArrangeHomeSectionsUseCase,
    private val stringProvider: StringProvider,
) : BaseViewModel<TagsIntent, TagsUiState, TagsEffect>(initialState = TagsUiState()) {

    private var wasLoaded = false

    init {
        launch {
            tags.observeTags().collect { found ->
                val acted = found.firstOrNull { it.uuid == tagUuid }
                setState {
                    copy(
                        homeSections =
                            found.filter { it.homePosition != null }.sortedBy { it.homePosition },
                        otherTags = found.filter { it.homePosition == null },
                        tag = acted,
                        isLoading = false,
                    )
                }
                if (tagUuid != null) {
                    if (acted != null) wasLoaded = true
                    else if (wasLoaded) sendEffect(TagsEffect.CloseAll)
                }
            }
        }
    }

    override fun onHandleIntent(intent: TagsIntent) {
        when (intent) {
            is TagsIntent.Save -> save(intent)
            TagsIntent.NameEdited -> setState { copy(nameError = null) }
            is TagsIntent.SetShownInHome ->
                launch {
                    arrangeHomeSections.setShown(intent.tagUuid, intent.shown)
                }

            is TagsIntent.MoveSection ->
                launch {
                    arrangeHomeSections.move(intent.tagUuid, intent.by)
                }

            TagsIntent.ConfirmDelete -> delete()
        }
    }

    private fun save(intent: TagsIntent.Save) = launch {
        when (saveTag(tagUuid, intent.name, intent.color)) {
            TagChange.Done -> sendEffect(TagsEffect.Close)
            TagChange.NameEmpty -> setState { copy(nameError = NameError.Empty) }
            TagChange.NameTaken -> setState { copy(nameError = NameError.Taken) }
            TagChange.NotFound -> sendEffect(TagsEffect.Close)
        }
    }

    // Closing is left to the observer in init, which sees the tag disappear.
    private fun delete() = launch {
        val tag = currentState.tag ?: return@launch
        tags.delete(tag.uuid)
        sendUiEvent(
            UiEvent.ShowMessage(
                stringProvider.get(R.string.tag_deleted),
                NotificationType.Success,
            )
        )
    }
}
