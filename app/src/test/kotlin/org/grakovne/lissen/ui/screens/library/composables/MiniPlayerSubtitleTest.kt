package org.grakovne.lissen.ui.screens.library.composables

import io.mockk.every
import io.mockk.mockk
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.PlayingChapter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MiniPlayerSubtitleTest {
  private fun chapter(title: String) = mockk<PlayingChapter> { every { this@mockk.title } returns title }

  private val book =
    mockk<DetailedItem> {
      every { author } returns "Frank Herbert"
      every { chapters } returns listOf(chapter("Prologue"), chapter("Arrakis"), chapter(" "))
    }

  @Test
  fun `the chapter playing now is shown`() {
    assertEquals("Arrakis", provideMiniPlayerSubtitle(book, chapterIndex = 1))
  }

  @Test
  fun `the author while there is no playable chapter, or one without a title`() {
    assertEquals("Frank Herbert", provideMiniPlayerSubtitle(book, chapterIndex = -1))
    assertEquals("Frank Herbert", provideMiniPlayerSubtitle(book, chapterIndex = 9))
    assertEquals("Frank Herbert", provideMiniPlayerSubtitle(book, chapterIndex = 2))
  }
}
