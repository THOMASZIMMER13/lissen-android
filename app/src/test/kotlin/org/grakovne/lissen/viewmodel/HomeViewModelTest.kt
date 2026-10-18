package org.grakovne.lissen.viewmodel

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
  private val mediaChannel = mockk<LissenMediaProvider>(relaxed = true)
  private val preferences = mockk<LibraryPreferences>(relaxed = true)
  private val favoritesPreferences = mockk<FavoritesPreferences>(relaxed = true)
  private val announcements = mockk<AnnouncementBus>(relaxed = true)
  private val downloadStarter = mockk<DownloadStarter>(relaxed = true)

  private val favorites = MutableStateFlow<Set<String>>(emptySet())
  private var now = 0L

  private lateinit var viewModel: HomeViewModel

  private fun item(id: String): DetailedItem =
    mockk(relaxed = true) {
      every { this@mockk.id } returns id
      every { title } returns "Title $id"
      every { author } returns null
    }

  @BeforeEach
  fun setup() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    every { favoritesPreferences.favoritesFlow } returns favorites
    every { preferences.getPreferredLibrary() } returns Library(id = "lib", title = "Books", type = LibraryType.LIBRARY)
    coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Success(emptyList())
    coEvery { mediaChannel.fetchRecentlyAddedBooks(any()) } returns OperationResult.Success(emptyList())
    coEvery { mediaChannel.fetchBook(any(), any()) } answers { OperationResult.Success(item(firstArg())) }

    viewModel = HomeViewModel(mediaChannel, preferences, favoritesPreferences, announcements, downloadStarter)
    viewModel.clock = { now }
  }

  @AfterEach
  fun teardown() {
    Dispatchers.resetMain()
  }

  @Nested
  inner class Freshness {
    @Test
    fun `a tab switch within the freshness window does not reload`() {
      viewModel.refresh()
      now += 30_000
      viewModel.refresh()

      coVerify(exactly = 1) { mediaChannel.fetchRecentListenedBooks("lib") }
    }

    @Test
    fun `an older load is reloaded on the next visit`() {
      viewModel.refresh()
      now += HOME_FRESHNESS_MS
      viewModel.refresh()

      coVerify(exactly = 2) { mediaChannel.fetchRecentListenedBooks("lib") }
    }

    @Test
    fun `a failed load is retried at once`() {
      coEvery { mediaChannel.fetchRecentlyAddedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)
      viewModel.refresh()
      viewModel.refresh()

      coVerify(exactly = 2) { mediaChannel.fetchRecentListenedBooks("lib") }
    }

    @Test
    fun `another library is loaded at once`() {
      viewModel.refresh()
      every { preferences.getPreferredLibrary() } returns Library(id = "podcasts", title = "Podcasts", type = LibraryType.PODCAST)
      viewModel.refresh()

      coVerify(exactly = 1) { mediaChannel.fetchRecentListenedBooks("podcasts") }
    }
  }

  @Nested
  inner class ForcedRefresh {
    @Test
    fun `the Refresh button reloads and says it`() {
      viewModel.refresh()
      viewModel.refresh(force = true)

      coVerify(exactly = 2) { mediaChannel.fetchRecentListenedBooks("lib") }
      verify { announcements.announce(R.string.announcement_home_refreshed) }
    }

    @Test
    fun `a failed forced reload says so`() {
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)

      viewModel.refresh(force = true)

      verify { announcements.announce(R.string.announcement_home_refresh_failed) }
    }

    @Test
    fun `an automatic reload stays silent`() {
      viewModel.refresh()

      verify(exactly = 0) { announcements.announce(any(), *anyVararg()) }
    }
  }

  @Nested
  inner class Favorites {
    @Test
    fun `adding a favorite fetches only that one, in the user's order`() {
      favorites.value = linkedSetOf("a", "b")
      favorites.value = linkedSetOf("a", "b", "c")

      coVerify(exactly = 1) { mediaChannel.fetchBook("a", any()) }
      coVerify(exactly = 1) { mediaChannel.fetchBook("c", any()) }
      assertEquals(listOf("a", "b", "c"), viewModel.favoriteBooks.value.map { it.id })
    }

    @Test
    fun `removing a favorite fetches nothing`() {
      favorites.value = linkedSetOf("a", "b")
      favorites.value = linkedSetOf("b")

      coVerify(exactly = 1) { mediaChannel.fetchBook("b", any()) }
      assertEquals(listOf("b"), viewModel.favoriteBooks.value.map { it.id })
    }

    @Test
    fun `a favorite that failed to load is retried next time`() {
      coEvery { mediaChannel.fetchBook("a", any()) } returns OperationResult.Error(OperationError.NetworkError)
      favorites.value = linkedSetOf("a")
      assertTrue(viewModel.favoriteBooks.value.isEmpty())

      coEvery { mediaChannel.fetchBook("a", any()) } returns OperationResult.Success(item("a"))
      favorites.value = linkedSetOf("a", "b")

      coVerify(exactly = 2) { mediaChannel.fetchBook("a", any()) }
      assertFalse(viewModel.favoriteBooks.value.isEmpty())
    }
  }

  @Nested
  inner class Rule {
    @Test
    fun `nothing reloads on top of a load in progress, even when forced`() {
      assertFalse(shouldRefresh(lastSuccessAt = null, now = 0, lastFailed = true, loading = true, force = true))
    }

    @Test
    fun `fresh data is kept, stale data is reloaded`() {
      assertFalse(shouldRefresh(lastSuccessAt = 0, now = HOME_FRESHNESS_MS - 1, lastFailed = false, loading = false, force = false))
      assertTrue(shouldRefresh(lastSuccessAt = 0, now = HOME_FRESHNESS_MS, lastFailed = false, loading = false, force = false))
    }
  }
}
