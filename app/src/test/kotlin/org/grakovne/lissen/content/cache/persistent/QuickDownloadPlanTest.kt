package org.grakovne.lissen.content.cache.persistent

import io.mockk.every
import io.mockk.mockk
import org.grakovne.lissen.domain.AllItemsDownloadOption
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.MediaProgress
import org.grakovne.lissen.domain.NumberItemDownloadOption
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

class QuickDownloadPlanTest {
  private fun item(
    type: LibraryType?,
    position: Double? = null,
  ): DetailedItem =
    mockk {
      every { libraryType } returns type
      every { progress } returns position?.let { MediaProgress(currentTime = it, isFinished = false, lastUpdate = 1L) }
    }

  @Test
  fun `a book is downloaded whole from the start`() {
    val plan = quickDownloadPlan(item(LibraryType.LIBRARY, position = 1_200.0), chaptersCount = 5)

    assertEquals(AllItemsDownloadOption, plan.option)
    assertEquals(0.0, plan.position)
  }

  @Test
  fun `a podcast gets the next episodes from where the listener is`() {
    val plan = quickDownloadPlan(item(LibraryType.PODCAST, position = 1_200.0), chaptersCount = 5)

    val option = assertInstanceOf(NumberItemDownloadOption::class.java, plan.option)
    assertEquals(5, option.itemsNumber)
    assertEquals(1_200.0, plan.position)
  }

  @Test
  fun `a podcast never listened to starts from its first episode, at least one episode`() {
    val plan = quickDownloadPlan(item(LibraryType.PODCAST), chaptersCount = 0)

    assertEquals(1, (plan.option as NumberItemDownloadOption).itemsNumber)
    assertEquals(0.0, plan.position)
  }

  @Test
  fun `an item of unknown type counts as a book`() {
    assertEquals(AllItemsDownloadOption, quickDownloadPlan(item(type = null), chaptersCount = 5).option)
  }
}
