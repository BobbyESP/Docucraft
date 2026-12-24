/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation.viewmodel

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.feature.home.presentation.contract.HomeIntent
import com.bobbyesp.docucraft.feature.home.presentation.contract.HomeStatus
import com.bobbyesp.docucraft.library.domain.SortOption
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.RecentDocument
import com.bobbyesp.docucraft.library.domain.model.Tag
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveHomeSectionsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveLibraryUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveNotFoundDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveRecentDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ProcessDocumentsUseCase
import com.bobbyesp.docucraft.library.testing.FakeDocumentActivityRepository
import com.bobbyesp.docucraft.library.testing.FakeFoldersRepository
import com.bobbyesp.docucraft.library.testing.FakeTagsRepository
import com.bobbyesp.docucraft.library.testing.testDocument
import com.bobbyesp.docucraft.library.testing.testFolder
import com.bobbyesp.docucraft.library.testing.testLinkedDocument
import com.bobbyesp.docucraft.library.testing.testRecent
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fakeDocument(uuid: String = "doc-1") =
        testDocument(uuid = uuid, originalName = "$uuid.pdf", title = "Title $uuid", pageCount = 3)

    private fun createViewModel(
        documents: Flow<List<Document.Managed>> = flowOf(emptyList()),
        recents: List<RecentDocument> = emptyList(),
        folders: FakeFoldersRepository = FakeFoldersRepository(),
        tags: FakeTagsRepository = FakeTagsRepository(),
    ): HomeViewModel {
        val observeDocumentsUseCase: ObserveDocumentsUseCase = mockk()
        val stringProvider: StringProvider = mockk(relaxed = true)

        every { observeDocumentsUseCase() } returns documents
        // The whole library comes from one flow and a tag narrows it through the tags.
        val observeLibraryUseCase: ObserveLibraryUseCase = mockk()
        every { observeLibraryUseCase(any()) } answers
            {
                val wanted = firstArg<Set<String>>()
                if (wanted.isEmpty()) documents else tags.observeDocumentsWithAll(wanted.toList())
            }
        every { stringProvider.getError(any<Throwable>()) } returns "Something went wrong"
        every { stringProvider.get(any(), *anyVararg()) } returns "Something went wrong"

        return HomeViewModel(
            selection = DocumentSelection(),
            observeDocumentsUseCase = observeDocumentsUseCase,
            observeRecentDocumentsUseCase =
                ObserveRecentDocumentsUseCase(FakeDocumentActivityRepository(recents)),
            observeLibraryUseCase = observeLibraryUseCase,
            observeHomeSectionsUseCase = ObserveHomeSectionsUseCase(folders, tags),
            tags = tags,
            observeNotFoundDocuments =
                ObserveNotFoundDocumentsUseCase(FakeDocumentActivityRepository()),
            processDocumentsUseCase = ProcessDocumentsUseCase(),
            stringProvider = stringProvider,
            analyticsHelper = analyticsHelper,
            defaultDispatcher = testDispatcher,
        )
    }

    // Collects with an unconfined dispatcher because `advanceUntilIdle` does not wait for work in
    // the background scope, so a collector queued on the test dispatcher could miss messages.
    private fun TestScope.collectEvents(viewModel: HomeViewModel, events: MutableList<UiEvent>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.defaultEvents.toList(events)
        }
    }

    @Test
    fun `Home shows the pinned folders and the sections of the chosen tags`() =
        runTest(testDispatcher) {
            val document = fakeDocument()
            val viewModel =
                createViewModel(
                    documents = flowOf(listOf(document)),
                    folders =
                        FakeFoldersRepository(
                            folders =
                                listOf(
                                    testFolder("pinned", pinnedAtEpochMillis = 1),
                                    testFolder("no"),
                                )
                        ),
                    tags =
                        FakeTagsRepository(
                            tags =
                                listOf(
                                    Tag("shown", "Shown", color = null, homePosition = 0),
                                    Tag("hidden", "Hidden", color = null, homePosition = null),
                                ),
                            documents = listOf(document),
                            assignments = mapOf(document.uuid to setOf("shown")),
                        ),
                )
            advanceUntilIdle()

            val state = viewModel.state.value
            assertEquals(listOf("pinned"), state.pinnedFolders.map { it.uuid })
            assertEquals(listOf("shown"), state.tagSections.map { it.tag.uuid })
            assertEquals(listOf(document), state.tagSections.single().documents)
            assertEquals(2, state.tags.size)
        }

    @Test
    fun `the list is narrowed down to favorites and to a tag, and cleared keeping its order`() =
        runTest(testDispatcher) {
            val favorite = fakeDocument("fav").copy(isFavorite = true)
            val tagged = fakeDocument("tagged")
            val viewModel =
                createViewModel(
                    documents = flowOf(listOf(favorite, tagged)),
                    tags =
                        FakeTagsRepository(
                            tags = listOf(Tag("t", "T", color = null, homePosition = null)),
                            documents = listOf(favorite, tagged),
                            assignments = mapOf("tagged" to setOf("t")),
                        ),
                )
            advanceUntilIdle()

            viewModel.onSendIntent(HomeIntent.ToggleFavoritesFilter)
            advanceUntilIdle()
            assertEquals(listOf("fav"), viewModel.state.value.visibleDocuments.map { it.uuid })

            // A tag's section leaves only that tag, whatever was chosen before.
            viewModel.onSendIntent(HomeIntent.ShowOnlyTag("t"))
            advanceUntilIdle()
            assertEquals(listOf("tagged"), viewModel.state.value.visibleDocuments.map { it.uuid })
            assertTrue(viewModel.state.value.hasDocuments)

            viewModel.onSendIntent(HomeIntent.ApplySort(SortOption.NameAsc))
            viewModel.onSendIntent(HomeIntent.ClearFilters)
            advanceUntilIdle()
            assertEquals(2, viewModel.state.value.visibleDocuments.size)
            assertEquals(SortOption.NameAsc, viewModel.state.value.filterOptions.sortBy)
        }

    @Test
    fun `a tag that is deleted stops narrowing the list down`() =
        runTest(testDispatcher) {
            val document = fakeDocument()
            val tags =
                FakeTagsRepository(tags = listOf(Tag("t", "T", color = null, homePosition = null)))
            val viewModel = createViewModel(documents = flowOf(listOf(document)), tags = tags)
            advanceUntilIdle()

            viewModel.onSendIntent(HomeIntent.ToggleTagFilter("t"))
            advanceUntilIdle()
            assertTrue(viewModel.state.value.visibleDocuments.isEmpty())

            tags.delete("t")
            advanceUntilIdle()

            assertTrue(viewModel.state.value.filterOptions.tagUuids.isEmpty())
            assertEquals(listOf(document), viewModel.state.value.visibleDocuments)
        }

    @Test
    fun `loads documents into Idle state`() =
        runTest(testDispatcher) {
            val documents = listOf(fakeDocument())
            val viewModel = createViewModel(documents = flowOf(documents))

            advanceUntilIdle()

            val state = viewModel.state.value
            assertEquals(HomeStatus.Idle, state.status)
            assertEquals(documents, state.visibleDocuments)
            assertTrue(state.hasDocuments)
        }

    @Test
    fun `failure while observing documents surfaces Error status`() =
        runTest(testDispatcher) {
            val viewModel =
                createViewModel(documents = flow { throw IllegalStateException("boom") })

            advanceUntilIdle()

            val status = viewModel.state.value.status
            assertTrue(status is HomeStatus.Error)
            assertEquals("Something went wrong", (status as HomeStatus.Error).message)
        }

    // With a handful of documents the list shows them all, so a shelf would repeat it.
    @Test
    fun `a small library has no recents`() =
        runTest(testDispatcher) {
            val documents = List(3) { fakeDocument(uuid = "doc-$it") }
            val viewModel =
                createViewModel(
                    documents = flowOf(documents),
                    recents = documents.map { testRecent(it) },
                )

            advanceUntilIdle()

            assertTrue(viewModel.state.value.recentDocuments.isEmpty())
        }

    @Test
    fun `recents are the documents used last, in that order and capped`() =
        runTest(testDispatcher) {
            val documents = List(12) { fakeDocument(uuid = "doc-$it") }
            val usedLast = listOf(5, 0, 11, 3, 8, 1, 9, 2, 7, 4).map { documents[it] }
            val viewModel =
                createViewModel(
                    documents = flowOf(documents),
                    recents = usedLast.map { testRecent(it) },
                )

            advanceUntilIdle()

            assertEquals(
                listOf(5, 0, 11, 3, 8, 1, 9, 2).map { "doc-$it" },
                viewModel.state.value.recentDocuments.map { it.document.uuid },
            )
        }

    // The list never shows another app's document, so the shelf is the only way back to it.
    @Test
    fun `a document of another app is on the shelf however small the library`() =
        runTest(testDispatcher) {
            val linked = testLinkedDocument()
            val viewModel =
                createViewModel(
                    documents = flowOf(listOf(fakeDocument())),
                    recents = listOf(testRecent(linked), testRecent(fakeDocument())),
                )

            advanceUntilIdle()

            assertEquals(
                listOf(linked.uuid, "doc-1"),
                viewModel.state.value.recentDocuments.map { it.document.uuid },
            )
        }

    @Test
    fun `ApplySort updates the active sort option`() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.onSendIntent(HomeIntent.ApplySort(SortOption.NameAsc))

            assertEquals(SortOption.NameAsc, viewModel.state.value.filterOptions.sortBy)
        }
}
