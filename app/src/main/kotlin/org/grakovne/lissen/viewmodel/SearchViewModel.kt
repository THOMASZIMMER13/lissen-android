package org.grakovne.lissen.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.announcement.toggleFavoriteAndAnnounce
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.content.search.MatchField
import org.grakovne.lissen.content.search.SearchIndexRepository
import org.grakovne.lissen.content.search.SearchIndexState
import org.grakovne.lissen.content.search.SearchOutcome
import org.grakovne.lissen.content.search.searchIndex
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.ListeningState
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject

/**
 * What the Search tab shows (and speaks): nothing typed yet, the index being prepared, a search
 * in progress, the results, no result for the query, or a failure. Each state is distinct, so
 * an empty list never has to be guessed as "loading", "nothing found" or "error".
 */
sealed interface SearchUiState {
  data object Idle : SearchUiState

  data object Loading : SearchUiState

  /** The search index is being built the first time; [percent] moves by quarters. */
  data class Preparing(
    val percent: Int,
  ) : SearchUiState

  /** [items] are the best matches (at most the display limit), [total] counts every match. */
  data class Results(
    val items: List<SearchResultItem>,
    val total: Int,
  ) : SearchUiState

  data class Empty(
    val query: String,
  ) : SearchUiState

  data object Error : SearchUiState
}

/** The "Listening state" filter of the search. */
enum class ListeningFilter {
  ALL,
  NOT_STARTED,
  IN_PROGRESS,
  FINISHED,
}

/**
 * The search filters: downloaded books only, a listening state, and the one field searched in
 * ([field] null: everywhere). Kept until changed, from one search to the next.
 */
data class SearchFilters(
  val downloadedOnly: Boolean = false,
  val listening: ListeningFilter = ListeningFilter.ALL,
  val field: MatchField? = null,
) {
  val active: Boolean get() = this != SearchFilters()

  // `this.field`: inside an accessor a bare `field` would be the property's own backing field
  internal val fields: Set<MatchField> get() = this.field?.let { setOf(it) } ?: MatchField.entries.toSet()

  /** Whether book [id] passes the downloaded and listening-state filters (a book without progress is not started). */
  internal fun accepts(
    id: String,
    downloaded: Set<String>,
    states: Map<String, ListeningState>,
  ): Boolean {
    if (downloadedOnly && id !in downloaded) return false

    val state = states[id] ?: ListeningState.NOT_STARTED
    return when (listening) {
      ListeningFilter.ALL -> true
      ListeningFilter.NOT_STARTED -> state == ListeningState.NOT_STARTED
      ListeningFilter.IN_PROGRESS -> state == ListeningState.IN_PROGRESS
      ListeningFilter.FINISHED -> state == ListeningState.FINISHED
    }
  }
}

/** A result row; [matchField] says why it is listed when the match is not in the title. */
data class SearchResultItem(
  val id: String,
  val title: String,
  val author: String?,
  val matchField: MatchField? = null,
  val matchText: String? = null,
)

/**
 * Backs the Search tab. A books library is searched in the app, on its search index (every book
 * with its title, author, series, narrator, subtitle): tolerant to accents, word order and typos,
 * and independent of the server's search. The server search is the fallback when the index could
 * not be built, and "Downloaded only" searches the downloaded books.
 */
