/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.search.presentation

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.library.domain.search.SearchHit
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveNotFoundDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SearchDocumentsUseCase
import com.bobbyesp.docucraft.library.testing.FakeDocumentActivityRepository
import com.bobbyesp.docucraft.library.testing.FakeSearchIndex
import com.bobbyesp.docucraft.library.testing.testDocument
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

// The matching belongs to the search index and is not retested, so the fake matches on the title.
@OptIn(ExperimentalCoroutinesApi::class)
class DocumentSearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)
    private val documents = MutableStateFlow(listOf(document("Invoice"), document("Notes")))

    private val index = FakeSearchIndex { query ->
        documents.value
            .filter { it.title.orEmpty().contains(query, ignoreCase = true) }
            .map { SearchHit(documentUuid = it.uuid, score = 1.0, passage = null) }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun document(title: String) =
        testDocument(uuid = title.lowercase(), originalName = "$title.pdf", title = title)

    private fun createViewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        DocumentSearchViewModel(
            savedStateHandle = savedState,
            observeDocumentsUseCase =
                mockk<ObserveDocumentsUseCase>().also { every { it() } returns documents },
            searchDocumentsUseCase = SearchDocumentsUseCase(index),
            observeNotFoundDocuments =
                ObserveNotFoundDocumentsUseCase(FakeDocumentActivityRepository()),
            stringProvider = mockk<StringProvider>(relaxed = true),
            analyticsHelper = analyticsHelper,
            defaultDispatcher = testDispatcher,
        )

    // Home lists everything, so search with nothing typed shows a hint instead.
    @Test
    fun `an empty query has no results and is not searched`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            val state = viewModel.state.value
            assertTrue(state.results.isEmpty())
            assertFalse(state.hasNoMatches)
            assertTrue(index.queries.isEmpty())
        }

    @Test
    fun `a query finds its documents`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery("inv"))
            advanceUntilIdle()

            assertEquals(
                listOf("invoice"),
                viewModel.state.value.results.map { it.document.uuid },
            )
            assertEquals("inv", viewModel.state.value.resultsFor)
        }

    // Saying "no matches" before the results are in would flash it at every keystroke.
    @Test
    fun `no matches is only said once this query has been searched`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery("zzz"))
            assertFalse(viewModel.state.value.hasNoMatches)

            advanceUntilIdle()
            assertTrue(viewModel.state.value.hasNoMatches)
        }

    @Test
    fun `results follow the catalogue as it changes`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery("inv"))
            advanceUntilIdle()

            documents.value = documents.value + document("Invoice 2")
            advanceUntilIdle()

            assertEquals(
                listOf("invoice", "invoice 2"),
                viewModel.state.value.results.map { it.document.uuid },
            )
        }

    @Test
    fun `clearing the query empties the results`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery("inv"))
            advanceUntilIdle()

            viewModel.onSendIntent(DocumentSearchIntent.ClearQuery)
            advanceUntilIdle()

            assertEquals("", viewModel.state.value.query)
            assertTrue(viewModel.state.value.results.isEmpty())
        }

    @Test
    fun `the query survives process death`() =
        runTest(testDispatcher) {
            val savedState = SavedStateHandle()
            createViewModel(savedState).onSendIntent(DocumentSearchIntent.UpdateQuery("notes"))

            val restored = createViewModel(savedState)
            advanceUntilIdle()

            assertEquals("notes", restored.state.value.query)
            assertEquals(
                listOf("notes"),
                restored.state.value.results.map { it.document.uuid },
            )
        }

    // One or two letters are still being typed, so they are not counted yet.
    @Test
    fun `only queries of three or more letters are counted as searches`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()

            viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery("in"))
            viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery("inv"))

            verify(exactly = 1) {
                analyticsHelper.logEvent(match { it.type == AnalyticsEvent.Types.SEARCH_PERFORMED })
            }
        }
}
