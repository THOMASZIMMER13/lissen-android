package org.grakovne.lissen.viewmodel

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.content.search.IndexedEntry
import org.grakovne.lissen.content.search.MatchField
import org.grakovne.lissen.content.search.SearchIndexRepository
import org.grakovne.lissen.content.search.SearchIndexState
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.SearchEntry
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
  private val testDispatcher = StandardTestDispatcher()
  private val mediaChannel = mockk<LissenMediaProvider>(relaxed = true)
  private val preferences = mockk<LibraryPreferences>(relaxed = true)
  private val favoritesPreferences = mockk<FavoritesPreferences>(relaxed = true)
  private val announcements = mockk<AnnouncementBus>(relaxed = true)
  private val searchIndex = mockk<SearchIndexRepository>(relaxed = true)
  private val downloadStarter = mockk<DownloadStarter>(relaxed = true)
  private val indexState = MutableStateFlow<SearchIndexState>(SearchIndexState.Failed)

  private val dune = Book(id = "b1", subtitle = null, series = null, title = "Dune", author = "Frank Herbert")
  private val duneResult = SearchResultItem(id = "b1", title = "Dune", author = "Frank Herbert")

  private val indexedLibrary =
    listOf(
      SearchEntry("t1", "Just One Damned Thing After Another", author = "Jodi Taylor"),
      SearchEntry("t2", "A Second Chance", author = "Jodi Taylor"),
      SearchEntry("k1", "Shining", author = "Stephen King"),
    ).map(::IndexedEntry)

  private lateinit var viewModel: SearchViewModel

  private fun createViewModel() =
    SearchViewModel(mediaChannel, preferences, favoritesPreferences, announcements, searchIndex, downloadStarter).also {
      it.computation = testDispatcher
    }

  @BeforeEach
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    every { preferences.getPreferredLibrary() } returns Library(id = "lib", title = "Books", type = LibraryType.LIBRARY)
    every { preferences.isForceCache() } returns false
    every { searchIndex.state } returns indexState
    viewModel = createViewModel()
  }

  @AfterEach
  fun teardown() {
    Dispatchers.resetMain()
  }

  @Nested
  inner class FinishedSearch {
    @Test
    fun `books become results`() {
      val state = searchState("dune", OperationResult.Success(listOf(dune)))

      assertEquals(SearchUiState.Results(listOf(duneResult), total = 1), state)
    }

    @Test
    fun `no book is an empty result naming the query`() {
      assertEquals(SearchUiState.Empty("dune"), searchState("dune", OperationResult.Success(emptyList())))
    }

    @Test
    fun `a failure is an error`() {
      assertEquals(SearchUiState.Error, searchState("dune", OperationResult.Error(OperationError.NetworkError)))
    }

    @Test
    fun `the preparation progress moves by quarters`() {
      assertEquals(0, quarter(24))
      assertEquals(25, quarter(49))
      assertEquals(100, quarter(100))
    }
  }

  @Nested
  inner class ServerFallback {
    // the index could not be built: the server search is used, as before

    @Test
    fun `typing shows loading then the results`() =
      runTest(testDispatcher) {
        coEvery { mediaChannel.searchBooks("lib", "dune", any()) } returns OperationResult.Success(listOf(dune))

        viewModel.onQueryChange("dune")
        assertEquals(SearchUiState.Loading, viewModel.state.value)

        advanceUntilIdle()
        assertEquals(SearchUiState.Results(listOf(duneResult), total = 1), viewModel.state.value)
      }

    @Test
    fun `a search with no result is empty, not idle`() =
      runTest(testDispatcher) {
        coEvery { mediaChannel.searchBooks(any(), any(), any()) } returns OperationResult.Success(emptyList())

        viewModel.onQueryChange("zzz")
        advanceUntilIdle()

        assertEquals(SearchUiState.Empty("zzz"), viewModel.state.value)
      }

    @Test
    fun `a failed search is an error`() =
      runTest(testDispatcher) {
        coEvery { mediaChannel.searchBooks(any(), any(), any()) } returns OperationResult.Error(OperationError.NetworkError)

        viewModel.onQueryChange("dune")
        advanceUntilIdle()

        assertEquals(SearchUiState.Error, viewModel.state.value)
      }

    @Test
    fun `no preferred library is an error`() =
      runTest(testDispatcher) {
        every { preferences.getPreferredLibrary() } returns null

        viewModel.onQueryChange("dune")
        advanceUntilIdle()

        assertEquals(SearchUiState.Error, viewModel.state.value)
      }

    @Test
    fun `clearing the field goes back to idle`() =
      runTest(testDispatcher) {
        coEvery { mediaChannel.searchBooks(any(), any(), any()) } returns OperationResult.Success(listOf(dune))
        viewModel.onQueryChange("dune")
        advanceUntilIdle()

        viewModel.onQueryChange("")

        assertEquals(SearchUiState.Idle, viewModel.state.value)
      }
  }

  @Nested
  inner class Index {
    @Test
    fun `the index of the library is prepared when the tab opens`() =
      runTest(testDispatcher) {
        advanceUntilIdle()

        coVerify { searchIndex.prepare("lib") }
      }

    @Test
    fun `an author name finds every book of the author, with the reason`() =
      runTest(testDispatcher) {
        indexState.value = SearchIndexState.Ready(indexedLibrary)

        viewModel.onQueryChange("taylor")
        advanceUntilIdle()

        val results = viewModel.state.value as SearchUiState.Results
        assertEquals(2, results.total)
        assertEquals(setOf("t1", "t2"), results.items.map { it.id }.toSet())
        assertEquals(MatchField.AUTHOR, results.items.first().matchField)
        assertEquals("Jodi Taylor", results.items.first().matchText)
        coVerify(exactly = 0) { mediaChannel.searchBooks(any(), any(), any()) }
      }

    @Test
    fun `a query typed while the index is prepared runs once it is ready`() =
      runTest(testDispatcher) {
        indexState.value = SearchIndexState.Building(percent = 30)

        viewModel.onQueryChange("king")
        advanceUntilIdle()
        assertEquals(SearchUiState.Preparing(25), viewModel.state.value)

        indexState.value = SearchIndexState.Building(percent = 80)
        advanceUntilIdle()
        assertEquals(SearchUiState.Preparing(75), viewModel.state.value)

        indexState.value = SearchIndexState.Ready(indexedLibrary)
        advanceUntilIdle()
        assertEquals(listOf("k1"), (viewModel.state.value as SearchUiState.Results).items.map { it.id })
      }

    @Test
    fun `downloaded-only mode searches the downloaded books, not the index`() =
      runTest(testDispatcher) {
        every { preferences.isForceCache() } returns true
        indexState.value = SearchIndexState.Ready(indexedLibrary)
        coEvery { mediaChannel.searchBooks("lib", "taylor", any()) } returns OperationResult.Success(emptyList())

        viewModel.onQueryChange("taylor")
        advanceUntilIdle()

        assertEquals(SearchUiState.Empty("taylor"), viewModel.state.value)
      }

    @Test
    fun `a result can be downloaded, the same way as from Home`() =
      runTest(testDispatcher) {
        viewModel.download("t1")
        advanceUntilIdle()

        coVerify { downloadStarter.quickDownload("t1") }
      }

    @Test
    fun `the user can rebuild the index of a books library`() =
      runTest(testDispatcher) {
        viewModel.rebuildIndex()
        advanceUntilIdle()

        coVerify { searchIndex.rebuild("lib") }
      }
  }
}
