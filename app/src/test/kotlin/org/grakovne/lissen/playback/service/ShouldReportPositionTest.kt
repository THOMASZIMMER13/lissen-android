package org.grakovne.lissen.playback.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShouldReportPositionTest {
  @Test
  fun `a book only opened does not report its position`() {
    assertFalse(shouldReportPosition(engaged = false))
  }

  @Test
  fun `a book played or moved reports it`() {
    assertTrue(shouldReportPosition(engaged = true))
  }
}
