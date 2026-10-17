package org.grakovne.lissen.playback

import org.grakovne.lissen.R
import org.grakovne.lissen.domain.LibraryType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ItemFinishedAnnouncementTest {
  @Test
  fun `a finished book is announced as a book`() {
    assertEquals(R.string.announcement_book_finished, itemFinishedAnnouncement(LibraryType.LIBRARY))
  }

  @Test
  fun `the last episode of a podcast is announced as an episode`() {
    assertEquals(R.string.announcement_episode_finished, itemFinishedAnnouncement(LibraryType.PODCAST))
  }

  @Test
  fun `an item of unknown type is announced as a book`() {
    assertEquals(R.string.announcement_book_finished, itemFinishedAnnouncement(null))
  }
}
