package org.grakovne.lissen.content.progress

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Mark as finished" and "Mark as not finished", the same wherever a book is listed (Library,
 * search results, the player's book details). They change the server, so they need it; the
 * outcome is said with the book's title, or that the server did not answer.
 */
@Singleton
class FinishedActions
  @Inject
  constructor(
    private val mediaProvider: LissenMediaProvider,
    private val preferences: LibraryPreferences,
    private val announcements: AnnouncementBus,
  ) {
    /** Books libraries only: a podcast is finished episode by episode. */
    fun available(): Boolean = preferences.getPreferredLibrary()?.type == LibraryType.LIBRARY

    suspend fun markAsFinished(
      id: String,
      title: String,
    ): Boolean = announced(mediaProvider.markAsFinished(id), R.string.announcement_marked_as_finished, title)

    suspend fun markAsUnfinished(
      id: String,
      title: String,
    ): Boolean = announced(mediaProvider.markAsUnfinished(id), R.string.announcement_marked_as_unfinished, title)

    private fun announced(
      result: OperationResult<Unit>,
      @StringRes success: Int,
      title: String,
    ): Boolean =
      result.fold(
        onSuccess = {
          announcements.announce(success, title)
          true
        },
        onFailure = {
          announcements.announce(R.string.announcement_continue_listening_update_failed)
          false
        },
      )
  }

/** Lets any screen offer the two actions without changing its own view model. */
@HiltViewModel
class FinishedActionsViewModel
  @Inject
  constructor(
    private val actions: FinishedActions,
  ) : ViewModel() {
    fun available(): Boolean = actions.available()

    fun markAsFinished(
      id: String,
      title: String,
    ) {
      viewModelScope.launch { actions.markAsFinished(id, title) }
    }

    fun markAsUnfinished(
      id: String,
      title: String,
    ) {
      viewModelScope.launch { actions.markAsUnfinished(id, title) }
    }
  }
