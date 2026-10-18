package org.grakovne.lissen.content.search

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.Keep
import com.squareup.moshi.JsonClass
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.moshi
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.SearchEntry
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SearchIndexState {
  /** Nothing loaded yet. */
  data object Missing : SearchIndexState

  /** First build in progress (a later refresh keeps the current index Ready instead). */
  data class Building(
    val percent: Int,
  ) : SearchIndexState

  data class Ready(
    val entries: List<IndexedEntry>,
  ) : SearchIndexState

  /** The first build failed (offline, server error): search falls back to the server. */
  data object Failed : SearchIndexState
}

@Keep
@JsonClass(generateAdapter = true)
data class SearchIndexFile(
  val libraryId: String,
  val builtAt: Long,
  val entries: List<SearchEntry>,
)

/**
 * The in-app search index of the selected library: every book with its title, subtitle, author,
 * narrator and series, kept in a file so it is there at once, offline too. A library of 6,000
 * books is about 8 MB to fetch but 1 MB to keep. Built once by pages, then on each opening of the
 * Search tab only the most recently added books are fetched, and a full rebuild (for edits and
 * deletions) runs once a day on an unmetered network, or when the user asks.
 */
@Singleton
class SearchIndexRepository
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val mediaProvider: LissenMediaProvider,
    private val announcements: AnnouncementBus,
  ) {
    internal var clock: () -> Long = { System.currentTimeMillis() }
    internal var dispatcher: CoroutineDispatcher = Dispatchers.IO
    internal var isUnmeteredNetwork: () -> Boolean = {
      context.getSystemService(ConnectivityManager::class.java)?.let {
        it.activeNetwork != null && it.isActiveNetworkMetered.not()
      } ?: false
    }

    private val _state = MutableStateFlow<SearchIndexState>(SearchIndexState.Missing)
    val state: StateFlow<SearchIndexState> = _state.asStateFlow()

    private val lock = Mutex()
    private val adapter = moshi.adapter(SearchIndexFile::class.java)
    private val file: File get() = File(context.filesDir, FILE_NAME)

    private var libraryId: String? = null
    private var entries: List<SearchEntry> = emptyList()
    private var builtAt: Long = 0

    /**
     * Makes the index of [libraryId] available (from the saved file, else built), then keeps it
     * current: a daily rebuild on an unmetered network, otherwise just the newly added books.
     */
    suspend fun prepare(libraryId: String) =
      withContext(dispatcher) {
        lock.withLock {
          val current = this@SearchIndexRepository.libraryId == libraryId && _state.value is SearchIndexState.Ready

          if (current.not()) {
            when (val saved = load()?.takeIf { it.libraryId == libraryId }) {
              // first time for this library: a fresh build is already current
              null -> {
                build(libraryId, keepCurrent = false)
                return@withLock
              }

              else -> {
                publish(libraryId, saved.entries, saved.builtAt)
              }
            }
          }

          when (clock() - builtAt >= REBUILD_AFTER_MS && isUnmeteredNetwork()) {
            true -> build(libraryId, keepCurrent = true)
            false -> addNewest(libraryId)
          }
        }
      }

    /** The user's "update the search index": a full rebuild, its outcome announced. */
    suspend fun rebuild(libraryId: String): Boolean =
      withContext(dispatcher) {
        lock.withLock {
          val keepCurrent = this@SearchIndexRepository.libraryId == libraryId && _state.value is SearchIndexState.Ready
          build(libraryId, keepCurrent).also { built ->
            when (built) {
              true -> announcements.announce(R.string.announcement_search_index_updated, entries.size)
              false -> announcements.announce(R.string.announcement_search_index_failed)
            }
          }
        }
      }

    /**
     * Fetches every book, page by page. The first build reports its progress; a refresh
     * ([keepCurrent]) leaves the current index searchable until the new one replaces it, and
     * keeps it if the refresh fails.
     */
    private suspend fun build(
      libraryId: String,
      keepCurrent: Boolean,
    ): Boolean {
      Timber.d("Building the search index")
      if (keepCurrent.not()) _state.value = SearchIndexState.Building(percent = 0)

      val fetched = mutableListOf<SearchEntry>()
      var page = 0
      var total: Int

      do {
        when (val result = mediaProvider.fetchSearchIndexPage(libraryId, PAGE_SIZE, page)) {
          is OperationResult.Success -> {
            total = result.data.total
            fetched += result.data.entries
            if (keepCurrent.not() && total > 0) {
              _state.value = SearchIndexState.Building(percent = (fetched.size * 100 / total).coerceAtMost(100))
            }
            if (result.data.entries.isEmpty()) break
          }

          is OperationResult.Error -> {
            Timber.w("Search index not built: ${result.code}")
            if (keepCurrent.not()) _state.value = SearchIndexState.Failed
            return false
          }
        }
        page++
      } while (fetched.size < total)

      publish(libraryId, fetched.distinctBy { it.id }, clock())
      save()
      Timber.d("Search index built: ${entries.size} books")
      return true
    }

    /** Adds the books added since the index was built (the newest page only, cheap). */
    private suspend fun addNewest(libraryId: String) {
      val newest =
        when (val result = mediaProvider.fetchSearchIndexPage(libraryId, NEWEST_PAGE_SIZE, 0, newestFirst = true)) {
          is OperationResult.Success -> result.data.entries
          is OperationResult.Error -> return
        }

      val known = entries.mapTo(HashSet()) { it.id }
      val added = newest.filter { it.id !in known }
      if (added.isEmpty()) return

      Timber.d("Search index: ${added.size} new book(s)")
      publish(libraryId, added + entries, builtAt)
      save()
    }

    private fun publish(
      libraryId: String,
      entries: List<SearchEntry>,
      builtAt: Long,
    ) {
      this.libraryId = libraryId
      this.entries = entries
      this.builtAt = builtAt
      _state.value = SearchIndexState.Ready(entries.map(::IndexedEntry))
    }

    private fun load(): SearchIndexFile? =
      runCatching { file.takeIf { it.exists() }?.let { adapter.fromJson(it.readText()) } }
        .onFailure { Timber.w(it, "Search index file unreadable, it will be rebuilt") }
        .getOrNull()

    /** Written to a temporary file then renamed, so an interruption never leaves half an index. */
    private fun save() {
      val id = libraryId ?: return
      runCatching {
        val temporary = File(context.filesDir, "$FILE_NAME.tmp")
        temporary.writeText(adapter.toJson(SearchIndexFile(id, builtAt, entries)))
        if (temporary.renameTo(file).not()) {
          file.delete()
          temporary.renameTo(file)
        }
      }.onFailure { Timber.w(it, "Search index not saved") }
    }

    internal companion object {
      const val PAGE_SIZE = 500
      const val NEWEST_PAGE_SIZE = 50
      const val REBUILD_AFTER_MS = 24 * 60 * 60 * 1000L
      private const val FILE_NAME = "search_index.json"
    }
  }
