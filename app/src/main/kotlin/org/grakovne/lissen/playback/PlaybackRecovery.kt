package org.grakovne.lissen.playback

import androidx.media3.common.PlaybackException

/**
 * State of a loaded book after a playback error: playing normally, being retried after a
 * transient failure, stopped until the listener presses play again, or back to normal after
 * an interruption. The book and its position are kept in every case.
 */
enum class PlaybackInterruption {
  NONE,
  RETRYING,
  FAILED,
  RECOVERED,
}

/** Transient network failures, worth retrying from the current position. */
internal fun isRetryablePlaybackError(errorCode: Int): Boolean = errorCode in RETRYABLE_ERROR_CODES

/** Delay before retry [attempt] (0-based), or null once retries are exhausted. */
internal fun playbackRetryDelayMs(attempt: Int): Long? = RETRY_DELAYS_MS.getOrNull(attempt)

/**
 * The state worth announcing when the interruption state goes from [previous] to [current], or
 * null when nothing should be said: the same state again (each retry keeps RETRYING, so only
 * the first one is announced) or a plain reset to NONE (book cleared or replaced).
 */
internal fun interruptionToAnnounce(
  previous: PlaybackInterruption,
  current: PlaybackInterruption,
): PlaybackInterruption? =
  when {
    current == previous -> null
    current == PlaybackInterruption.NONE -> null
    else -> current
  }

private val RETRYABLE_ERROR_CODES =
  setOf(
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_TIMEOUT,
  )

private val RETRY_DELAYS_MS = listOf(2_000L, 5_000L, 10_000L)
