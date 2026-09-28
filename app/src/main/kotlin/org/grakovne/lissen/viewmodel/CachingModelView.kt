package org.grakovne.lissen.viewmodel

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.grakovne.lissen.content.cache.persistent.CacheState
import org.grakovne.lissen.content.cache.persistent.CachingSessionRegistry
import org.grakovne.lissen.content.cache.persistent.ContentCachingManager
import org.grakovne.lissen.content.cache.persistent.ContentCachingProgress
import org.grakovne.lissen.content.cache.persistent.ContentCachingService
import org.grakovne.lissen.content.cache.persistent.LocalCacheRepository
import org.grakovne.lissen.content.cache.temporary.CachedCoverProvider
import org.grakovne.lissen.content.cache.temporary.SeriesCoverProvider
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.domain.ContentCachingTask
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.DownloadOption
import org.grakovne.lissen.domain.PlayingChapter
import org.grakovne.lissen.persistence.preferences.DownloadPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.grakovne.lissen.ui.screens.settings.advanced.cache.CachedItemsPageSource
import timber.log.Timber
import java.io.Serializable
import javax.inject.Inject

@HiltViewModel
class CachingModelView
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val localCacheRepository: LocalCacheRepository,
    private val contentCachingProgress: ContentCachingProgress,
    private val contentCachingManager: ContentCachingManager,
    private val cachingSessionRegistry: CachingSessionRegistry,
    private val libraryPreferences: LibraryPreferences,
    private val downloadPreferences: DownloadPreferences,
    private val cachedCoverProvider: CachedCoverProvider,
    private val seriesCoverProvider: SeriesCoverProvider,
  ) : ViewModel() {
    private val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount.asStateFlow()

    val forceCache = libraryPreferences.forceCacheFlow

    // Full, unpaged list of downloaded books used by the grouped Downloads tab
    // (Author -> Series -> books). Downloads are few, so loading them all is cheap.
    private val _allCachedItems = MutableStateFlow<List<DetailedItem>>(emptyList())
    val allCachedItems: StateFlow<List<DetailedItem>> = _allCachedItems.asStateFlow()

    private val _bookCachingProgress = mutableMapOf<String, MutableStateFlow<CacheState>>()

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
          val flow =
            _bookCachingProgress.getOrPut(itemId) {
              MutableStateFlow(progress)
            }
          flow.value = progress
        }
      }
    }

    suspend fun clearShortTermCache() {
      withContext(Dispatchers.IO) {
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
      val task =
        ContentCachingTask(
          itemId = mediaItem.id,
          options = option,
          currentPosition = currentPosition,
          libraryType = mediaItem.libraryType,
        )

      val intent =
        Intent(context, ContentCachingService::class.java).apply {
          action = ContentCachingService.CACHE_ITEM_ACTION
          putExtra(ContentCachingService.CACHING_TASK_EXTRA, task as Serializable)
        }

      if (ContentCachingService.requestStart(context, intent).not()) {
        viewModelScope.launch {
          contentCachingProgress.emit(task.itemId, CacheState(CacheStatus.Error))
        }
      }
    }

    fun getProgress(bookId: String) =
      _bookCachingProgress
        .getOrPut(bookId) { MutableStateFlow(CacheState(CacheStatus.Idle)) }

    suspend fun dropCache(bookId: String) {
      Timber.d("User action: dropCache $bookId")
      contentCachingManager.dropCache(bookId)
    }

    /** Removes every downloaded book of the given series. */
    suspend fun dropCacheForSeries(
      libraryId: String,
      seriesId: String,
    ) {
      Timber.d("User action: dropCacheForSeries $seriesId")
      localCacheRepository
        .fetchSeriesItems(libraryId, seriesId)
        .foldAsync(
          onSuccess = { books -> books.forEach { contentCachingManager.dropCache(it.id) } },
          onFailure = { },
        )
    }

    /** Removes every downloaded book of the given author. */
    suspend fun dropCacheForAuthor(
      libraryId: String,
      authorId: String,
    ) {
      Timber.d("User action: dropCacheForAuthor $authorId")
      localCacheRepository
        .fetchAuthorItems(libraryId, authorId)
        .foldAsync(
          onSuccess = { books -> books.forEach { contentCachingManager.dropCache(it.id) } },
          onFailure = { },
        )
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
        withContext(Dispatchers.IO) {
          pageSource?.invalidate()
        }
      }
    }

    /** Loads every downloaded book (unpaged) for the grouped Downloads tab. */
    fun fetchAllCachedItems() {
      viewModelScope.launch {
        withContext(Dispatchers.IO) {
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
    }
  }
