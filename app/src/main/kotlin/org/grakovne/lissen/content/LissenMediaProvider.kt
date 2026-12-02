package org.grakovne.lissen.content

import android.net.Uri
import kotlinx.coroutines.withTimeoutOrNull
import org.grakovne.lissen.channel.audiobookshelf.AudiobookshelfChannelProvider
import org.grakovne.lissen.channel.audiobookshelf.common.api.ConditionalCache
import org.grakovne.lissen.channel.common.ChannelAuthService
import org.grakovne.lissen.channel.common.MediaChannel
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.LibraryGrouping
import org.grakovne.lissen.common.NetworkService
import org.grakovne.lissen.content.cache.persistent.FinishedDownloadsCleaner
import org.grakovne.lissen.content.cache.persistent.LocalCacheRepository
import org.grakovne.lissen.content.cache.temporary.CachedBookmarkProvider
import org.grakovne.lissen.content.cache.temporary.CachedCoverProvider
import org.grakovne.lissen.content.ordering.ChapterOrdering
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.Bookmark
import org.grakovne.lissen.domain.CoverSize
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryEntry
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.ListeningState
import org.grakovne.lissen.domain.MediaProgress
import org.grakovne.lissen.domain.PagedItems
import org.grakovne.lissen.domain.PlaybackProgress
import org.grakovne.lissen.domain.PlaybackSession
import org.grakovne.lissen.domain.RecentBook
import org.grakovne.lissen.domain.SearchIndexPage
import org.grakovne.lissen.domain.UserAccount
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.grakovne.lissen.playback.service.calculateChapterIndex
import org.grakovne.lissen.playback.service.calculateChapterIndexAndPosition
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LissenMediaProvider
  @Inject
  constructor(
    private val preferences: LibraryPreferences,
    private val channelProvider: AudiobookshelfChannelProvider,
    private val localCacheRepository: LocalCacheRepository,
    private val cachedCoverProvider: CachedCoverProvider,
    private val cachedBookmarkProvider: CachedBookmarkProvider,
    private val conditionalCache: ConditionalCache,
    private val networkService: NetworkService,
    private val finishedDownloads: FinishedDownloadsCleaner,
  ) {
    suspend fun dropBookmark(bookmark: Bookmark) {
      Timber.d("Dropping bookmark for ${bookmark.libraryItemId} at position=${bookmark.totalPosition.toInt()}s")
      cachedBookmarkProvider.dropBookmark(bookmark = bookmark)
    }

    suspend fun createBookmark(
      title: String,
      libraryItemId: String,
      totalPosition: Double,
    ): Bookmark {
      Timber.d("Creating bookmark for $libraryItemId at position=${totalPosition.toInt()}s")
      return cachedBookmarkProvider
        .createBookmark(
          title = title,
          libraryItemId = libraryItemId,
          totalTime = totalPosition,
        )
    }

    suspend fun provideBookmarks(playingItemId: String): List<Bookmark> =
      cachedBookmarkProvider
        .provideBookmarks(playingItemId)
        .sortedDeduplicated()

    suspend fun updateAndProvideBookmarks(playingItemId: String): List<Bookmark> =
      cachedBookmarkProvider
        .fetchBookmarks(playingItemId)
        .sortedDeduplicated()

    private fun List<Bookmark>.sortedDeduplicated(): List<Bookmark> =
      sortedByDescending { it.createdAt }
        .distinctBy { it.libraryItemId to it.totalPosition }

    fun provideFileUri(
      libraryItemId: String,
      chapterId: String,
    ): OperationResult<Uri> {
      Timber.d("Resolving file URI: bookId=$libraryItemId, chapterId=$chapterId")

      val cached =
        localCacheRepository
          .provideFileUri(libraryItemId, chapterId)
          ?.let { OperationResult.Success(it) }

      return cached ?: when (preferences.isForceCache()) {
        true -> {
          OperationResult.Error(OperationError.InternalError)
        }

        false -> {
          providePreferredChannel()
            .provideFileUri(libraryItemId, chapterId)
            .let { OperationResult.Success(it) }
        }
      }
    }

    suspend fun syncProgress(
      sessionId: String,
      detailedItem: DetailedItem,
      progress: PlaybackProgress,
      timeListened: Double,
    ): OperationResult<Unit> {
      Timber.d(
        "Syncing progress: bookId=${detailedItem.id}, totalTime=${progress.currentTotalTime.toInt()}s, listened=${timeListened.toInt()}s",
      )

      // written as pending first: if the server never gets it, the queue sends it later
      val written = saveLocalProgress(detailedItem, progress)

      return provideChannelFor(detailedItem.libraryType)
        .syncProgress(sessionId, progress, timeListened)
        .also { result ->
          if (result is OperationResult.Success) {
            localCacheRepository.markProgressSynced(detailedItem.id, written)
          }
        }
    }

    /**
     * Stores the position locally only, as pending: used while no server session could be
     * opened (expired session, server error), so that listening is still kept and the queue
     * sends it once the server accepts it again. Returns the write's timestamp.
     */
    suspend fun saveLocalProgress(
      detailedItem: DetailedItem,
      progress: PlaybackProgress,
    ): Long = localCacheRepository.syncProgress(detailedItem, progress)

    /** A book's cover at [size]: the player, Android Auto and widgets use the default large one. */
    suspend fun fetchBookCover(
      bookId: String,
      size: CoverSize = CoverSize.LARGE,
    ): OperationResult<File> {
      Timber.d("Fetching book cover: bookId=$bookId")
      return when (preferences.isForceCache()) {
        true -> {
          localCacheRepository.fetchBookCover(bookId)
        }

        false -> {
          cachedCoverProvider.provideCover(
            channel = providePreferredChannel(),
            itemId = bookId,
            size = size,
          )
        }
      }
    }

    suspend fun fetchAuthorCover(authorId: String): OperationResult<File> {
      Timber.d("Fetching author cover: authorId=$authorId")
      return when (preferences.isForceCache()) {
        true -> {
          localCacheRepository.fetchAuthorCover(authorId)
        }

        false -> {
          cachedCoverProvider.provideAuthorCover(
            channel = providePreferredChannel(),
            authorId = authorId,
          )
        }
      }
    }

    suspend fun fetchRecentlyAddedBooks(libraryId: String): OperationResult<List<Book>> =
      providePreferredChannel().fetchRecentlyAddedBooks(libraryId)

    /** Marks a book finished on the server; it leaves "Continue listening". */
    suspend fun markAsFinished(itemId: String): OperationResult<Unit> =
      providePreferredChannel()
        .markAsFinished(itemId)
        .also { if (it is OperationResult.Success) finishedDownloads.onBookFinished(itemId) }

    /** Marks a book not finished again on the server, keeping its position (and its download). */
    suspend fun markAsUnfinished(itemId: String): OperationResult<Unit> =
      providePreferredChannel()
        .markAsUnfinished(itemId)
        .also { if (it is OperationResult.Success) finishedDownloads.keep(itemId) }

    /** Takes a book off "Continue listening" on the server, keeping its position. */
    suspend fun removeFromContinueListening(itemId: String): OperationResult<Unit> =
      providePreferredChannel().removeFromContinueListening(itemId)

    /**
     * The listening state of the started and finished books, for the search filter: from the
     * server (at most 5 s), otherwise from the progress kept on the phone (downloaded books).
     */
    suspend fun fetchListeningStates(libraryId: String): Map<String, ListeningState> {
      val fromServer =
        if (preferences.isForceCache()) {
          null
        } else {
          withTimeoutOrNull(LISTENING_STATES_TIMEOUT_MS) {
            providePreferredChannel().fetchListeningStates().fold({ it }, { null })
          }
        }

      return fromServer
        ?: localCacheRepository
          .fetchRecentListenedBooks(libraryId)
          .fold(
            onSuccess = { books ->
              books.associate { book ->
                val percentage = book.listenedPercentage ?: 0
                book.id to
                  when {
                    percentage >= 100 -> ListeningState.FINISHED
                    percentage > 0 -> ListeningState.IN_PROGRESS
                    else -> ListeningState.NOT_STARTED
                  }
              }
            },
            onFailure = { emptyMap() },
          )
    }

    /** The downloaded books of a series: the next book is still found offline. */
    suspend fun fetchDownloadedSeriesItems(
      libraryId: String,
      seriesId: String,
    ): OperationResult<List<Book>> = localCacheRepository.fetchSeriesItems(libraryId = libraryId, seriesId = seriesId)

    /** The library's downloaded books, with the user's grouping: the Library tab offline. */
    suspend fun fetchDownloadedLibrary(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
    ): OperationResult<PagedItems<LibraryEntry>> =
      localCacheRepository.fetchLibrary(
        libraryId = libraryId,
        pageSize = pageSize,
        pageNumber = pageNumber,
        libraryGrouping = preferences.getLibraryGrouping(),
      )

    /** The downloaded books of the library in progress: Home's "continue listening" offline. */
    suspend fun fetchDownloadedRecentBooks(libraryId: String): OperationResult<List<RecentBook>> =
      localCacheRepository.fetchRecentListenedBooks(libraryId)

    /** Every downloaded book of the library: what Home shows instead of the server's shelves offline. */
    suspend fun fetchDownloadedBooks(libraryId: String): OperationResult<List<Book>> =
      localCacheRepository
        .fetchBooks(libraryId = libraryId, pageSize = DOWNLOADED_BOOKS_LIMIT, pageNumber = 0)
        .map { it.items }

    /** A page of the library's books for the in-app search index (always from the server). */
    suspend fun fetchSearchIndexPage(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
      newestFirst: Boolean = false,
    ): OperationResult<SearchIndexPage> = providePreferredChannel().fetchSearchIndexPage(libraryId, pageSize, pageNumber, newestFirst)

    suspend fun searchBooks(
      libraryId: String,
      query: String,
      limit: Int,
    ): OperationResult<List<Book>> {
      Timber.d("Searching books: libraryId=$libraryId, query='$query'")

      return when (preferences.isForceCache()) {
        true -> {
          localCacheRepository.searchBooks(libraryId = libraryId, query = query, limit = limit)
        }

        false -> {
          providePreferredChannel()
            .searchBooks(
              libraryId = libraryId,
              query = query,
              limit = limit,
            )
        }
      }
    }

    suspend fun fetchBooks(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
      extraFilter: Pair<String, String>? = null,
    ): OperationResult<PagedItems<Book>> {
      Timber.d("Fetching books: libraryId=$libraryId, page=$pageNumber, pageSize=$pageSize")

      return when (preferences.isForceCache()) {
        true -> localCacheRepository.fetchBooks(libraryId = libraryId, pageSize = pageSize, pageNumber = pageNumber)
        false -> providePreferredChannel().fetchBooks(libraryId = libraryId, pageSize = pageSize, pageNumber = pageNumber, extraFilter)
      }
    }

    suspend fun fetchLibrary(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
    ): OperationResult<PagedItems<LibraryEntry>> = fetchLibrary(libraryId, pageSize, pageNumber, preferences.getLibraryGrouping())

    suspend fun fetchLibrary(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
      grouping: LibraryGrouping,
    ): OperationResult<PagedItems<LibraryEntry>> {
      Timber.d("Fetching library: libraryId=$libraryId, page=$pageNumber, pageSize=$pageSize, grouping=$grouping")

      return when (preferences.isForceCache()) {
        true -> {
          localCacheRepository.fetchLibrary(
            libraryId = libraryId,
            pageSize = pageSize,
            pageNumber = pageNumber,
            libraryGrouping = grouping,
          )
        }

        false -> {
          providePreferredChannel()
            .fetchLibrary(
              libraryId = libraryId,
              pageSize = pageSize,
              pageNumber = pageNumber,
              libraryGrouping = grouping,
            )
        }
      }
    }

    suspend fun fetchSeriesItems(
      libraryId: String,
      seriesId: String,
    ): OperationResult<List<Book>> {
      Timber.d("Fetching series items: libraryId=$libraryId, seriesId=$seriesId")

      return when (preferences.isForceCache()) {
        true -> localCacheRepository.fetchSeriesItems(libraryId = libraryId, seriesId = seriesId)
        false -> providePreferredChannel().fetchSeriesItems(libraryId = libraryId, seriesId = seriesId)
      }
    }

    suspend fun fetchAuthorBooks(
      libraryId: String,
      authorId: String,
    ): OperationResult<List<Book>> {
      Timber.d("Fetching author books: libraryId=$libraryId, authorId=$authorId")

      return when (preferences.isForceCache()) {
        true -> localCacheRepository.fetchAuthorItems(libraryId = libraryId, authorId = authorId)
        false -> providePreferredChannel().fetchAuthorBooks(libraryId = libraryId, authorId = authorId)
      }
    }

    suspend fun fetchLibraries(): OperationResult<List<Library>> {
      Timber.d("Fetching libraries: source=${if (preferences.isForceCache()) "cache" else "network"}")

      return when (preferences.isForceCache()) {
        true -> {
          localCacheRepository.fetchLibraries()
        }

        false -> {
          providePreferredChannel()
            .fetchLibraries()
            .also {
              it.foldAsync(
                onSuccess = { libraries -> localCacheRepository.updateLibraries(libraries) },
                // the error itself is returned to the caller; only the cache refresh is skipped
                onFailure = { error -> Timber.w("Libraries not cached: fetch failed with ${error.code}") },
              )
            }
        }
      }
    }

    suspend fun fetchLibrary(libraryId: String): OperationResult<Library> =
      when (preferences.isForceCache()) {
        true -> {
          OperationResult.Error(OperationError.UnsupportedError)
        }

        false -> {
          providePreferredChannel()
            .fetchLibrary(libraryId)
        }
      }

    suspend fun startPlayback(
      itemId: String,
      chapterId: String,
      supportedMimeTypes: List<String>,
      deviceId: String,
      libraryType: LibraryType? = null,
    ): OperationResult<PlaybackSession> {
      Timber.d("Starting playback: itemId=$itemId, chapterId=$chapterId, mimeTypes=$supportedMimeTypes, libraryType=$libraryType")

      return provideChannelFor(libraryType)
        .startPlayback(
          bookId = itemId,
          episodeId = chapterId,
          supportedMimeTypes = supportedMimeTypes,
          deviceId = deviceId,
        ).foldAsync(
          onSuccess = {
            OperationResult.Success(it)
          },
          // Only an unreachable server (offline, DNS, timeout) means "listen locally for now".
          // An expired session (401/403 after the token refresh failed) or a server error is
          // returned as such: turning it into a local session hid it, and progress then never
          // reached the server without the listener ever knowing.
          onFailure = { error ->
            when (error.code) {
              OperationError.NetworkError -> OperationResult.Success(PlaybackSession.local(itemId))
              else -> error
            }
          },
        )
    }

    suspend fun fetchRecentListenedBooks(libraryId: String): OperationResult<List<RecentBook>> {
      Timber.d("Fetching recent books: libraryId=$libraryId")

      return when (preferences.isForceCache()) {
        true -> {
          localCacheRepository.fetchRecentListenedBooks(libraryId)
        }

        false -> {
          providePreferredChannel()
            .fetchRecentListenedBooks(libraryId)
            .map { items -> mergeLocalRecentProgress(libraryId = libraryId, recentBooks = items) }
        }
      }
    }

    suspend fun fetchBook(
      bookId: String,
      libraryType: LibraryType? = null,
    ): OperationResult<DetailedItem> {
      Timber.d("Fetching book: bookId=$bookId, libraryType=$libraryType")

      // The server drives the playback position: whenever the device is online and the user has
      // not forced the local cache, we read the item from the server and keep the server
      // position UNLESS the local copy is still pending (listened offline, not pushed back yet)
      // and more recent (see chooseProgress). The server wins for genuine cross-device updates
      // while offline progress is never lost. When the server is unreachable, or the force-cache
      // preference asks for local content, we read the local copy only, so a downloaded book
      // still resumes offline.
      val useServer = networkService.isNetworkAvailable() && preferences.isForceCache().not()

      val fetched: OperationResult<DetailedItem> =
        when (useServer) {
          true -> {
            // a server switched off behind a reachable address would hold the book ~20 s
            // (the HTTP client's timeouts): past BOOK_SERVER_TIMEOUT_MS the downloaded copy opens
            (
              withTimeoutOrNull(BOOK_SERVER_TIMEOUT_MS) { provideChannelFor(libraryType).fetchBook(bookId) }
                ?: OperationResult.Error(OperationError.NetworkError, "No answer within ${BOOK_SERVER_TIMEOUT_MS}ms")
            ).map { ChapterOrdering.canonical(it) }
              .map { mergeLocalItemProgress(it) }
              .foldAsync(
                onSuccess = { OperationResult.Success(it) },
                onFailure = { error ->
                  localCacheRepository
                    .fetchBook(bookId)
                    ?.let { OperationResult.Success(it) }
                    ?: error
                },
              )
          }

          false -> {
            localCacheRepository
              .fetchBook(bookId)
              ?.let { OperationResult.Success(it) }
              ?: OperationResult.Error(OperationError.InternalError)
          }
        }

      return fetched
        .map { applyOrdering(it) }
        .flatMap { moveToAvailableChapter(it) }
        .map { trimProgress(it) }
    }

    /**
     * Sends one pending local position (listened while the server could not be reached) to the
     * server, through the same endpoints as live playback: a session on the right chapter or
     * episode, then a progress sync. If the server meanwhile got a newer position from another
     * device, that one is kept locally instead. The local copy stays pending on any failure.
     */
    suspend fun pushPendingProgress(
      itemId: String,
      local: MediaProgress,
      deviceId: String,
      supportedMimeTypes: List<String>,
    ): PendingPushOutcome {
      val libraryType = localCacheRepository.fetchBook(itemId)?.libraryType
      val channel = provideChannelFor(libraryType)

      val serverItem =
        when (val fetched = channel.fetchBook(itemId)) {
          is OperationResult.Success -> ChapterOrdering.canonical(fetched.data)
          is OperationResult.Error -> return PendingPushOutcome.FAILED
        }

      if (pendingPushAction(local, serverItem.progress) == PendingPushAction.ACCEPT_SERVER) {
        serverItem.progress?.let { localCacheRepository.acceptServerProgress(itemId, it) }
        return PendingPushOutcome.SERVER_KEPT
      }

      val listening = applyOrdering(serverItem)
      if (listening.chapters.isEmpty()) return PendingPushOutcome.FAILED

      val position = ChapterOrdering.fromCanonicalPosition(listening, local.currentTime)
      val chapter = calculateChapterIndexAndPosition(listening, position)
      val chapterId = listening.chapters.getOrNull(chapter.index)?.id ?: return PendingPushOutcome.FAILED

      val session =
        when (
          val started =
            channel.startPlayback(
              bookId = itemId,
              episodeId = chapterId,
              supportedMimeTypes = supportedMimeTypes,
              deviceId = deviceId,
            )
        ) {
          is OperationResult.Success -> started.data
          is OperationResult.Error -> return PendingPushOutcome.FAILED
        }

      return channel
        .syncProgress(
          sessionId = session.sessionId,
          progress = PlaybackProgress(currentChapterTime = chapter.position, currentTotalTime = position),
          timeListened = 0.0,
        ).foldAsync(
          onSuccess = {
            localCacheRepository.markProgressSynced(itemId, local.lastUpdate)
            PendingPushOutcome.PUSHED
          },
          onFailure = { PendingPushOutcome.FAILED },
        )
    }

    /**
     * By this point the item is in the canonical order with a canonical progress, whether it
     * came from the channel (canonicalized above, before the cached progress is merged in) or
     * from the cache (stored canonical). The user-chosen order is applied here, once, for
     * every consumer of the item. A stored configuration is trusted regardless of the library
     * type: it can only ever be written for a podcast, and the cache may not know the type.
     */
    private fun applyOrdering(detailedItem: DetailedItem): DetailedItem {
      val canonical = ChapterOrdering.canonical(detailedItem)
      if (detailedItem.libraryType == LibraryType.LIBRARY) return canonical

      val configuration = preferences.getEpisodeOrdering(detailedItem.id) ?: return canonical

      return ChapterOrdering.apply(canonical, configuration)
    }

    /**
     * A partially downloaded item may hold its progress inside a chapter that is not on the
     * device. Playback then starts from the first chapter that is, in the order the user sees.
     */
    private fun moveToAvailableChapter(detailedItem: DetailedItem): OperationResult<DetailedItem> {
      if (detailedItem.chapters.isEmpty()) return OperationResult.Success(detailedItem)

      val position = detailedItem.progress?.currentTime ?: 0.0
      val currentChapter = calculateChapterIndex(detailedItem, position)

      if (detailedItem.chapters.getOrNull(currentChapter)?.available == true) {
        return OperationResult.Success(detailedItem)
      }

      val fallback =
        detailedItem.chapters.firstOrNull { it.available }
          ?: return OperationResult.Error(OperationError.InternalError)

      return OperationResult.Success(
        detailedItem.copy(
          progress =
            MediaProgress(
              currentTime = fallback.start,
              isFinished = false,
              lastUpdate = FALLBACK_PROGRESS_TIMESTAMP,
            ),
        ),
      )
    }

    suspend fun authorize(
      host: String,
      username: String,
      password: String,
    ): OperationResult<UserAccount> {
      Timber.d("Authorizing")
      return provideAuthService().authorize(host, username, password) { onPostLogin(host, it) }
    }

    suspend fun startOAuth(
      host: String,
      onSuccess: () -> Unit,
      onFailure: (OperationError) -> Unit,
    ) {
      Timber.d("Starting OAuth")

      return provideAuthService()
        .startOAuth(
          host = host,
          onSuccess = onSuccess,
          onFailure = { onFailure(it) },
        )
    }

    suspend fun onPostLogin(
      host: String,
      account: UserAccount,
    ) {
      Timber.d("Post-login setup")
      provideAuthService()
        .persistCredentials(
          host = host,
          username = account.username,
          token = account.token,
          accessToken = account.accessToken,
          refreshToken = account.refreshToken,
        )

      conditionalCache.invalidateAll()

      fetchLibraries()
        .fold(
          onSuccess = {
            val preferredLibrary =
              it
                .find { item -> item.id == account.preferredLibraryId }
                ?: it.firstOrNull()

            preferredLibrary
              ?.let { library ->
                preferences.savePreferredLibrary(
                  Library(
                    id = library.id,
                    title = library.title,
                    type = library.type,
                  ),
                )
              }
          },
          onFailure = {
            account
              .preferredLibraryId
              ?.let { library ->
                Library(
                  id = library,
                  title = "Default Library",
                  type = LibraryType.LIBRARY,
                )
              }?.let { preferences.savePreferredLibrary(it) }
          },
        )
    }

    private suspend fun mergeLocalRecentProgress(
      libraryId: String,
      recentBooks: List<RecentBook>,
    ): List<RecentBook> {
      val localRecentBooks =
        localCacheRepository
          .fetchRecentListenedBooks(libraryId)
          .fold(
            onSuccess = { it },
            onFailure = { return@fold recentBooks },
          )

      val syncedRecentBooks =
        recentBooks
          .mapNotNull { item -> localRecentBooks.find { it.id == item.id }?.let { item to it } }
          .map { (remote, local) ->
            val localTimestamp = local.listenedLastUpdate ?: return@map remote
            val remoteTimestamp = remote.listenedLastUpdate ?: return@map remote

            when (remoteTimestamp > localTimestamp) {
              true -> remote
              false -> local
            }
          }

      return recentBooks
        .map { item ->
          syncedRecentBooks
            .find { item.id == it.id }
            ?.let { local -> item.copy(listenedPercentage = local.listenedPercentage) }
            ?: item
        }
    }

    private fun trimProgress(detailedItem: DetailedItem): DetailedItem {
      val totalDuration = detailedItem.chapters.sumOf { it.duration }
      val progress = detailedItem.progress?.currentTime ?: return detailedItem

      return when {
        progress <= 0 -> detailedItem.copy(progress = null)
        progress >= totalDuration -> detailedItem.copy(progress = null)
        else -> detailedItem
      }
    }

    /**
     * Picks the position to resume from with [chooseProgress]: the server's, unless the local one
     * is still pending (offline listening not yet synced) and more recent. Both are canonical:
     * the cache only ever stores canonical positions and the channel item has been canonicalized
     * before getting here.
     */
    private suspend fun mergeLocalItemProgress(detailedItem: DetailedItem): DetailedItem {
      val cachedProgress = localCacheRepository.fetchPlayingItemProgress(detailedItem.id)
      val channelProgress = detailedItem.progress

      val updatedProgress =
        chooseProgress(local = cachedProgress, server = channelProgress)
          ?: return detailedItem

      Timber.d(
        """
        Merging local playback progress into channel-fetched:
            Channel Progress: $channelProgress
            Cached Progress: $cachedProgress
            Final Progress: $updatedProgress
        """.trimIndent(),
      )

      return detailedItem.copy(progress = updatedProgress)
    }

    fun fetchConnectionHost() = providePreferredChannel().fetchConnectionHost()

    suspend fun fetchConnectionInfo() = providePreferredChannel().fetchConnectionInfo()

    fun provideAuthService(): ChannelAuthService = channelProvider.provideChannelAuth()

    fun providePreferredChannel(): MediaChannel = channelProvider.provideMediaChannel()

    fun provideChannelFor(libraryType: LibraryType?): MediaChannel = channelProvider.provideMediaChannel(libraryType)

    private companion object {
      // 2000-01-01T12:00, deliberately older than any real progress so a merge never prefers it
      private const val FALLBACK_PROGRESS_TIMESTAMP = 946728000000L

      // far beyond any phone's downloads: one query lists them all
      private const val DOWNLOADED_BOOKS_LIMIT = 10_000
      private const val LISTENING_STATES_TIMEOUT_MS = 5_000L

      // a book's full details: a little longer than Home's lists
      private const val BOOK_SERVER_TIMEOUT_MS = 8_000L
    }
  }
