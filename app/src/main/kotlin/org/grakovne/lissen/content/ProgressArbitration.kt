package org.grakovne.lissen.content

import org.grakovne.lissen.domain.MediaProgress

/**
 * Which playback position to resume from, given the local copy and the server's.
 *
 * The server is the reference: a local position it has already acknowledged never overrides it,
 * whatever the phone's clock says. Only a local position still pending (listened offline, or
 * while the server was unreachable) can win, and then only if it is the more recent of the two;
 * that conflict (another device listened meanwhile) is the one case left to the timestamps.
 * A missing server position keeps the local one: the server's progress request can fail on its
 * own, and dropping a known position for that would restart the book.
 */
internal fun chooseProgress(
  local: MediaProgress?,
  server: MediaProgress?,
): MediaProgress? =
  when {
    local == null -> server
    server == null -> local
    local.pendingSync.not() -> server
    local.lastUpdate > server.lastUpdate -> local
    else -> server
  }

internal enum class PendingPushAction {
  PUSH,
  ACCEPT_SERVER,
}

/** What happened to one pending position when the queue tried to send it. */
enum class PendingPushOutcome {
  PUSHED,
  SERVER_KEPT,
  FAILED,
}

/**
 * For a pending local position about to be sent: push it, unless the server meanwhile recorded
 * a more recent position (another device listened), which is then kept. Same rule as
 * [chooseProgress] for a pending local copy.
 */
internal fun pendingPushAction(
  local: MediaProgress,
  server: MediaProgress?,
): PendingPushAction =
  when {
    server == null -> PendingPushAction.PUSH
    server.lastUpdate > local.lastUpdate -> PendingPushAction.ACCEPT_SERVER
    else -> PendingPushAction.PUSH
  }
