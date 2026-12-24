/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.selection

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.domain.sharing.DocumentSharer
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SetDocumentFavoriteUseCase
import com.bobbyesp.docucraft.library.testing.FakeDocumentsRepository
import com.bobbyesp.docucraft.library.testing.testDocument
import com.bobbyesp.scanner.ContentRef
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SelectionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val selection = DocumentSelection()
    private val documents =
        FakeDocumentsRepository(listOf(testDocument("one"), testDocument("two"), testDocument("x")))
    private val shared = mutableListOf<List<ContentRef>>()
    private val events = mutableListOf<AnalyticsEvent>()

    private fun viewModel(place: SelectionPlace = SelectionPlace.Library) =
        SelectionViewModel(
            place = place,
            selection = selection,
            observeDocuments = ObserveDocumentsUseCase(documents),
            setFavorite = SetDocumentFavoriteUseCase(documents),
            sharer =
                object : DocumentSharer {
                    override fun share(document: ContentRef) {
                        shared += listOf(document)
                    }

                    override fun shareAll(documents: List<ContentRef>) {
                        shared += documents
                    }
                },
            stringProvider = mockk<StringProvider>(relaxed = true),
            analytics =
                object : AnalyticsHelper {
                    override fun logEvent(event: AnalyticsEvent) {
                        events += event
                    }
                },
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun favorites() =
        listOf("one", "two", "x").filter {
            (documents.getDocument(it) as Document.Managed).isFavorite
        }

    @Test
    fun `the selection of one list does not show in another`() =
        runTest(testDispatcher) {
            val library = viewModel()
            val folder = viewModel(SelectionPlace.Folder("a"))

            library.onSendIntent(SelectionIntent.Toggle("one"))
            advanceUntilIdle()

            assertEquals(setOf("one"), library.state.value.selected)
            assertTrue(folder.state.value.selected.isEmpty())
        }

    @Test
    fun `the star marks them all, and takes the mark away once they all have it`() =
        runTest(testDispatcher) {
            documents.setFavorite("one", true)
            val viewModel = viewModel()
            viewModel.onSendIntent(SelectionIntent.SelectAll(listOf("one", "two")))
            advanceUntilIdle()
            assertFalse(viewModel.state.value.areAllFavorites)

            viewModel.onSendIntent(SelectionIntent.ToggleFavorite)
            advanceUntilIdle()
            assertEquals(listOf("one", "two"), favorites())
            assertTrue(viewModel.state.value.areAllFavorites)

            viewModel.onSendIntent(SelectionIntent.ToggleFavorite)
            advanceUntilIdle()
            assertEquals(emptyList<String>(), favorites())
            assertEquals(setOf("one", "two"), viewModel.state.value.selected)
        }

    @Test
    fun `sharing hands over every document at once and says how many`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.onSendIntent(SelectionIntent.SelectAll(listOf("one", "two")))

            viewModel.onSendIntent(SelectionIntent.Share)
            advanceUntilIdle()

            assertEquals(
                listOf(listOf("one", "two").map { documents.getDocument(it).location }),
                shared,
            )
            val event = events.single()
            assertEquals("selection_used", event.type)
            assertEquals(listOf("shared", "2"), event.extras.map { it.value })
        }
}
