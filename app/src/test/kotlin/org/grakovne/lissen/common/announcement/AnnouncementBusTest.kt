package org.grakovne.lissen.common.announcement

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.grakovne.lissen.R
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnnouncementBusTest {
  @Nested
  inner class Bus {
    @Test
    fun `announcements reach a collector in order with their arguments`() =
      runTest {
        val bus = AnnouncementBus()
        val received = mutableListOf<Announcement>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
          bus.announcements.collect { received += it }
        }

        bus.announce(R.string.announcement_favorite_added)
        bus.announce(R.string.announcement_download_started, "Dune")

        assertEquals(
          listOf(
            Announcement(R.string.announcement_favorite_added),
            Announcement(R.string.announcement_download_started, listOf("Dune")),
          ),
          received,
        )
      }

    @Test
    fun `an announcement made with no listener is not replayed later`() =
      runTest {
        val bus = AnnouncementBus()
        bus.announce(R.string.announcement_download_removed)

        val received = mutableListOf<Announcement>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
          bus.announcements.collect { received += it }
        }

        assertTrue(received.isEmpty())
      }
  }

  @Nested
  inner class Favorites {
    private val favorites = mockk<FavoritesPreferences>(relaxed = true)
    private val bus = mockk<AnnouncementBus>(relaxed = true)

    @Test
    fun `adding a favorite is announced after the toggle`() {
      every { favorites.isFavorite("book-1") } returns false

      toggleFavoriteAndAnnounce("book-1", favorites, bus)

      verifyOrder {
        favorites.toggleFavorite("book-1")
        bus.announce(R.string.announcement_favorite_added)
      }
    }

    @Test
    fun `removing a favorite is announced`() {
      every { favorites.isFavorite("book-1") } returns true

      toggleFavoriteAndAnnounce("book-1", favorites, bus)

      verify { bus.announce(R.string.announcement_favorite_removed) }
    }
  }

  @Nested
  inner class DownloadStart {
    private val bus = mockk<AnnouncementBus>(relaxed = true)
    private val item = mockk<DetailedItem> { every { title } returns "Dune" }

    @Test
    fun `an accepted download names the book`() {
      announceDownloadStart(item, started = true, announcements = bus)

      verify { bus.announce(R.string.announcement_download_started, "Dune") }
    }

    @Test
    fun `a refused download is announced as such`() {
      announceDownloadStart(item, started = false, announcements = bus)

      verify { bus.announce(R.string.announcement_download_start_failed) }
    }
  }
}
