package org.grakovne.lissen.viewmodel

import androidx.annotation.StringRes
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
import kotlinx.coroutines.withTimeoutOrNull
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.announcement.toggleFavoriteAndAnnounce
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.content.home.HomeSnapshot
import org.grakovne.lissen.content.home.HomeSnapshotStore
import org.grakovne.lissen.content.home.SnapshotBook
import org.grakovne.lissen.domain.LibraryType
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
    private val snapshots: HomeSnapshotStore,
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

    // True when the server could not be reached (no network, server down): Home then shows the
    // downloaded books instead of an error, and says so.
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    // the favorites as last set, to show the downloaded ones offline
    private var favoriteIds: Set<String> = emptySet()

    // Milliseconds on a monotonic clock; replaceable in tests.
    internal var clock: () -> Long = { System.nanoTime() / 1_000_000 }

    private var lastSuccessAt: Long? = null
    private var lastLibraryId: String? = null

    // Favorites already resolved, so adding or removing one does not fetch all the others again.
    // Declared before `init`: the collection below may run at once and needs it initialised.
    private val resolvedFavorites = mutableMapOf<String, HomeShelfItem>()

    init {
      viewModelScope.launch {
        // The last Home loaded from the server, shown at once (no "Loading"), while refresh()
        // asks the server and replaces it silently. Its favorites are known, so they stay shown
        // even if the server cannot be asked about them.
        preferences.getPreferredLibrary()?.id?.let { libraryId ->
          snapshots.load(libraryId)?.let { showSnapshot(it) }
        }

        // Keep the resolved favorites shelf in sync as favorites are added/removed.
        favoritesPreferences.favoritesFlow.collect { ids -> resolveFavorites(ids) }
      }
    }

    private fun showSnapshot(snapshot: HomeSnapshot) {
      // anything already loaded from the server is newer: the copy only fills what is empty
      if (_continueListening.value.isEmpty()) {
        _continueListening.value =
          snapshot.continueListening.map {
            RecentBook(
              id = it.id,
              title = it.title,
              subtitle = it.subtitle,
              author = it.author,
              listenedPercentage = it.listenedPercentage,
              listenedLastUpdate = it.listenedLastUpdate,
            )
          }
      }
      if (_newBooks.value.isEmpty()) {
        _newBooks.value = snapshot.newBooks.map { HomeShelfItem(id = it.id, title = it.title, author = it.author) }
      }
      snapshot.favorites.forEach { resolvedFavorites.putIfAbsent(it.id, HomeShelfItem(it.id, it.title, it.author)) }
    }

    /** The Home just loaded from the server, kept for the next launch. */
    private fun saveSnapshot(libraryId: String) {
      val snapshot =
        HomeSnapshot(
          libraryId = libraryId,
          continueListening =
            _continueListening.value.map {
              SnapshotBook(
                id = it.id,
                title = it.title,
                author = it.author,
                subtitle = it.subtitle,
                listenedPercentage = it.listenedPercentage,
                listenedLastUpdate = it.listenedLastUpdate,
              )
            },
          newBooks = _newBooks.value.map { SnapshotBook(id = it.id, title = it.title, author = it.author) },
          favorites = _favoriteBooks.value.map { SnapshotBook(id = it.id, title = it.title, author = it.author) },
        )
      viewModelScope.launch { snapshots.save(snapshot) }
    }

    /**
     * Reloads the shelves. The screen calls it each time the tab is shown; within
     * [HOME_FRESHNESS_MS] of a successful load (same library) that is a no-op, so switching tabs
     * back and forth no longer hits the server. [force] (the Refresh button, Retry) always
     * reloads, and says the outcome, since the listener asked for it.
     */
    fun refresh(force: Boolean = false) {
      val libraryId = preferences.getPreferredLibrary()?.id ?: return

      val needed =
        shouldRefresh(
          lastSuccessAt = lastSuccessAt.takeIf { libraryId == lastLibraryId },
          now = clock(),
          lastFailed = _loadFailed.value,
          loading = _loading.value,
          force = force,
        )
      if (needed.not()) return

      // A single coroutine so `loading` flips to false only once both shelves are resolved,
      // which drives the polite "loading" announcement for screen readers.
      viewModelScope.launch {
        _loading.value = true

        // Both shelves are fetched concurrently; each reports whether it succeeded.
        val results =
          coroutineScope {
            listOf(
              async {
                answeredInTime { mediaChannel.fetchRecentListenedBooks(libraryId) }
                  .fold(
                    onSuccess = {
                      _continueListening.value = it
                      true
                    },
                    onFailure = { false },
                  )
              },
              async {
                answeredInTime { mediaChannel.fetchRecentlyAddedBooks(libraryId) }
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

        val failed = results.any { it.not() }
        val wasOffline = _offline.value

        when (failed) {
          // The server did not answer: the downloaded books instead of an error. The next visit
          // tries the server again (no success is recorded).
          true -> {
            showDownloaded(libraryId)
            _offline.value = true
            _loadFailed.value = false
          }

          false -> {
            _offline.value = false
            _loadFailed.value = false
            lastSuccessAt = clock()
            lastLibraryId = libraryId
            saveSnapshot(libraryId)
          }
        }
        _loading.value = false

        when {
          // said once when Home switches to the downloaded books, and whenever asked
          failed && (force || wasOffline.not()) -> announcements.announce(R.string.announcement_home_offline)

          failed.not() && force -> announcements.announce(R.string.announcement_home_refreshed)
        }
      }
    }

    /**
     * A server that is switched off but still reachable on the network makes the connection wait
     * for the HTTP client's own timeouts (about 20 s) before failing. Home does not wait that
     * long: after [HOME_SERVER_TIMEOUT_MS] the request is cancelled (Retrofit calls are) and
     * treated as unanswered, so the downloaded books are shown instead.
     */
    private suspend fun <T> answeredInTime(request: suspend () -> OperationResult<T>): OperationResult<T> =
      withTimeoutOrNull(HOME_SERVER_TIMEOUT_MS) { request() }
        ?: OperationResult.Error(OperationError.NetworkError, "No answer within ${HOME_SERVER_TIMEOUT_MS}ms")

    /**
     * Home without the server: the downloaded books in progress, every downloaded book (in place
     * of "recently added"), and the downloaded favorites. Read from the phone only.
     */
    private suspend fun showDownloaded(libraryId: String) {
      _continueListening.value = mediaChannel.fetchDownloadedRecentBooks(libraryId).fold({ it }, { emptyList() })

      val downloaded =
        mediaChannel
          .fetchDownloadedBooks(libraryId)
          .fold({ books -> books.map { HomeShelfItem(id = it.id, title = it.title, author = it.author) } }, { emptyList() })
      _newBooks.value = downloaded

      // only the downloaded favorites: the others (known from the saved Home or an earlier load)
      // could not be played without the server
      val downloadedById = downloaded.associateBy { it.id }
      _favoriteBooks.value = favoriteIds.mapNotNull { downloadedById[it] }
    }

    /**
     * Keeps the favorites shelf in the user's order. Only favorites not resolved yet are fetched
     * (concurrently); removed ones are dropped locally; a failed fetch is retried next time.
     */
    private suspend fun resolveFavorites(ids: Set<String>) {
      favoriteIds = ids
      resolvedFavorites.keys.retainAll(ids)

      val missing = ids - resolvedFavorites.keys
      val fetched =
        coroutineScope {
          missing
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
      fetched.forEach { resolvedFavorites[it.id] = it }

      _favoriteBooks.value = ids.mapNotNull { resolvedFavorites[it] }
    }

    fun toggleFavorite(id: String) = toggleFavoriteAndAnnounce(id, favoritesPreferences, announcements)

    /** The row's quick "Download" action: a whole book, or a podcast's next episodes. */
    fun download(id: String) {
      viewModelScope.launch { downloadStarter.quickDownload(id) }
    }

    /** Whether "Continue listening" rows offer to be removed or marked finished: books libraries only. */
    fun canUpdateContinueListening(): Boolean = preferences.getPreferredLibrary()?.type == LibraryType.LIBRARY

    /** A book started by mistake: off "Continue listening", its position kept on the server. */
    fun removeFromContinueListening(id: String) =
      updateContinueListening(id, R.string.announcement_removed_from_continue_listening) {
        mediaChannel.removeFromContinueListening(id)
      }

    /** A book finished elsewhere or not to be resumed: marked finished, so it leaves the shelf too. */
    fun markAsFinished(id: String) =
      updateContinueListening(id, R.string.announcement_marked_as_finished) {
        mediaChannel.markAsFinished(id)
      }

    /**
     * Both change the server, so they need it: on success the book leaves the shelf at once and
     * the outcome is said with its title; on failure (offline...) nothing changes and that is said.
     */
    private fun updateContinueListening(
      id: String,
      @StringRes success: Int,
      request: suspend () -> OperationResult<Unit>,
    ) {
      val title =
        _continueListening.value
          .firstOrNull { it.id == id }
          ?.title
          .orEmpty()

      viewModelScope.launch {
        request().fold(
          onSuccess = {
            _continueListening.value = _continueListening.value.filterNot { it.id == id }
            announcements.announce(success, title)
          },
          onFailure = { announcements.announce(R.string.announcement_continue_listening_update_failed) },
        )
      }
    }
  }

/** How long Home waits for the server before showing the downloaded books instead. */
internal const val HOME_SERVER_TIMEOUT_MS = 5_000L

/** How long a successful Home load stays fresh enough to skip reloading on a tab switch. */
internal const val HOME_FRESHNESS_MS = 60_000L

/**
 * Whether Home should reload: never on top of a load in progress; always when asked, after a
 * failure, the first time or for another library; otherwise once the last success is older
 * than [HOME_FRESHNESS_MS]. [lastSuccessAt] is null when there was none for this library.
 */
internal fun shouldRefresh(
  lastSuccessAt: Long?,
  now: Long,
  lastFailed: Boolean,
  loading: Boolean,
  force: Boolean,
): Boolean =
  when {
    loading -> false
    force -> true
    lastFailed -> true
    lastSuccessAt == null -> true
    else -> now - lastSuccessAt >= HOME_FRESHNESS_MS
  }

/** Minimal display model shared by the Home shelves. */
data class HomeShelfItem(
  val id: String,
  val title: String,
  val author: String?,
)
