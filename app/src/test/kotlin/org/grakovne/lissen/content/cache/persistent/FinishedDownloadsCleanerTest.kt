package org.grakovne.lissen.content.cache.persistent

import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.grakovne.lissen.R
import org.grakovne.lissen.common.FinishedDownloadsRetention
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.persistence.preferences.DownloadPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class FinishedDownloadsCleanerTest {
  private val hour = 60L * 60 * 1000

  @Nested
  inner class Due {
    @Test
    fun `nothing is due when the setting is off`() {
      assertEquals(emptySet<String>(), dueDeletions(mapOf("b1" to 0L), FinishedDownloadsRetention.OFF, now = 1_000 * hour))
    }

    @Test
    fun `a book is due once its delay has passed, not before`() {
      val pending = mapOf("old" to 0L, "recent" to 20 * hour)

      assertEquals(setOf("old"), dueDeletions(pending, FinishedDownloadsRetention.ONE_DAY, now = 24 * hour))
      assertEquals(emptySet<String>(), dueDeletions(pending, FinishedDownloadsRetention.ONE_WEEK, now = 24 * hour))
    }
  }

  @Nested
  inner class CleanUp {
    private val preferences = mockk<DownloadPreferences>(relaxed = true)
    private val cachingManager = mockk<ContentCachingManager>(relaxed = true)
    private val announcements = mockk<AnnouncementBus>(relaxed = true)
    private val cleaner = FinishedDownloadsCleaner(preferences, cachingManager, announcements).also { it.clock = { 30 * hour } }

    @Test
    fun `the due books are removed, the others wait, and it is said once`() =
      runBlocking {
        every { preferences.getFinishedDownloadsRetention() } returns FinishedDownloadsRetention.ONE_DAY
        every { preferences.getPendingFinishedDeletions() } returns mapOf("old" to 0L, "recent" to 20 * hour)
        val saved = slot<Map<String, Long>>()
        every { preferences.savePendingFinishedDeletions(capture(saved)) } returns Unit

        cleaner.cleanUpDue()

        coVerify { cachingManager.dropCache("old") }
        coVerify(exactly = 0) { cachingManager.dropCache("recent") }
        assertEquals(mapOf("recent" to 20 * hour), saved.captured)
        verify(exactly = 1) { announcements.announce(R.string.announcement_finished_downloads_removed, 1) }
      }

    @Test
    fun `turning the setting off forgets the pending books without removing them`() =
      runBlocking {
        every { preferences.getFinishedDownloadsRetention() } returns FinishedDownloadsRetention.OFF
        every { preferences.getPendingFinishedDeletions() } returns mapOf("old" to 0L)

        cleaner.cleanUpDue()

        coVerify(exactly = 0) { cachingManager.dropCache(any()) }
        verify { preferences.savePendingFinishedDeletions(emptyMap()) }
      }
  }
}
