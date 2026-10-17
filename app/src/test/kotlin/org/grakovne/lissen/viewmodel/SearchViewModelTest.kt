package org.grakovne.lissen.viewmodel

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryType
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

  private val dune = Book(id = "b1", subtitle = null, series = null, title = "Dune", author = "Frank Herbert")

  private lateinit var viewModel: SearchViewModel

  @BeforeEach
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    every { preferences.getPreferredLibrary() } returns Library(id = "lib", title = "Books", type = LibraryType.LIBRARY)
    viewModel = SearchViewModel(mediaChannel, preferences, favoritesPreferences, announcements)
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

      assertEquals(SearchUiState.Results(listOf(HomeShelfItem("b1", "Dune", "Frank Herbert"))), state)
    }

    @Test
    fun `no book is an empty result naming the query`() {
      assertEquals(SearchUiState.Empty("dune"), searchState("dune", OperationResult.Success(emptyList())))
    }

    @Test
    fun `a failure is an error`() {
      assertEquals(SearchUiState.Error, searchState("dune", OperationResult.Error(OperationError.NetworkError)))
    }
  }

  @Nested
  inner class Typing {
    @Test
    fun `typing shows loading then the results`() =
      runTest(testDispatcher) {
        coEvery { mediaChannel.searchBooks("lib", "dune", any()) } returns OperationResult.Success(listOf(dune))

        viewModel.onQueryChange("dune")
        assertEquals(SearchUiState.Loading, viewModel.state.value)

        advanceUntilIdle()
        assertEquals(SearchUiState.Results(listOf(HomeShelfItem("b1", "Dune", "Frank Herbert"))), viewModel.state.value)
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
}
