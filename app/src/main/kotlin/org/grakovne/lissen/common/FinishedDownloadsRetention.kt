package org.grakovne.lissen.common

/**
 * How long a finished book stays downloaded before it is removed from the phone. Off by
 * default; never right away (one may want to hear the end again, even without network).
 */
enum class FinishedDownloadsRetention(
  val delayMs: Long?,
) {
  OFF(null),
  ONE_DAY(24L * 60 * 60 * 1000),
  ONE_WEEK(7L * 24 * 60 * 60 * 1000),
}
