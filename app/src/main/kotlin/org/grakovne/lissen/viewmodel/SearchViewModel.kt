package org.grakovne.lissen.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.announcement.toggleFavoriteAndAnnounce
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject

/** Backs the Search tab: debounced book search against the preferred library. */
@HiltViewModel
class SearchViewModel
  @Inject
  constructor(
    private val mediaChannel: LissenMediaProvider,
    private val preferences: LibraryPreferences,
    private val favoritesPreferences: FavoritesPreferences,
    private val announcements: AnnouncementBus,
  ) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<List<HomeShelfItem>>(emptyList())
    val results: StateFlow<List<HomeShelfItem>> = _results.asStateFlow()

    val favorites: Flow<Set<String>> = favoritesPreferences.favoritesFlow

    private var searchJob: Job? = null

    fun onQueryChange(value: String) {
      _query.value = value
      searchJob?.cancel()

      if (value.isBlank()) {
        _results.value = emptyList()
        return
      }

      searchJob =
        viewModelScope.launch {
          delay(SEARCH_DEBOUNCE_MILLIS)
          val libraryId = preferences.getPreferredLibrary()?.id ?: return@launch
          mediaChannel
            .searchBooks(libraryId, value, SEARCH_LIMIT)
            .fold(
              onSuccess = { books ->
                _results.value = books.map { HomeShelfItem(id = it.id, title = it.title, author = it.author) }
              },
              onFailure = { },
            )
        }
    }

    fun toggleFavorite(id: String) = toggleFavoriteAndAnnounce(id, favoritesPreferences, announcements)

    private companion object {
      const val SEARCH_DEBOUNCE_MILLIS = 300L
      const val SEARCH_LIMIT = 50
    }
  }
