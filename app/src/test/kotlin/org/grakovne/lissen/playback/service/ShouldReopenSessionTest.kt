package org.grakovne.lissen.playback.service

import io.mockk.every
import io.mockk.mockk
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.PlaybackSession
import org.grakovne.lissen.domain.PlaybackSessionSource
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShouldReopenSessionTest {
  private fun item(
    id: String = "item-1",
    type: LibraryType? = LibraryType.LIBRARY,
  ): DetailedItem =
    mockk {
      every { this@mockk.id } returns id
      every { libraryType } returns type
    }

  private val remote = PlaybackSession(sessionId = "s1", itemId = "item-1", sessionSource = PlaybackSessionSource.REMOTE)

  @Test
  fun `a book keeps its session from one chapter to the next`() {
    assertFalse(shouldReopenSession(remote, item(type = LibraryType.LIBRARY), chapterChanged = true))
  }

  @Test
  fun `a new podcast episode gets its own session`() {
    assertTrue(shouldReopenSession(remote, item(type = LibraryType.PODCAST), chapterChanged = true))
  }

  @Test
  fun `an item of unknown type keeps the per-chapter behaviour`() {
    assertTrue(shouldReopenSession(remote, item(type = null), chapterChanged = true))
  }

  @Test
  fun `the same chapter of the same item keeps the session`() {
    assertFalse(shouldReopenSession(remote, item(type = LibraryType.PODCAST), chapterChanged = false))
  }

  @Test
  fun `no session, another item or a local stand-in reopen`() {
    assertTrue(shouldReopenSession(null, item(), chapterChanged = false))
    assertTrue(shouldReopenSession(remote, item(id = "item-2"), chapterChanged = false))
    assertTrue(
      shouldReopenSession(
        PlaybackSession(sessionId = "local-1", itemId = "item-1", sessionSource = PlaybackSessionSource.LOCAL),
        item(),
        chapterChanged = false,
      ),
    )
  }
}
