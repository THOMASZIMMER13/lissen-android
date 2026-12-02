package org.grakovne.lissen.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.grakovne.lissen.R
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.CacheState
import org.grakovne.lissen.content.cache.persistent.CachingSessionRegistry
import org.grakovne.lissen.content.cache.persistent.ContentCachingManager
import org.grakovne.lissen.content.cache.persistent.ContentCachingProgress
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.content.cache.persistent.DownloadsSpace
import org.grakovne.lissen.content.cache.persistent.LocalCacheRepository
import org.grakovne.lissen.content.cache.temporary.CachedCoverProvider
import org.grakovne.lissen.content.cache.temporary.SeriesCoverProvider
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.DownloadOption
import org.grakovne.lissen.domain.PlayingChapter
import org.grakovne.lissen.persistence.preferences.DownloadPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.grakovne.lissen.ui.screens.settings.advanced.cache.CachedItemsPageSource
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class CachingModelView
  @Inject
  constructor(
    private val mediaProvider: LissenMediaProvider,
    private val localCacheRepository: LocalCacheRepository,
    private val contentCachingProgress: ContentCachingProgress,
    private val contentCachingManager: ContentCachingManager,
    private val cachingSessionRegistry: CachingSessionRegistry,
    private val libraryPreferences: LibraryPreferences,
    private val downloadPreferences: DownloadPreferences,
    private val cachedCoverProvider: CachedCoverProvider,
    private val seriesCoverProvider: SeriesCoverProvider,
    private val announcements: AnnouncementBus,
    private val downloadStarter: DownloadStarter,
  ) : ViewModel() {
    private val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount.asStateFlow()

    val forceCache = libraryPreferences.forceCacheFlow

    // Full, unpaged list of downloaded books used by the grouped Downloads tab
    // (Author -> Series -> books). Downloads are few, so loading them all is cheap.
    private val _allCachedItems = MutableStateFlow<List<DetailedItem>>(emptyList())
    val allCachedItems: StateFlow<List<DetailedItem>> = _allCachedItems.asStateFlow()

    // where the disk work runs: the IO pool, or the test's own dispatcher so a test can wait for
    // it (otherwise it may finish after the test and resume on a Main dispatcher already reset)
    internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    private val _activeProgress = MutableStateFlow<Map<String, CacheState>>(emptyMap())

    // Books currently downloading, with their live progress, shown at the top of the Downloads tab.
    private val _activeDownloads = MutableStateFlow<List<DownloadingItem>>(emptyList())
    val activeDownloads: StateFlow<List<DownloadingItem>> = _activeDownloads.asStateFlow()
    private val downloadTitles = mutableMapOf<String, String>()

    private val pageConfig =
      PagingConfig(
        pageSize = PAGE_SIZE,
        initialLoadSize = PAGE_SIZE,
        prefetchDistance = PAGE_SIZE,
      )

    private var pageSource: PagingSource<Int, DetailedItem>? = null
    val libraryPager: Flow<PagingData<DetailedItem>> by lazy {
      Pager(
        config = pageConfig,
        pagingSourceFactory = {
          val source = CachedItemsPageSource(localCacheRepository) { _totalCount.value = it }

          pageSource = source
          source
        },
      ).flow.cachedIn(viewModelScope)
    }

    init {
      viewModelScope.launch {
        contentCachingProgress.statusFlow.collect { (itemId, progress) ->
          // Only downloads in progress are kept: the screens only ever check for Caching (the
          // "downloaded" mark comes from Room), so a finished, idle or failed item is dropped
          // and the map never outgrows the downloads actually running.
          _activeProgress.update { active ->
            when (progress.status) {
              is CacheStatus.Caching -> active + (itemId to progress)
              else -> active - itemId
            }
          }
          updateActiveDownloads(itemId, progress)
        }
      }
    }

    private suspend fun updateActiveDownloads(
      itemId: String,
      state: CacheState,
    ) {
      when (state.status) {
        CacheStatus.Caching -> {
          val title = downloadTitles[itemId] ?: resolveTitle(itemId)
          val updated = _activeDownloads.value.toMutableList()
          val index = updated.indexOfFirst { it.id == itemId }
          val entry = DownloadingItem(id = itemId, title = title, progress = state.progress)
          if (index >= 0) updated[index] = entry else updated.add(entry)
          _activeDownloads.value = updated
        }

        CacheStatus.Completed, CacheStatus.Error -> {
          _activeDownloads.value = _activeDownloads.value.filterNot { it.id == itemId }
          downloadTitles.remove(itemId)
          if (state.status == CacheStatus.Completed) {
            fetchCachedItems()
          }
        }

        CacheStatus.Idle -> {
          Unit
        }
      }
    }

    private suspend fun resolveTitle(itemId: String): String {
      val title =
        mediaProvider
          .fetchBook(itemId)
          .fold(onSuccess = { it.title }, onFailure = { itemId })
      downloadTitles[itemId] = title
      return title
    }

    suspend fun clearShortTermCache() {
      withContext(ioDispatcher) {
        cachedCoverProvider.clearCache()
        seriesCoverProvider.clearCache()
      }
    }

    fun cache(
      mediaItem: DetailedItem,
      currentPosition: Double,
      option: DownloadOption,
    ) {
      Timber.d("User action: cache ${mediaItem.id}, option=$option, position=${currentPosition.toInt()}s")
      viewModelScope.launch { downloadStarter.start(mediaItem, currentPosition, option) }
    }

    /**
     * The download state of one book, derived from the downloads in progress: reading it no
     * longer creates an entry, so displaying a long list does not grow anything.
     */
    fun getProgress(bookId: String): Flow<CacheState> =
      _activeProgress
        .map { it[bookId] ?: IDLE }
        .distinctUntilChanged()

    /** Every downloaded book: one Room query shared by a whole list, read with `id in`. */
    val cachedBookIds: StateFlow<Set<String>> =
      contentCachingManager
        .provideCachedBookIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    /**
     * The space the downloads take and what is left, measured again when a book is added or
     * removed and when a download starts or ends (its files grow meanwhile).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val downloadsSpace: StateFlow<DownloadsSpace?> =
      // on the shared list of downloaded books, not a second query
      combine(
        cachedBookIds,
        _activeProgress.map { it.keys }.distinctUntilChanged(),
      ) { ids, _ -> ids }
        .mapLatest { contentCachingManager.measureDownloads(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    suspend fun dropCache(bookId: String) {
      Timber.d("User action: dropCache $bookId")
      contentCachingManager.dropCache(bookId)
      announcements.announce(R.string.announcement_download_removed)
    }

    /** Removes every downloaded book of the given series, with a single announcement. */
    suspend fun dropCacheForSeries(
      libraryId: String,
      seriesId: String,
    ) {
      Timber.d("User action: dropCacheForSeries $seriesId")
      localCacheRepository
        .fetchSeriesItems(libraryId, seriesId)
        .foldAsync(
          onSuccess = { books -> dropCachesAndAnnounce(books.map { it.id }) },
          onFailure = { announcements.announce(R.string.announcement_downloads_remove_failed) },
        )
    }

    /** Removes every downloaded book of the given author, with a single announcement. */
    suspend fun dropCacheForAuthor(
      libraryId: String,
      authorId: String,
    ) {
      Timber.d("User action: dropCacheForAuthor $authorId")
      localCacheRepository
        .fetchAuthorItems(libraryId, authorId)
        .foldAsync(
          onSuccess = { books -> dropCachesAndAnnounce(books.map { it.id }) },
          onFailure = { announcements.announce(R.string.announcement_downloads_remove_failed) },
        )
    }

    private suspend fun dropCachesAndAnnounce(bookIds: List<String>) {
      bookIds.forEach { contentCachingManager.dropCache(it) }
      announcements.announce(R.string.announcement_downloads_removed)
    }

    fun stopCaching(item: DetailedItem) {
      Timber.d("User action: stopCaching ${item.id}")

      cachingSessionRegistry.cancel(item.id)

      viewModelScope.launch {
        contentCachingProgress.emit(item.id, CacheState(CacheStatus.Idle))
      }
    }

    suspend fun dropCache(
      item: DetailedItem,
      chapter: PlayingChapter,
    ) {
      Timber.d("User action: dropCache ${item.id}, chapter=${chapter.id}")
      contentCachingManager.dropCache(item, chapter)
    }

    fun toggleCacheForce() {
      Timber.d("User action: toggleCacheForce (current=${localCacheUsing()})")
      when (localCacheUsing()) {
        true -> libraryPreferences.disableForceCache()
        false -> libraryPreferences.enableForceCache()
      }
    }

    fun localCacheUsing() = libraryPreferences.isForceCache()

    fun getDownloadChaptersCount() = downloadPreferences.getDownloadChaptersCount()

    fun saveDownloadChaptersCount(count: Int) = downloadPreferences.saveDownloadChaptersCount(count)

    fun provideCacheState(bookId: String): Flow<Boolean> = contentCachingManager.hasMetadataCached(bookId)

    fun provideCacheState(
      bookId: String,
      chapterId: String,
    ): Flow<Boolean> = contentCachingManager.hasMetadataCached(bookId, chapterId)

    fun provideCachedChapterIds(bookId: String): Flow<List<String>> = contentCachingManager.provideCachedChapterIds(bookId)

    fun fetchCachedItems() {
      viewModelScope.launch {
        withContext(ioDispatcher) {
          pageSource?.invalidate()
        }
      }
    }

    /** Loads every downloaded book (unpaged) for the grouped Downloads tab. */
    fun fetchAllCachedItems() {
      viewModelScope.launch {
        withContext(ioDispatcher) {
          val accumulated = mutableListOf<DetailedItem>()
          var page = 0
          while (true) {
            val pageItems =
              localCacheRepository
                .fetchDetailedItems(pageSize = ALL_ITEMS_PAGE_SIZE, pageNumber = page)
                .fold(onSuccess = { it.items }, onFailure = { emptyList() })

            accumulated.addAll(pageItems)
            if (pageItems.size < ALL_ITEMS_PAGE_SIZE) break
            page++
          }
          _allCachedItems.value = accumulated
        }
      }
    }

    /** Removes several downloaded books at once (used by the group-level delete actions). */
    suspend fun dropCache(itemIds: List<String>) {
      itemIds.forEach { contentCachingManager.dropCache(it) }
    }

    suspend fun fetchLatestUpdate(libraryId: String) = localCacheRepository.fetchLatestUpdate(libraryId)

    companion object {
      private const val PAGE_SIZE = 20
      private const val ALL_ITEMS_PAGE_SIZE = 100

      // keeps the shared query alive across a quick screen change or rotation
      private const val STOP_TIMEOUT_MS = 5_000L

      private val IDLE = CacheState(CacheStatus.Idle)
    }
  }

/** A book currently being downloaded, with live progress in the 0.0..1.0 range. */
data class DownloadingItem(
  val id: String,
  val title: String,
  val progress: Double,
)
