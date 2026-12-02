package org.grakovne.lissen.content

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CoverTimeoutTest {
  @Test
  fun `a cover that does not arrive in time gives way to the fallback`() =
    runTest {
      val cover =
        withCoverTimeout {
          delay(COVER_TIMEOUT_MS + 1)
          "cover"
        }

      assertNull(cover)
      // the caller waited the bound, not the HTTP client's 120 s read timeout
      assertEquals(COVER_TIMEOUT_MS, currentTime)
    }

  @Test
  fun `a cover that arrives in time is served`() =
    runTest {
      assertEquals(
        "cover",
        withCoverTimeout {
          delay(500)
          "cover"
        },
      )
    }

  @Test
  fun `the bound leaves room for a slow mobile network`() {
    assertEquals(8_000L, COVER_TIMEOUT_MS)
  }
}
