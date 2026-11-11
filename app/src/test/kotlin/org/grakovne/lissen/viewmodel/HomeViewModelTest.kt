package org.grakovne.lissen.viewmodel

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import org.grakovne.lissen.content.home.HomeSnapshot
import org.grakovne.lissen.content.home.HomeSnapshotStore
import org.grakovne.lissen.content.home.SnapshotBook
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.RecentBook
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
  private val snapshots = mockk<HomeSnapshotStore>(relaxed = true)

  // kept to move virtual time forward in the timeout tests
  private val mainDispatcher = UnconfinedTestDispatcher()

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
    Dispatchers.setMain(mainDispatcher)
    every { favoritesPreferences.favoritesFlow } returns favorites
    every { preferences.getPreferredLibrary() } returns Library(id = "lib", title = "Books", type = LibraryType.LIBRARY)
    coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Success(emptyList())
    coEvery { mediaChannel.fetchRecentlyAddedBooks(any()) } returns OperationResult.Success(emptyList())
    coEvery { mediaChannel.fetchBook(any(), any()) } answers { OperationResult.Success(item(firstArg())) }
    coEvery { mediaChannel.fetchDownloadedRecentBooks(any()) } returns OperationResult.Success(emptyList())
    coEvery { mediaChannel.fetchDownloadedBooks(any()) } returns OperationResult.Success(emptyList())

    coEvery { snapshots.load(any()) } returns null
    viewModel = newViewModel()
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
    fun `a failed forced reload says Home is offline`() {
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)

      viewModel.refresh(force = true)

      verify { announcements.announce(R.string.announcement_home_offline) }
    }

    @Test
    fun `an automatic reload stays silent`() {
      viewModel.refresh()

      verify(exactly = 0) { announcements.announce(any(), *anyVararg()) }
    }
  }

  private fun newViewModel() =
    HomeViewModel(mediaChannel, preferences, favoritesPreferences, announcements, downloadStarter, snapshots).also {
      it.clock = { now }
    }

  @Nested
  inner class SavedHome {
    private val saved =
      HomeSnapshot(
        libraryId = "lib",
        continueListening = listOf(SnapshotBook("r1", "Dune", "Frank Herbert", listenedPercentage = 42)),
        newBooks = listOf(SnapshotBook("n1", "Shining", "Stephen King")),
        favorites = listOf(SnapshotBook("f1", "Ça", "Stephen King")),
      )

    @Test
    fun `the last Home is shown at once, before the server answers`() {
      coEvery { snapshots.load("lib") } returns saved
      coEvery { mediaChannel.fetchBook(any(), any()) } returns OperationResult.Error(OperationError.NetworkError)
      favorites.value = linkedSetOf("f1")

      val launched = newViewModel()

      assertEquals(listOf("r1"), launched.continueListening.value.map { it.id })
      assertEquals(listOf("n1"), launched.newBooks.value.map { it.id })
      // a saved favorite stays shown even though the server cannot be asked about it
      assertEquals(listOf("f1"), launched.favoriteBooks.value.map { it.id })
    }

    @Test
    fun `the server's Home replaces it and is saved for the next launch`() {
      coEvery { snapshots.load("lib") } returns saved
      val launched = newViewModel()

      launched.refresh()

      assertTrue(launched.continueListening.value.isEmpty())
      coVerify { snapshots.save(match { it.libraryId == "lib" && it.continueListening.isEmpty() }) }
    }

    @Test
    fun `nothing is saved when the server does not answer`() {
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)

      viewModel.refresh()

      coVerify(exactly = 0) { snapshots.save(any()) }
    }

    @Test
    fun `offline, the downloaded books replace the saved Home`() {
      coEvery { snapshots.load("lib") } returns saved
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)
      val launched = newViewModel()

      launched.refresh()

      assertTrue(launched.offline.value)
      assertTrue(launched.continueListening.value.isEmpty())
      assertTrue(launched.newBooks.value.isEmpty())
    }
  }

  @Nested
  inner class ContinueListeningActions {
    private val started =
      RecentBook(
        id = "r1",
        title = "Started by mistake",
        subtitle = null,
        author = "A",
        listenedPercentage = 3,
        listenedLastUpdate = 1L,
      )

    @BeforeEach
    fun inProgress() {
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Success(listOf(started))
      viewModel.refresh()
    }

    @Test
    fun `a removed book leaves the shelf and it is said`() {
      coEvery { mediaChannel.removeFromContinueListening("r1") } returns OperationResult.Success(Unit)

      viewModel.removeFromContinueListening("r1")

      assertTrue(viewModel.continueListening.value.isEmpty())
      verify { announcements.announce(R.string.announcement_removed_from_continue_listening, "Started by mistake") }
    }

    @Test
    fun `a book marked finished leaves the shelf and it is said`() {
      coEvery { mediaChannel.markAsFinished("r1") } returns OperationResult.Success(Unit)

      viewModel.markAsFinished("r1")

      assertTrue(viewModel.continueListening.value.isEmpty())
      verify { announcements.announce(R.string.announcement_marked_as_finished, "Started by mistake") }
    }

    @Test
    fun `without the server nothing changes and that is said`() {
      coEvery { mediaChannel.removeFromContinueListening("r1") } returns OperationResult.Error(OperationError.NetworkError)

      viewModel.removeFromContinueListening("r1")

      assertEquals(listOf("r1"), viewModel.continueListening.value.map { it.id })
      verify { announcements.announce(R.string.announcement_continue_listening_update_failed) }
    }

    @Test
    fun `the actions are offered for a books library only`() {
      assertTrue(viewModel.canUpdateContinueListening())

      every { preferences.getPreferredLibrary() } returns Library(id = "pod", title = "Podcasts", type = LibraryType.PODCAST)
      assertFalse(viewModel.canUpdateContinueListening())
    }
  }

  @Nested
  inner class Offline {
    private val downloaded =
      listOf(
        Book(id = "d1", subtitle = null, series = null, title = "Downloaded one", author = "A"),
        Book(id = "d2", subtitle = null, series = null, title = "Downloaded two", author = "B"),
      )

    @BeforeEach
    fun serverOutOfReach() {
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)
      coEvery { mediaChannel.fetchRecentlyAddedBooks(any()) } returns OperationResult.Error(OperationError.NetworkError)
      coEvery { mediaChannel.fetchDownloadedBooks("lib") } returns OperationResult.Success(downloaded)
    }

    @Test
    fun `without the server Home shows the downloaded books, not an error`() {
      viewModel.refresh()

      assertTrue(viewModel.offline.value)
      assertFalse(viewModel.loadFailed.value)
      assertEquals(listOf("d1", "d2"), viewModel.newBooks.value.map { it.id })
    }

    @Test
    fun `the downloaded favorites are shown offline`() {
      // the server cannot resolve any favorite: they come from the downloads, or not at all
      coEvery { mediaChannel.fetchBook(any(), any()) } returns OperationResult.Error(OperationError.NetworkError)
      favorites.value = linkedSetOf("d2", "not-downloaded")
      assertTrue(viewModel.favoriteBooks.value.isEmpty())

      viewModel.refresh()

      assertEquals(listOf("d2"), viewModel.favoriteBooks.value.map { it.id })
    }

    @Test
    fun `the switch to offline is said once, not at every visit`() {
      viewModel.refresh()
      viewModel.refresh()

      verify(exactly = 1) { announcements.announce(R.string.announcement_home_offline) }
    }

    @Test
    fun `a server that does not answer in time is treated as offline`() {
      // a server switched off behind a reachable address: the connection hangs
      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } coAnswers {
        delay(60_000)
        OperationResult.Success(emptyList())
      }
      coEvery { mediaChannel.fetchRecentlyAddedBooks(any()) } coAnswers {
        delay(60_000)
        OperationResult.Success(emptyList())
      }

      viewModel.refresh()
      mainDispatcher.scheduler.advanceTimeBy(HOME_SERVER_TIMEOUT_MS - 1)
      assertFalse(viewModel.offline.value)

      mainDispatcher.scheduler.advanceTimeBy(2)
      mainDispatcher.scheduler.runCurrent()
      assertTrue(viewModel.offline.value)
      assertEquals(listOf("d1", "d2"), viewModel.newBooks.value.map { it.id })
    }

    @Test
    fun `back online, Home leaves the offline mode`() {
      viewModel.refresh()

      coEvery { mediaChannel.fetchRecentListenedBooks(any()) } returns OperationResult.Success(emptyList())
      coEvery { mediaChannel.fetchRecentlyAddedBooks(any()) } returns OperationResult.Success(emptyList())
      viewModel.refresh()

      assertFalse(viewModel.offline.value)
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
