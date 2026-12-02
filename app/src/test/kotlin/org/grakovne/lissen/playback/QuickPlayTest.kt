package org.grakovne.lissen.playback

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class QuickPlayTest {
  private val playingBookFlow = MutableStateFlow<DetailedItem?>(null)
  private val isPlayingFlow = MutableStateFlow(false)
  private val readyFlow = MutableStateFlow(false)

  private val repository =
    mockk<MediaRepository>(relaxed = true) {
      every { this@mockk.playingBook } returns playingBookFlow
      every { this@mockk.isPlaying } returns isPlayingFlow
      every { isPlaybackReady } returns readyFlow
    }
  private val provider = mockk<LissenMediaProvider>()
  private val announcements = mockk<AnnouncementBus>(relaxed = true)
  private val quickPlay = QuickPlay(repository, provider, mockk<LibraryPreferences>(relaxed = true), announcements)

  private fun book(id: String) = mockk<DetailedItem>(relaxed = true) { every { this@mockk.id } returns id }

  @Test
  fun `the book playing now offers Pause, any other Play`() {
    assertEquals(QuickPlayAction.PAUSE, quickPlayAction("b1", playingBookId = "b1", isPlaying = true))
    assertEquals(QuickPlayAction.PLAY, quickPlayAction("b2", playingBookId = "b1", isPlaying = true))
    assertEquals(QuickPlayAction.PLAY, quickPlayAction("b1", playingBookId = "b1", isPlaying = false))
  }

  @Test
  fun `the book already prepared and paused resumes, without fetching it again`() =
    runBlocking {
      playingBookFlow.value = book("b1")
      readyFlow.value = true

      quickPlay.play("b1", "Dune")

      verify { repository.togglePlayPause() }
      verify(exactly = 0) { repository.playBook(any()) }
      verify { announcements.announce(R.string.announcement_quick_play, "Dune") }
    }

  @Test
  fun `another book is fetched and played at its position`() =
    runBlocking {
      playingBookFlow.value = book("b1")
      readyFlow.value = true
      val other = book("b2")
      coEvery { provider.fetchBook("b2") } returns OperationResult.Success(other)

      quickPlay.play("b2", "Fondation")

      verify { repository.playBook(other) }
      verify { announcements.announce(R.string.announcement_quick_play, "Fondation") }
    }

  @Test
  fun `a book that cannot be fetched is said, nothing plays`() =
    runBlocking {
      coEvery { provider.fetchBook("b3") } returns OperationResult.Error(OperationError.NetworkError)

      quickPlay.play("b3", "Ça")

      verify(exactly = 0) { repository.playBook(any()) }
      verify { announcements.announce(R.string.announcement_quick_play_failed, "Ça") }
    }

  @Test
  fun `pause stops what plays and says it`() {
    isPlayingFlow.value = true

    quickPlay.pause("Dune")

    verify { repository.togglePlayPause() }
    verify { announcements.announce(R.string.announcement_quick_pause, "Dune") }
  }
}
