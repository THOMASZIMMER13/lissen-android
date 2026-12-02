package org.grakovne.lissen.viewmodel

import androidx.lifecycle.viewModelScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.content.cache.persistent.CacheState
import org.grakovne.lissen.content.cache.persistent.CachingSessionRegistry
import org.grakovne.lissen.content.cache.persistent.ContentCachingManager
import org.grakovne.lissen.content.cache.persistent.ContentCachingProgress
import org.grakovne.lissen.content.cache.persistent.DownloadStarter
import org.grakovne.lissen.content.cache.persistent.LocalCacheRepository
import org.grakovne.lissen.content.cache.temporary.CachedCoverProvider
import org.grakovne.lissen.content.cache.temporary.SeriesCoverProvider
import org.grakovne.lissen.domain.BookChapterState
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.PlayingChapter
import org.grakovne.lissen.persistence.preferences.DownloadPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CachingModelViewTest {
  private val testDispatcher = UnconfinedTestDispatcher()
  private val downloadStarter = mockk<DownloadStarter>(relaxed = true)
  private val mediaProvider = mockk<LissenMediaProvider>(relaxed = true)
  private val localCacheRepository = mockk<LocalCacheRepository>(relaxed = true)
  private val contentCachingProgress = mockk<ContentCachingProgress>(relaxed = true)
  private val contentCachingManager = mockk<ContentCachingManager>(relaxed = true)
  private val cachingSessionRegistry = mockk<CachingSessionRegistry>(relaxed = true)
  private val libraryPreferences = mockk<LibraryPreferences>(relaxed = true)
  private val downloadPreferences = mockk<DownloadPreferences>(relaxed = true)
  private val cachedCoverProvider = mockk<CachedCoverProvider>(relaxed = true)
  private val seriesCoverProvider = mockk<SeriesCoverProvider>(relaxed = true)
  private val announcements = mockk<AnnouncementBus>(relaxed = true)

  private val statusFlow = MutableSharedFlow<Pair<String, CacheState>>(replay = 1)
  private val cachedIds = MutableStateFlow<Set<String>>(emptySet())

  private lateinit var viewModel: CachingModelView

  @BeforeEach
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    every { contentCachingProgress.statusFlow } returns statusFlow
    every { contentCachingManager.provideCachedBookIds() } returns cachedIds
    every { libraryPreferences.forceCacheFlow } returns flowOf(false)
    // A download in progress resolves its title through fetchBook; a relaxed mock would return
    // an object of the wrong generic type, so answer explicitly (the item id is used as title).
    coEvery { mediaProvider.fetchBook(any(), any()) } returns OperationResult.Error(OperationError.InternalError)

    viewModel =
      CachingModelView(
        mediaProvider,
        localCacheRepository,
        contentCachingProgress,
        contentCachingManager,
        cachingSessionRegistry,
        libraryPreferences,
        downloadPreferences,
        cachedCoverProvider,
        seriesCoverProvider,
        announcements,
        downloadStarter,
      ).also {
        // the disk work runs on the test's dispatcher: it ends with the test, never after it
        it.ioDispatcher = testDispatcher
      }
  }

  @AfterEach
  fun teardown() {
    Dispatchers.resetMain()
  }

  @Nested
  inner class TotalCount {
    @Test
    fun `totalCount is initially 0`() {
      assertEquals(0, viewModel.totalCount.value)
    }
  }

  @Nested
  inner class CacheProgress {
    @Test
    fun `getProgress is Idle for a book that is not downloading`() =
      runTest(testDispatcher) {
        assertEquals(CacheStatus.Idle, viewModel.getProgress("unknown-book").first().status)
      }

    @Test
    fun `progress updates from contentCachingProgress`() =
      runTest(testDispatcher) {
        statusFlow.emit("book-1" to CacheState(CacheStatus.Caching, 0.5))

        val progress = viewModel.getProgress("book-1").first()
        assertEquals(CacheStatus.Caching, progress.status)
        assertEquals(0.5, progress.progress)
      }

    @Test
    fun `a finished or failed download is dropped and reads Idle again`() =
      runTest(testDispatcher) {
        statusFlow.emit("book-1" to CacheState(CacheStatus.Caching, 0.5))
        statusFlow.emit("book-2" to CacheState(CacheStatus.Caching, 0.2))

        statusFlow.emit("book-1" to CacheState(CacheStatus.Completed))
        statusFlow.emit("book-2" to CacheState(CacheStatus.Error))

        assertEquals(CacheStatus.Idle, viewModel.getProgress("book-1").first().status)
        assertEquals(CacheStatus.Idle, viewModel.getProgress("book-2").first().status)
      }

    @Test
    fun `reading the state of a book does not start tracking it`() =
      runTest(testDispatcher) {
        repeat(100) { viewModel.getProgress("book-$it").first() }

        // a later download of one of them is still seen: nothing was cached for the reads
        statusFlow.emit("book-7" to CacheState(CacheStatus.Caching, 0.3))
        assertEquals(CacheStatus.Caching, viewModel.getProgress("book-7").first().status)
      }
  }

  @Nested
  inner class CachedBookIds {
    @Test
    fun `the downloaded books come from one shared query`() =
      runTest(testDispatcher) {
        cachedIds.value = setOf("book-1", "book-2")

        assertEquals(setOf("book-1", "book-2"), viewModel.cachedBookIds.first { it.isNotEmpty() })
        verify(exactly = 1) { contentCachingManager.provideCachedBookIds() }
      }
  }

  @Nested
  inner class ProvideCacheState {
    @Test
    fun `provideCacheState delegates to contentCachingManager`() {
      every { contentCachingManager.hasMetadataCached("book-1") } returns flowOf(true)

      val flow = viewModel.provideCacheState("book-1")

      verify { contentCachingManager.hasMetadataCached("book-1") }
    }

    @Test
    fun `provideCacheState with chapter delegates to contentCachingManager`() {
      every { contentCachingManager.hasMetadataCached("book-1", "ch-1") } returns flowOf(false)

      val flow = viewModel.provideCacheState("book-1", "ch-1")

      verify { contentCachingManager.hasMetadataCached("book-1", "ch-1") }
    }
  }

  @Nested
  inner class CacheForce {
    @Test
    fun `toggleCacheForce enables when currently disabled`() {
      every { libraryPreferences.isForceCache() } returns false

      viewModel.toggleCacheForce()

      verify { libraryPreferences.enableForceCache() }
    }

    @Test
    fun `toggleCacheForce disables when currently enabled`() {
      every { libraryPreferences.isForceCache() } returns true

      viewModel.toggleCacheForce()

      verify { libraryPreferences.disableForceCache() }
    }

    @Test
    fun `localCacheUsing delegates to preferences`() {
      every { libraryPreferences.isForceCache() } returns true
      assertTrue(viewModel.localCacheUsing())

      every { libraryPreferences.isForceCache() } returns false
      assertFalse(viewModel.localCacheUsing())
    }
  }

  @Nested
  inner class StopCaching {
    @Test
    fun `stopCaching cancels the caching session in process`() =
      runTest(testDispatcher) {
        val item = detailedItem(id = "book-1")

        viewModel.stopCaching(item)

        verify { cachingSessionRegistry.cancel("book-1") }
      }

    @Test
    fun `stopCaching emits Idle state for the item`() =
      runTest(testDispatcher) {
        val item = detailedItem(id = "book-1")

        viewModel.stopCaching(item)

        coVerify { contentCachingProgress.emit("book-1", CacheState(CacheStatus.Idle)) }
      }

    @Test
    fun `stopCaching does not start any service`() =
      runTest(testDispatcher) {
        val item = detailedItem(id = "book-1")

        viewModel.stopCaching(item)

        coVerify(exactly = 0) { downloadStarter.start(any(), any(), any()) }
      }
  }

  @Nested
  inner class DropCache {
    @Test
    fun `dropCache by id delegates to contentCachingManager`() =
      runTest(testDispatcher) {
        viewModel.dropCache("book-1")
        coVerify { contentCachingManager.dropCache("book-1") }
      }

    @Test
    fun `dropCache by item and chapter delegates to contentCachingManager`() =
      runTest(testDispatcher) {
        val item = detailedItem(id = "book-1")
        val chapter = playingChapter(id = "ch-1")

        viewModel.dropCache(item, chapter)

        coVerify { contentCachingManager.dropCache(item, chapter) }
      }
  }

  @Nested
  inner class ClearCache {
    @Test
    fun `clearShortTermCache delegates to cachedCoverProvider`() =
      runTest(testDispatcher) {
        viewModel.clearShortTermCache()
        coVerify { cachedCoverProvider.clearCache() }
      }
  }

  @Nested
  inner class FetchLatestUpdate {
    @Test
    fun `fetchLatestUpdate delegates to localCacheRepository`() =
      runTest(testDispatcher) {
        coEvery { localCacheRepository.fetchLatestUpdate("lib-1") } returns 12345L

        val result = viewModel.fetchLatestUpdate("lib-1")

        assertEquals(12345L, result)
      }
  }

  @Nested
  inner class DownloadChaptersCount {
    @Test
    fun `getDownloadChaptersCount delegates to preferences`() {
      every { downloadPreferences.getDownloadChaptersCount() } returns 5

      assertEquals(5, viewModel.getDownloadChaptersCount())
    }

    @Test
    fun `saveDownloadChaptersCount delegates to preferences`() {
      viewModel.saveDownloadChaptersCount(7)

      verify { downloadPreferences.saveDownloadChaptersCount(7) }
    }
  }

  @Nested
  inner class FetchCachedItems {
    @Test
    fun `fetchCachedItems does not throw before the pager has been collected`() =
      runTest(testDispatcher) {
        val supervisor = viewModel.viewModelScope.coroutineContext.job
        val existingChildren = supervisor.children.toSet()

        viewModel.fetchCachedItems()

        supervisor.children
          .filterNot { it in existingChildren }
          .forEach { it.join() }
      }
  }

  private fun detailedItem(id: String = "book-1") =
    DetailedItem(
      id = id,
      title = "Test Book",
      subtitle = null,
      author = "Author",
      narrator = null,
      publisher = null,
      series = emptyList(),
      year = null,
      abstract = null,
      files = emptyList(),
      chapters = emptyList(),
      progress = null,
      libraryId = "lib-1",
      localProvided = false,
      createdAt = 0L,
      updatedAt = 0L,
    )

  private fun playingChapter(id: String = "ch-1") =
    PlayingChapter(
      id = id,
      title = "Chapter 1",
      start = 0.0,
      end = 100.0,
      duration = 100.0,
      available = true,
      podcastEpisodeState = BookChapterState.FINISHED,
    )
}
