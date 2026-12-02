package org.grakovne.lissen.common.announcement

import androidx.annotation.StringRes
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A message to speak and show, as a string resource so it is resolved in the UI's language. */
data class Announcement(
  @param:StringRes val messageRes: Int,
  val args: List<Any> = emptyList(),
)

/**
 * App-wide channel for the outcome of asynchronous actions (downloads, favorites, failures).
 * View models and background components publish here; AppNavHost shows each announcement in a
 * Snackbar, which TalkBack reads as a polite live region, one after the other.
 */
@Singleton
class AnnouncementBus
  @Inject
  constructor() {
    private val _announcements =
      MutableSharedFlow<Announcement>(
        extraBufferCapacity = BUFFER_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
      )
    val announcements: SharedFlow<Announcement> = _announcements.asSharedFlow()

    fun announce(
      @StringRes messageRes: Int,
      vararg args: Any,
    ) {
      _announcements.tryEmit(Announcement(messageRes, args.toList()))
    }

    private companion object {
      const val BUFFER_CAPACITY = 8
    }
  }
