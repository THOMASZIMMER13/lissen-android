package org.grakovne.lissen.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.announcement.toggleFavoriteAndAnnounce
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.domain.RecentBook
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject

/**
 * Backs the Home tab: the "continue listening", "new" (recently added) and local favorites
 * shelves, plus a loading flag and an error flag that the screen announces to screen readers.
 */
@HiltViewModel
class HomeViewModel
  @Inject
  constructor(
    private val mediaChannel: LissenMediaProvider,
    private val preferences: LibraryPreferences,
    private val favoritesPreferences: FavoritesPreferences,
    private val announcements: AnnouncementBus,
    private val downloadStarter: DownloadStarter,
  ) : ViewModel() {
    private val _continueListening = MutableStateFlow<List<RecentBook>>(emptyList())
    val continueListening: StateFlow<List<RecentBook>> = _continueListening.asStateFlow()

    val favorites: Flow<Set<String>> = favoritesPreferences.favoritesFlow

    private val _favoriteBooks = MutableStateFlow<List<HomeShelfItem>>(emptyList())
    val favoriteBooks: StateFlow<List<HomeShelfItem>> = _favoriteBooks.asStateFlow()

    private val _newBooks = MutableStateFlow<List<HomeShelfItem>>(emptyList())
    val newBooks: StateFlow<List<HomeShelfItem>> = _newBooks.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    // True when the last refresh could not load a shelf from the server, so the screen can say
    // so (and offer a retry) instead of silently showing an empty or stale Home.
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    init {
      // Keep the resolved favorites shelf in sync as favorites are added/removed.
      viewModelScope.launch {
        favoritesPreferences.favoritesFlow.collect { ids -> resolveFavorites(ids) }
      }
    }

    fun refresh() {
      val libraryId = preferences.getPreferredLibrary()?.id ?: return
      // A single coroutine so `loading` flips to false only once both shelves are resolved,
      // which drives the polite "loading" announcement for screen readers.
      viewModelScope.launch {
        _loading.value = true

        // Both shelves are fetched concurrently; each reports whether it succeeded.
        val results =
          coroutineScope {
            listOf(
              async {
                mediaChannel
                  .fetchRecentListenedBooks(libraryId)
                  .fold(
                    onSuccess = {
                      _continueListening.value = it
                      true
                    },
                    onFailure = { false },
                  )
              },
              async {
                mediaChannel
                  .fetchRecentlyAddedBooks(libraryId)
                  .fold(
                    onSuccess = { books ->
                      _newBooks.value = books.map { HomeShelfItem(id = it.id, title = it.title, author = it.author) }
                      true
                    },
                    onFailure = { false },
                  )
              },
            ).awaitAll()
          }

        _loadFailed.value = results.any { it.not() }
        _loading.value = false
      }
    }

    /** Resolves every favorite concurrently, keeping the user's order and skipping failures. */
    private suspend fun resolveFavorites(ids: Set<String>) {
      _favoriteBooks.value =
        coroutineScope {
          ids
            .map { id ->
              async {
                mediaChannel
                  .fetchBook(id)
                  .fold(
                    onSuccess = { HomeShelfItem(id = it.id, title = it.title, author = it.author) },
                    onFailure = { null },
                  )
              }
            }.awaitAll()
            .filterNotNull()
        }
    }

    fun toggleFavorite(id: String) = toggleFavoriteAndAnnounce(id, favoritesPreferences, announcements)

    /** The row's quick "Download" action: a whole book, or a podcast's next episodes. */
    fun download(id: String) {
      viewModelScope.launch { downloadStarter.quickDownload(id) }
    }
  }

/** Minimal display model shared by the Home shelves. */
data class HomeShelfItem(
  val id: String,
  val title: String,
  val author: String?,
)
