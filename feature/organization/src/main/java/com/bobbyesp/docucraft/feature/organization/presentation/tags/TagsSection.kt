/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.tags

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.DeleteTag
import com.bobbyesp.docucraft.core.navigation.keys.DocumentTags
import com.bobbyesp.docucraft.core.navigation.keys.ManageTags
import com.bobbyesp.docucraft.core.navigation.keys.SelectionTags
import com.bobbyesp.docucraft.core.navigation.keys.TagEditor
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy
import com.bobbyesp.docucraft.feature.organization.R
import com.bobbyesp.docucraft.feature.organization.di.TagRef
import com.bobbyesp.docucraft.feature.organization.presentation.OnTextEdited
import com.bobbyesp.docucraft.library.domain.model.LabelColor
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** The tags list is a screen, and the document's tags and what is done to one are overlays. */
fun EntryProviderScope<NavKey>.tagsSection(navigator: Navigator) {
    entry<DocumentTags>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel: DocumentTagsViewModel = koinViewModel { parametersOf(key.documentUuid) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        // What is being typed, not what the document carries.
        val query = rememberTextFieldState()

        DocumentTagsForm(
            state = state,
            query = query,
            onToggle = { viewModel.onSendIntent(DocumentTagsIntent.Toggle(it)) },
            onAddByName = {
                viewModel.onSendIntent(DocumentTagsIntent.AddByName(query.text.toString()))
                query.clearText()
            },
            onDismiss = navigator::goBack,
        )
    }

    entry<SelectionTags>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel: SelectionTagsViewModel = koinViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()

        // The selection does not outlive the process, and this destination does.
        if (state.documentCount == 0) {
            LaunchedEffect(Unit) { navigator.removeDestination(key) }
            return@entry
        }
        val query = rememberTextFieldState()

        DocumentTagsForm(
            state = state.tags,
            query = query,
            onToggle = { viewModel.onSendIntent(DocumentTagsIntent.Toggle(it)) },
            onAddByName = {
                viewModel.onSendIntent(DocumentTagsIntent.AddByName(query.text.toString()))
                query.clearText()
            },
            onDismiss = navigator::goBack,
            description = stringResource(R.string.selection_tags_desc, state.documentCount),
        )
    }

    entry<ManageTags> { key ->
        val viewModel = tagsViewModel(key, tagUuid = null, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()

        ManageTagsScreen(
            uiState = state,
            onAction = viewModel::onSendIntent,
            onBack = navigator::goBack,
            onEditTag = { uuid -> navigator.goTo(TagEditor(uuid)) },
            onCreateTag = { navigator.goTo(TagEditor()) },
        )
    }

    entry<TagEditor>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = tagsViewModel(key, key.tagUuid, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        if (state.isLoading) return@entry
        val tag = state.tag
        // The tag this key names is gone, so the overlay is about to close.
        if (key.tagUuid != null && tag == null) return@entry

        val name = rememberTextFieldState(tag?.name.orEmpty())
        OnTextEdited(name) { viewModel.onSendIntent(TagsIntent.NameEdited) }
        var colorKey by rememberSaveable { mutableStateOf(tag?.color) }

        TagEditorForm(
            isNew = tag == null,
            name = name,
            color = LabelColor.of(colorKey),
            nameError = state.nameError,
            onColorChange = { colorKey = it?.key },
            onDelete = { tag?.let { navigator.goTo(DeleteTag(it.uuid)) } },
            onDismiss = navigator::goBack,
            onConfirm = {
                viewModel.onSendIntent(
                    TagsIntent.Save(name.text.toString(), LabelColor.of(colorKey))
                )
            },
        )
    }

    entry<DeleteTag>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = tagsViewModel(key, key.tagUuid, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val tag = state.tag ?: return@entry

        DeleteTagForm(
            tag = tag,
            onDismiss = navigator::goBack,
            onConfirm = { viewModel.onSendIntent(TagsIntent.ConfirmDelete) },
        )
    }
}

@Composable
private fun tagsViewModel(entry: NavKey, tagUuid: String?, navigator: Navigator): TagsViewModel {
    val viewModel: TagsViewModel = koinViewModel { parametersOf(TagRef(tagUuid)) }
    val currentNavigator by rememberUpdatedState(navigator)

    ShowMessages(viewModel.defaultEvents)
    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                TagsEffect.Close -> currentNavigator.removeDestination(entry)

                // The tag is gone, so the confirmation closes with the form it came from.
                TagsEffect.CloseAll ->
                    currentNavigator.goBackWhile { it is TagEditor || it is DeleteTag }
            }
        }
    }

    return viewModel
}
