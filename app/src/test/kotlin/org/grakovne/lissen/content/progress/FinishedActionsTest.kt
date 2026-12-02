package org.grakovne.lissen.content.progress

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FinishedActionsTest {
  private val provider = mockk<LissenMediaProvider>()
  private val preferences = mockk<LibraryPreferences>()
  private val announcements = mockk<AnnouncementBus>(relaxed = true)
  private val actions = FinishedActions(provider, preferences, announcements)

  @Test
  fun `a book marked finished is said with its title`() =
    runBlocking {
      coEvery { provider.markAsFinished("b1") } returns OperationResult.Success(Unit)

      assertTrue(actions.markAsFinished("b1", "Dune"))
      verify { announcements.announce(R.string.announcement_marked_as_finished, "Dune") }
    }

  @Test
  fun `a book marked not finished is said with its title`() =
    runBlocking {
      coEvery { provider.markAsUnfinished("b1") } returns OperationResult.Success(Unit)

      assertTrue(actions.markAsUnfinished("b1", "Dune"))
      verify { announcements.announce(R.string.announcement_marked_as_unfinished, "Dune") }
    }

  @Test
  fun `without the server it is said and nothing is claimed`() =
    runBlocking {
      coEvery { provider.markAsFinished("b1") } returns OperationResult.Error(OperationError.NetworkError)

      assertFalse(actions.markAsFinished("b1", "Dune"))
      verify { announcements.announce(R.string.announcement_continue_listening_update_failed) }
    }

  @Test
  fun `offered for a books library only`() {
    every { preferences.getPreferredLibrary() } returns Library("lib", "Books", LibraryType.LIBRARY)
    assertTrue(actions.available())

    every { preferences.getPreferredLibrary() } returns Library("pod", "Podcasts", LibraryType.PODCAST)
    assertFalse(actions.available())
  }
}
