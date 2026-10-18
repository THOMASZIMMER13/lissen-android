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
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.announcement.toggleFavoriteAndAnnounce
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject

/**
 * What the Search tab shows (and speaks): nothing typed yet, a search in progress, the results,
 * no result for the query, or a failure. Each state is distinct, so an empty list never has to
 * be guessed as "loading", "nothing found" or "error".
 */
sealed interface SearchUiState {
  data object Idle : SearchUiState

  data object Loading : SearchUiState

  data class Results(
    val items: List<HomeShelfItem>,
  ) : SearchUiState

  data class Empty(
    val query: String,
  ) : SearchUiState

  data object Error : SearchUiState
}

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

    /** The library searched (the one picked in the Library tab), shown and read under the field. */
    fun searchedLibraryTitle(): String? = preferences.getPreferredLibrary()?.title

    private val _state = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    val favorites: Flow<Set<String>> = favoritesPreferences.favoritesFlow

    private var searchJob: Job? = null

    fun onQueryChange(value: String) {
      _query.value = value
      searchJob?.cancel()

      if (value.isBlank()) {
        _state.value = SearchUiState.Idle
        return
      }

      // stale results are cleared right away rather than shown for the previous query
      _state.value = SearchUiState.Loading

      searchJob =
        viewModelScope.launch {
          delay(SEARCH_DEBOUNCE_MILLIS)

          val libraryId = preferences.getPreferredLibrary()?.id
          _state.value =
            when (libraryId) {
              null -> SearchUiState.Error
              else -> searchState(value, mediaChannel.searchBooks(libraryId, value, SEARCH_LIMIT))
            }
        }
    }

    fun toggleFavorite(id: String) = toggleFavoriteAndAnnounce(id, favoritesPreferences, announcements)

    private companion object {
      const val SEARCH_DEBOUNCE_MILLIS = 300L
      const val SEARCH_LIMIT = 50
    }
  }

/** The state a finished search lands in: results, nothing found for [query], or a failure. */
internal fun searchState(
  query: String,
  result: OperationResult<List<Book>>,
): SearchUiState =
  result.fold(
    onSuccess = { books ->
      when (books.isEmpty()) {
        true -> SearchUiState.Empty(query)
        false -> SearchUiState.Results(books.map { HomeShelfItem(id = it.id, title = it.title, author = it.author) })
      }
    },
    onFailure = { SearchUiState.Error },
  )
