package org.grakovne.lissen.channel.audiobookshelf.library

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.grakovne.lissen.channel.audiobookshelf.AudiobookshelfHostProvider
import org.grakovne.lissen.channel.audiobookshelf.common.AudiobookshelfChannel
import org.grakovne.lissen.channel.audiobookshelf.common.api.AudioBookshelfRepository
import org.grakovne.lissen.channel.audiobookshelf.common.api.encodeLibraryFilter
import org.grakovne.lissen.channel.audiobookshelf.common.api.library.AudioBookshelfLibrarySyncService
import org.grakovne.lissen.channel.audiobookshelf.common.converter.BookmarkItemResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.BookmarksResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.ConnectionInfoResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.LibraryAuthorsResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.LibraryListResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.LibraryPageResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.LibraryResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.PlaybackSessionResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.converter.RecentListeningResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.library.converter.BookResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.library.converter.LibraryFilteringRequestConverter
import org.grakovne.lissen.channel.audiobookshelf.library.converter.LibraryOrderingRequestConverter
import org.grakovne.lissen.channel.audiobookshelf.library.converter.LibrarySearchItemsConverter
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.channel.common.OperationResult.Success
import org.grakovne.lissen.common.LibraryGrouping
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryEntry
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.ListeningState
import org.grakovne.lissen.domain.PagedItems
import org.grakovne.lissen.domain.PlaybackSession
import org.grakovne.lissen.domain.SearchEntry
import org.grakovne.lissen.domain.SearchIndexPage
import org.grakovne.lissen.domain.listeningStateOf
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryAudiobookshelfChannel
  @Inject
  constructor(
    hostProvider: AudiobookshelfHostProvider,
    repository: AudioBookshelfRepository,
    recentListeningResponseConverter: RecentListeningResponseConverter,
    preferences: LibraryPreferences,
    syncService: AudioBookshelfLibrarySyncService,
    sessionResponseConverter: PlaybackSessionResponseConverter,
    libraryListResponseConverter: LibraryListResponseConverter,
    libraryResponseConverter: LibraryResponseConverter,
    connectionInfoResponseConverter: ConnectionInfoResponseConverter,
    bookmarksResponseConverter: BookmarksResponseConverter,
    bookmarkItemResponseConverter: BookmarkItemResponseConverter,
    private val libraryOrderingRequestConverter: LibraryOrderingRequestConverter,
    private val libraryFilteringRequestConverter: LibraryFilteringRequestConverter,
    private val libraryPageResponseConverter: LibraryPageResponseConverter,
    private val libraryAuthorsResponseConverter: LibraryAuthorsResponseConverter,
    private val bookResponseConverter: BookResponseConverter,
    private val librarySearchItemsConverter: LibrarySearchItemsConverter,
  ) : AudiobookshelfChannel(
      hostProvider = hostProvider,
      dataRepository = repository,
      recentBookResponseConverter = recentListeningResponseConverter,
      sessionResponseConverter = sessionResponseConverter,
      preferences = preferences,
      syncService = syncService,
      libraryListResponseConverter = libraryListResponseConverter,
      connectionInfoResponseConverter = connectionInfoResponseConverter,
      bookmarksResponseConverter = bookmarksResponseConverter,
      bookmarkItemResponseConverter = bookmarkItemResponseConverter,
      libraryResponseConverter = libraryResponseConverter,
    ) {
    private val concurrentFetchSemaphore = Semaphore(MAX_CONCURRENT_FETCH)

    override fun getLibraryType() = LibraryType.LIBRARY

    override suspend fun fetchBooks(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
      extraFilter: Pair<String, String>?,
    ): OperationResult<PagedItems<Book>> {
      val (option, direction) =
        if (extraFilter?.first == "series") {
          "sequence" to "0"
        } else {
          libraryOrderingRequestConverter.apply(preferences.getLibraryOrdering())
        }
      val filter =
        if (extraFilter != null) {
          encodeLibraryFilter(extraFilter.first, extraFilter.second)
        } else {
          libraryFilteringRequestConverter.apply(preferences)
        }

      return dataRepository
        .fetchLibraryItems(
          libraryId = libraryId,
          pageSize = pageSize,
          pageNumber = pageNumber,
          sort = option,
          direction = direction,
          filter = filter,
        ).map { libraryPageResponseConverter.apply(it) }
    }

    override suspend fun fetchLibrary(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
      libraryGrouping: LibraryGrouping,
    ): OperationResult<PagedItems<LibraryEntry>> =
      when (libraryGrouping) {
        LibraryGrouping.AUTHOR -> {
          dataRepository
            .fetchLibraryAuthors(
              libraryId = libraryId,
              pageSize = pageSize,
              pageNumber = pageNumber,
            ).map { libraryAuthorsResponseConverter.apply(it) }
        }

        else -> {
          val (option, direction) = libraryOrderingRequestConverter.apply(preferences.getLibraryOrdering())
          val filter = libraryFilteringRequestConverter.apply(preferences)

          dataRepository
            .fetchLibraryItems(
              libraryId = libraryId,
              pageSize = pageSize,
              pageNumber = pageNumber,
              sort = option,
              direction = direction,
              filter = filter,
              collapseSeries = libraryGrouping == LibraryGrouping.SERIES,
            ).map { libraryPageResponseConverter.applyEntries(it) }
        }
      }

    override suspend fun fetchSeriesItems(
      libraryId: String,
      seriesId: String,
    ): OperationResult<List<Book>> =
      concurrentFetchSemaphore.withPermit {
        fetchAllSeriesItems(libraryId = libraryId, seriesId = seriesId)
      }

    private suspend fun fetchAllSeriesItems(
      libraryId: String,
      seriesId: String,
      page: Int = 0,
      acc: List<Book> = emptyList(),
    ): OperationResult<List<Book>> =
      dataRepository
        .fetchSeriesItems(
          libraryId = libraryId,
          seriesId = seriesId,
          pageSize = SERIES_PAGE_SIZE,
          pageNumber = page,
        ).flatMap { response ->
          val books = acc + librarySearchItemsConverter.apply(response.results)

          when {
            response.results.isEmpty() || books.size >= response.total -> Success(books)
            else -> fetchAllSeriesItems(libraryId, seriesId, page + 1, books)
          }
        }

    override suspend fun fetchAuthorBooks(
      libraryId: String,
      authorId: String,
    ): OperationResult<List<Book>> =
      dataRepository
        .fetchAuthorItems(authorId)
        .map { librarySearchItemsConverter.apply(it.libraryItems) }

    override suspend fun fetchRecentlyAddedBooks(libraryId: String): OperationResult<List<Book>> =
      dataRepository
        .fetchPersonalizedFeed(libraryId)
        .map { shelves ->
          shelves
            .firstOrNull { it.id == "recently-added" }
            ?.entities
            ?.map { entity ->
              Book(
                id = entity.id,
                title = entity.media?.metadata?.title ?: "",
                subtitle = entity.media?.metadata?.subtitle,
                series = null,
                author = entity.media?.metadata?.authorName ?: entity.media?.metadata?.author,
              )
            }.orEmpty()
        }

    override suspend fun markAsFinished(itemId: String): OperationResult<Unit> = dataRepository.markLibraryItemFinished(itemId)

    // api/me carries every progress of the user: the books' ones (no episode id) give the states
    override suspend fun fetchListeningStates(): OperationResult<Map<String, ListeningState>> =
      dataRepository
        .fetchUserInfoResponse()
        .map { user ->
          user
            .mediaProgress
            .orEmpty()
            .filter { it.episodeId == null }
            .associate { it.libraryItemId to listeningStateOf(it.isFinished, it.progress, it.currentTime) }
        }

    override suspend fun markAsUnfinished(itemId: String): OperationResult<Unit> =
      dataRepository.markLibraryItemFinished(itemId, finished = false)

    /** The server hides a progress by its own id, so the book's progress is read first. */
    override suspend fun removeFromContinueListening(itemId: String): OperationResult<Unit> =
      when (val progress = dataRepository.fetchLibraryItemProgress(itemId)) {
        is OperationResult.Error -> {
          OperationResult.Error(progress.code, progress.message)
        }

        is OperationResult.Success -> {
          progress.data.id
            ?.let { dataRepository.removeFromContinueListening(it) }
            ?: OperationResult.Error(OperationError.NotFoundError, "No progress id for this book")
        }
      }

    override suspend fun fetchSearchIndexPage(
      libraryId: String,
      pageSize: Int,
      pageNumber: Int,
      newestFirst: Boolean,
    ): OperationResult<SearchIndexPage> =
      dataRepository
        .fetchLibraryItems(
          libraryId = libraryId,
          pageSize = pageSize,
          pageNumber = pageNumber,
          sort = if (newestFirst) "addedAt" else "media.metadata.title",
          direction = if (newestFirst) "1" else "0",
          // every book: the user's library filters (hide finished...) must not hide search results
          filter = null,
        ).map { response ->
          SearchIndexPage(
            total = response.total,
            entries =
              response.results.mapNotNull { item ->
                val metadata = item.media.metadata
                metadata.title?.let { title ->
                  SearchEntry(
                    id = item.id,
                    title = title,
                    subtitle = metadata.subtitle,
                    author = metadata.authorName,
                    narrator = metadata.narratorName,
                    series = metadata.seriesName,
                  )
                }
              },
          )
        }

    override suspend fun searchBooks(
      libraryId: String,
      query: String,
      limit: Int,
    ): OperationResult<List<Book>> =
      coroutineScope {
        val searchResult = dataRepository.searchBooks(libraryId, query, limit)

        // Diagnostics for searches that miss books: what the server matched, per kind. The books
        // of a matching author only come from a second request, logged below for each author.
        searchResult.fold(
          onSuccess = { result ->
            Timber.d(
              "Search: ${result.book.size} book match(es), ${result.authors.size} author(s), ${result.series.size} series",
            )
          },
          onFailure = { error -> Timber.w("Search request failed: ${error.code} ${error.message.orEmpty()}") },
        )

        val byTitle =
          async {
            searchResult
              .map { it.book }
              .map { it.map { response -> response.libraryItem } }
              .map { librarySearchItemsConverter.apply(it) }
          }

        val byAuthor =
          async {
            searchResult
              .map { it.authors }
              .map { authors -> authors.map { it.id } }
              .map { ids ->
                ids.map { id ->
                  async { concurrentFetchSemaphore.withPermit { dataRepository.fetchAuthorItems(id) } }
                }
              }.map { it.awaitAll() }
              .map { result ->
                result
                  .flatMap { authorResponse ->
                    authorResponse
                      .fold(
                        onSuccess = {
                          Timber.d("Search: author returned ${it.libraryItems.size} book(s)")
                          it.libraryItems
                        },
                        // was dropped silently: a failure here hides every book of the author
                        onFailure = { error ->
                          Timber.w("Search: author books failed: ${error.code} ${error.message.orEmpty()}")
                          emptyList()
                        },
                      )
                  }
              }.map { librarySearchItemsConverter.apply(it) }
          }

        val bySeries: Deferred<OperationResult<List<Book>>> =
          async {
            searchResult
              .map { result -> result.series.flatMap { it.books }.map { book -> book.id } }
              .map { ids ->
                when {
                  ids.isEmpty() -> {
                    emptyList()
                  }

                  else -> {
                    dataRepository
                      .fetchLibraryItemsBatch(ids)
                      .fold(
                        onSuccess = { it.libraryItems },
                        onFailure = { emptyList() },
                      )
                  }
                }
              }.map { librarySearchItemsConverter.apply(it) }
          }

        mergeBooks(byTitle, byAuthor, bySeries)
      }

    private suspend fun mergeBooks(vararg queries: Deferred<OperationResult<List<Book>>>): OperationResult<List<Book>> =
      coroutineScope {
        val results: List<OperationResult<List<Book>>> = awaitAll(*queries)

        val merged: OperationResult<List<Book>> =
          results
            .fold<OperationResult<List<Book>>, OperationResult<List<Book>>>(Success(emptyList())) { acc, res ->
              when {
                acc is OperationResult.Error -> {
                  acc
                }

                res is OperationResult.Error -> {
                  res
                }

                else -> {
                  val combined = (acc as Success).data + (res as Success).data
                  Success(combined)
                }
              }
            }

        merged.map { list ->
          list
            .distinctBy { it.id }
            .sortedWith(
              compareBy(
                { it.series?.substringBefore("#") },
                { it.series?.substringAfterLast("#")?.toIntOrNull() },
                { it.author },
                { it.title },
              ),
            )
        }
      }

    override suspend fun startPlayback(
      bookId: String,
      episodeId: String,
      supportedMimeTypes: List<String>,
      deviceId: String,
    ): OperationResult<PlaybackSession> =
      dataRepository
        .startPlayback(
          itemId = bookId,
          request = buildPlaybackStartRequest(supportedMimeTypes, deviceId),
        ).map { sessionResponseConverter.apply(it) }

    override suspend fun fetchBook(bookId: String): OperationResult<DetailedItem> =
      coroutineScope {
        val book = async { dataRepository.fetchBook(bookId) }
        val bookProgress = async { dataRepository.fetchLibraryItemProgress(bookId) }

        book.await().foldAsync(
          onSuccess = { item ->
            bookProgress
              .await()
              .fold(
                onSuccess = { Success(bookResponseConverter.apply(item, it)) },
                onFailure = { Success(bookResponseConverter.apply(item, null)) },
              )
          },
          onFailure = { OperationResult.Error(it.code) },
        )
      }

    companion object {
      private const val SERIES_PAGE_SIZE = 20
      private const val MAX_CONCURRENT_FETCH = 3
    }
  }
