package org.grakovne.lissen.ui.screens.player.composable

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class TrackControlA11yTest {
  @Nested
  inner class SeekSteps {
    @Test
    fun `a one hour chapter with a 30 s step moves 30 s per swipe`() {
      // Compose moves by range / (steps + 1): 3600 / (119 + 1) = 30 s
      assertEquals(119, seekSteps(3600.0, 30))
    }

    @Test
    fun `a chapter shorter than two steps keeps the continuous default`() {
      assertEquals(0, seekSteps(45.0, 30))
      assertEquals(0, seekSteps(20.0, 30))
    }

    @Test
    fun `an unusable duration or step gives no steps`() {
      assertEquals(0, seekSteps(0.0, 30))
      assertEquals(0, seekSteps(-10.0, 30))
      assertEquals(0, seekSteps(Double.NaN, 30))
      assertEquals(0, seekSteps(3600.0, 0))
    }
  }

  @Nested
  inner class AdjustGesture {
    @Test
    fun `a swipe moves the real position by exactly one step`() {
      // playing at 12:34, exposed to TalkBack as 12:00; it asks for 12:00 + 30 s
      assertEquals(784.0, a11ySeekTarget(realPosition = 754.0, exposedPosition = 720f, requested = 750f, duration = 3600f))
      // and backwards: 12:00 - 30 s
      assertEquals(724.0, a11ySeekTarget(realPosition = 754.0, exposedPosition = 720f, requested = 690f, duration = 3600f))
    }

    @Test
    fun `the gesture stays within the chapter`() {
      assertEquals(0.0, a11ySeekTarget(realPosition = 10.0, exposedPosition = 0f, requested = -30f, duration = 3600f))
      assertEquals(3600.0, a11ySeekTarget(realPosition = 3590.0, exposedPosition = 3540f, requested = 3570f, duration = 3600f))
    }
  }

  @Nested
  inner class WholeMinutes {
    @Test
    fun `the spoken position is rounded down to the minute`() {
      assertEquals(0, wholeMinutes(59.9))
      assertEquals(60, wholeMinutes(60.0))
      assertEquals(720, wholeMinutes(754.5))
    }

    @Test
    fun `an unusable position is zero`() {
      assertEquals(0, wholeMinutes(-5.0))
      assertEquals(0, wholeMinutes(Double.NaN))
    }
  }
}
