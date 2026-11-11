package org.grakovne.lissen.domain

/** Where the listener is in a book; a book with no progress at all is not started. */
enum class ListeningState {
  NOT_STARTED,
  IN_PROGRESS,
  FINISHED,
}

/** A book's state from its progress: finished, or started (any position or percentage), or not. */
fun listeningStateOf(
  isFinished: Boolean,
  progress: Double,
  currentTime: Double,
): ListeningState =
  when {
    isFinished -> ListeningState.FINISHED
    progress > 0 || currentTime > 0 -> ListeningState.IN_PROGRESS
    else -> ListeningState.NOT_STARTED
  }