@HiltViewModel
class SearchViewModel
  @Inject
  constructor(
    private val mediaChannel: LissenMediaProvider,
    private val preferences: LibraryPreferences,
    private val favoritesPreferences: FavoritesPreferences,
    private val announcements: AnnouncementBus,
    private val searchIndexRepository: SearchIndexRepository,
    private val downloadStarter: DownloadStarter,
  ) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _state = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    val favorites: Flow<Set<String>> = favoritesPreferences.favoritesFlow

    // where the ranking runs: off the main thread, replaceable in tests
    internal var computation: CoroutineDispatcher = Dispatchers.Default

    private var searchJob: Job? = null

    init {
      indexedLibraryId()?.let { libraryId ->
        viewModelScope.launch { searchIndexRepository.prepare(libraryId) }
      }

      // a query typed while the index was being prepared runs as soon as it is ready
      viewModelScope.launch {
        searchIndexRepository.state.collect { index ->
          if (_state.value !is SearchUiState.Preparing) return@collect

          when (index) {
            is SearchIndexState.Building -> _state.value = SearchUiState.Preparing(quarter(index.percent))
            else -> _query.value.takeIf { it.isNotBlank() }?.let { search(it) }
          }
        }
      }
    }

    /** The library searched (the one picked in the Library tab), shown and read under the field. */
    fun searchedLibraryTitle(): String? = preferences.getPreferredLibrary()?.title

    /** Whether this library is searched on the index, which the user can then rebuild. */
    fun usesSearchIndex(): Boolean = indexedLibraryId() != null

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
          search(value)
        }
    }

    /** The user's "update the search index": a full rebuild, then the current query again. */
    fun rebuildIndex() {
      val libraryId = indexedLibraryId() ?: return

      viewModelScope.launch {
        searchIndexRepository.rebuild(libraryId)
        _query.value.takeIf { it.isNotBlank() }?.let { search(it) }
      }
    }

    private val _filters = MutableStateFlow(SearchFilters())
    val filters: StateFlow<SearchFilters> = _filters.asStateFlow()

    // what the filters are checked against: the downloaded books (given by the screen) and the
    // listening states (asked when the tab opens)
    private var downloadedIds: Set<String> = emptySet()
    private var listeningStates: Map<String, ListeningState> = emptyMap()

    fun setFilters(value: SearchFilters) {
      _filters.value = value
      searchAgain()
    }

    fun clearFilters() = setFilters(SearchFilters())

    /** The downloaded books changed: the results follow when "Downloaded" is on. */
    fun updateDownloaded(ids: Set<String>) {
      if (ids == downloadedIds) return
      downloadedIds = ids
      if (_filters.value.downloadedOnly) searchAgain()
    }

    /** Asks the listening state of the books (one request), when the Search tab opens. */
    fun refreshListeningStates() {
      val libraryId = preferences.getPreferredLibrary()?.id ?: return
      viewModelScope.launch {
        listeningStates = mediaChannel.fetchListeningStates(libraryId)
        if (_filters.value.listening != ListeningFilter.ALL) searchAgain()
      }
    }

    private fun searchAgain() {
      val value = _query.value.takeIf { it.isNotBlank() } ?: return
      searchJob?.cancel()
      searchJob = viewModelScope.launch { search(value) }
    }

    fun toggleFavorite(id: String) = toggleFavoriteAndAnnounce(id, favoritesPreferences, announcements)

    /** The result's "Download" action, as on Home: a whole book, or a podcast's next episodes. */
    fun download(id: String) {
      viewModelScope.launch { downloadStarter.quickDownload(id) }
    }

    private suspend fun search(value: String) {
      val libraryId = preferences.getPreferredLibrary()?.id
      val filters = _filters.value
      val downloaded = downloadedIds
      val states = listeningStates
      val accept: (String) -> Boolean = { filters.accepts(it, downloaded, states) }

      _state.value =
        when {
          libraryId == null -> {
            SearchUiState.Error
          }

          indexedLibraryId() == null -> {
            searchState(value, mediaChannel.searchBooks(libraryId, value, SERVER_SEARCH_LIMIT)).filtered(value, accept)
          }

          else -> {
            when (val index = searchIndexRepository.state.value) {
              is SearchIndexState.Ready -> {
                indexedSearchState(
                  value,
                  withContext(computation) {
                    searchIndex(index.entries, value, DISPLAY_LIMIT, fields = filters.fields, accept = { accept(it.id) })
                  },
                )
              }

              is SearchIndexState.Building -> {
                SearchUiState.Preparing(quarter(index.percent))
              }

              SearchIndexState.Missing -> {
                SearchUiState.Preparing(0)
              }

              // the index could not be built (offline, server error): ask the server instead
              SearchIndexState.Failed -> {
                searchState(value, mediaChannel.searchBooks(libraryId, value, SERVER_SEARCH_LIMIT)).filtered(value, accept)
              }
            }
          }
        }
    }

    /** The books library searched on the index; null for podcasts and in "Downloaded only". */
    private fun indexedLibraryId(): String? =
      preferences
        .getPreferredLibrary()
        ?.takeIf { it.type == LibraryType.LIBRARY && preferences.isForceCache().not() }
        ?.id

    private companion object {
      const val SEARCH_DEBOUNCE_MILLIS = 300L
      const val SERVER_SEARCH_LIMIT = 50
      const val DISPLAY_LIMIT = 200
    }
  }

/**
 * A server search's results passed through the filters (the server knows nothing of them);
 * "Search in" does not apply there, the server choosing its own fields.
 */
internal fun SearchUiState.filtered(
  query: String,
  accept: (String) -> Boolean,
): SearchUiState =
  when (this) {
    is SearchUiState.Results -> {
      val kept = items.filter { accept(it.id) }
      if (kept.isEmpty()) SearchUiState.Empty(query) else SearchUiState.Results(kept, kept.size)
    }

    else -> {
      this
    }
  }

/** The preparation progress by quarters, so it is not re-announced at every page. */
internal fun quarter(percent: Int): Int = (percent.coerceIn(0, 100) / 25) * 25

/** The state a search on the index lands in: the ranked results, or nothing found. */
internal fun indexedSearchState(
  query: String,
  outcome: SearchOutcome,
): SearchUiState =
  when (outcome.total) {
    0 -> {
      SearchUiState.Empty(query)
    }

    else -> {
      SearchUiState.Results(
        items =
          outcome.hits.map { hit ->
            SearchResultItem(
              id = hit.entry.id,
              title = hit.entry.title,
              author = hit.entry.author,
              matchField = hit.field.takeIf { it != MatchField.TITLE },
              matchText = hit.fieldText.takeIf { hit.field != MatchField.TITLE },
            )
          },
        total = outcome.total,
      )
    }
  }

/** The state a server (or downloaded-only) search lands in: results, nothing found, or a failure. */
internal fun searchState(
  query: String,
  result: OperationResult<List<Book>>,
): SearchUiState =
  result.fold(
    onSuccess = { books ->
      when (books.isEmpty()) {
        true -> {
          SearchUiState.Empty(query)
        }

        false -> {
          SearchUiState.Results(
            items = books.map { SearchResultItem(id = it.id, title = it.title, author = it.author) },
            total = books.size,
          )
        }
      }
    },
    onFailure = { SearchUiState.Error },
  )
