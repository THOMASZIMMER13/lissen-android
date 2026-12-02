package org.grakovne.lissen.playback

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RewindTargetTest {
  @Test
  fun `a pause goes back the chosen seconds`() {
    assertEquals(55_000L, rewindTarget(positionMs = 60_000L, seconds = 5))
  }

  @Test
  fun `never before the start of the chapter`() {
    assertEquals(0L, rewindTarget(positionMs = 3_000L, seconds = 10))
  }

  @Test
  fun `off, or at the very start, does nothing`() {
    assertNull(rewindTarget(positionMs = 60_000L, seconds = 0))
    assertNull(rewindTarget(positionMs = 0L, seconds = 5))
  }
}
