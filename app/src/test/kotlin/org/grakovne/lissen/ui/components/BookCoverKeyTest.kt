package org.grakovne.lissen.ui.components

import coil3.request.Options
import io.mockk.mockk
import org.grakovne.lissen.domain.CoverSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class BookCoverKeyTest {
  private val options = mockk<Options>(relaxed = true)

  @Test
  fun `a cover is a thumbnail unless asked large`() {
    assertEquals(CoverSize.THUMBNAIL, BookCoverKey("book-1").size)
  }

  @Test
  fun `the image cache keeps the two sizes apart`() {
    val keyer = BookCoverKeyer()

    assertNotEquals(
      keyer.key(BookCoverKey("book-1", CoverSize.THUMBNAIL), options),
      keyer.key(BookCoverKey("book-1", CoverSize.LARGE), options),
    )
  }

  @Test
  fun `the sizes asked from the server`() {
    assertEquals(400, CoverSize.THUMBNAIL.width)
    assertEquals(1024, CoverSize.LARGE.width)
  }
}
