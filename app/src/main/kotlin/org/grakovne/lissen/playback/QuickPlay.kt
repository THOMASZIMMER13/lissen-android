package org.grakovne.lissen.playback

import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject
import javax.inject.Singleton

/** What a book row's first TalkBack action does. */
enum class QuickPlayAction {
  PLAY,
  PAUSE,
}

/** "Pause" for the book playing now, "Play" for any other (or the same one paused). */
fun quickPlayAction(
  bookId: String,
  playingBookId: String?,
  isPlaying: Boolean,
): QuickPlayAction =
  when (bookId == playingBookId && isPlaying) {
    true -> QuickPlayAction.PAUSE
    false -> QuickPlayAction.PLAY
  }

/**
 * "Play" / "Pause" from a list (Home, Library, search), without opening the player: the book
 * is fetched (the server within 8 s, else the downloaded copy) and played at its position; the
 * listener stays where they are and hears it. Books libraries only.
 */
@OptIn(UnstableApi::class)
@Singleton
class QuickPlay
  @Inject
  constructor(
    private val mediaRepository: MediaRepository,
    private val mediaProvider: LissenMediaProvider,
    private val preferences: LibraryPreferences,
    private val announcements: AnnouncementBus,
  ) {
    fun available(): Boolean = preferences.getPreferredLibrary()?.type == LibraryType.LIBRARY

    suspend fun play(
      bookId: String,
      title: String,
    ) {
      val current = mediaRepository.playingBook.value
      if (current?.id == bookId && mediaRepository.isPlaybackReady.value) {
        if (mediaRepository.isPlaying.value.not()) mediaRepository.togglePlayPause()
        announcements.announce(R.string.announcement_quick_play, title)
        return
      }

      mediaProvider
        .fetchBook(bookId)
        .fold(
          onSuccess = { book ->
            mediaRepository.playBook(book)
            announcements.announce(R.string.announcement_quick_play, title)
          },
          onFailure = { announcements.announce(R.string.announcement_quick_play_failed, title) },
        )
    }

    fun pause(title: String) {
      if (mediaRepository.isPlaying.value) {
        mediaRepository.togglePlayPause()
        announcements.announce(R.string.announcement_quick_pause, title)
      }
    }
  }

/** Lets any list offer "Play" / "Pause" on its rows, following what plays now. */
@OptIn(UnstableApi::class)
@HiltViewModel
class QuickPlayViewModel
  @Inject
  constructor(
    private val quickPlay: QuickPlay,
    mediaRepository: MediaRepository,
  ) : ViewModel() {
    /** The book playing now (null when nothing plays), for each row's label. */
    val playingBookId: StateFlow<String?> =
      combine(mediaRepository.playingBook, mediaRepository.isPlaying) { book, playing -> book?.id?.takeIf { playing } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun available(): Boolean = quickPlay.available()

    fun playOrPause(
      bookId: String,
      title: String,
    ) {
      viewModelScope.launch {
        when (quickPlayAction(bookId, playingBookId.value, playingBookId.value != null)) {
          QuickPlayAction.PLAY -> quickPlay.play(bookId, title)
          QuickPlayAction.PAUSE -> quickPlay.pause(title)
        }
      }
    }

    private companion object {
      const val STOP_TIMEOUT_MS = 5_000L
    }
  }
