package org.grakovne.lissen.content

import org.grakovne.lissen.domain.MediaProgress
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ProgressArbitrationTest {
  private fun progress(
    time: Double,
    lastUpdate: Long,
    pending: Boolean = false,
  ) = MediaProgress(currentTime = time, isFinished = false, lastUpdate = lastUpdate, pendingSync = pending)

  @Nested
  inner class ResumePosition {
    @Test
    fun `the server is the reference once the local position was acknowledged`() {
      val local = progress(time = 500.0, lastUpdate = 9_999L)
      val server = progress(time = 100.0, lastUpdate = 1L)

      // a synced local copy never overrides the server, however far ahead the phone's clock is
      assertEquals(server, chooseProgress(local, server))
    }

    @Test
    fun `offline listening not synced yet wins when it is the more recent`() {
      val local = progress(time = 500.0, lastUpdate = 2_000L, pending = true)
      val server = progress(time = 100.0, lastUpdate = 1_000L)

      assertEquals(local, chooseProgress(local, server))
    }

    @Test
    fun `a newer server position wins over pending local listening`() {
      val local = progress(time = 500.0, lastUpdate = 1_000L, pending = true)
      val server = progress(time = 900.0, lastUpdate = 2_000L)

      assertEquals(server, chooseProgress(local, server))
    }

    @Test
    fun `a missing side falls back to the other`() {
      val local = progress(time = 500.0, lastUpdate = 1L)
      val server = progress(time = 100.0, lastUpdate = 1L)

      assertEquals(local, chooseProgress(local, null))
      assertEquals(server, chooseProgress(null, server))
      assertNull(chooseProgress(null, null))
    }
  }

  @Nested
  inner class PendingPush {
    private val local = progress(time = 500.0, lastUpdate = 2_000L, pending = true)

    @Test
    fun `a pending position is pushed when the server is older or empty`() {
      assertEquals(PendingPushAction.PUSH, pendingPushAction(local, progress(100.0, lastUpdate = 1_000L)))
      assertEquals(PendingPushAction.PUSH, pendingPushAction(local, null))
    }

    @Test
    fun `a newer server position is kept instead`() {
      assertEquals(PendingPushAction.ACCEPT_SERVER, pendingPushAction(local, progress(900.0, lastUpdate = 3_000L)))
    }
  }
}
