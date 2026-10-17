package org.grakovne.lissen.playback

import androidx.media3.common.PlaybackException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class PlaybackRecoveryTest {
  @Nested
  inner class RetryableErrors {
    @Test
    fun `network and timeout failures are retried`() {
      listOf(
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_TIMEOUT,
      ).forEach { assertTrue(isRetryablePlaybackError(it), "code $it should be retried") }
    }

    @Test
    fun `decoding and missing file failures are not retried`() {
      listOf(
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_UNSPECIFIED,
      ).forEach { assertFalse(isRetryablePlaybackError(it), "code $it should not be retried") }
    }
  }

  @Nested
  inner class RetryDelays {
    @Test
    fun `delays grow then retries are exhausted`() {
      assertEquals(2_000L, playbackRetryDelayMs(0))
      assertEquals(5_000L, playbackRetryDelayMs(1))
      assertEquals(10_000L, playbackRetryDelayMs(2))
      assertNull(playbackRetryDelayMs(3))
    }
  }

  @Nested
  inner class Announcements {
    @Test
    fun `only the first retry is announced`() {
      assertEquals(
        PlaybackInterruption.RETRYING,
        interruptionToAnnounce(PlaybackInterruption.NONE, PlaybackInterruption.RETRYING),
      )
      assertNull(interruptionToAnnounce(PlaybackInterruption.RETRYING, PlaybackInterruption.RETRYING))
    }

    @Test
    fun `failure and recovery are announced`() {
      assertEquals(
        PlaybackInterruption.FAILED,
        interruptionToAnnounce(PlaybackInterruption.RETRYING, PlaybackInterruption.FAILED),
      )
      assertEquals(
        PlaybackInterruption.RECOVERED,
        interruptionToAnnounce(PlaybackInterruption.FAILED, PlaybackInterruption.RECOVERED),
      )
    }

    @Test
    fun `a plain reset is silent`() {
      assertNull(interruptionToAnnounce(PlaybackInterruption.FAILED, PlaybackInterruption.NONE))
      assertNull(interruptionToAnnounce(PlaybackInterruption.RECOVERED, PlaybackInterruption.NONE))
    }
  }
}
