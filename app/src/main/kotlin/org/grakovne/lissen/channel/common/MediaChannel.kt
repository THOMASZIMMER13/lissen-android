package org.grakovne.lissen.channel.common

import android.net.Uri
import okhttp3.OkHttpClient
import org.grakovne.lissen.channel.audiobookshelf.Host
import org.grakovne.lissen.common.LibraryGrouping
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.CreateBookmarkRequest
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryEntry
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.ListeningState
import org.grakovne.lissen.domain.ListeningStatemark
import org.grakovne.lissen.domain.PagedItems
import org.grakovne.lissen.domain.PlaybackProgress
import org.grakovne.lissen.domain.PlaybackSession
import org.grakovne.lissen.domain.RecentBook
import org.grakovne.lissen.domain.SearchIndexPage
import org.grakovne.lissen.domain.asLibraryEntries
import java.io.File

interface MediaChannel {
  fun getLibraryType(): LibraryType

  fun provideFileUri(
    libraryItemId: String,
    fileId: String,
  ): Uri

  fun provideDownloadClient(): OkHttpClient?

  suspend fun syncProgress(
    sessionId: String,
    progress: PlaybackProgress,
    timeListened: Double,
  ): OperationResult<Unit>

  suspend fun fetchBookCover(
    bookId: String,
    width: Int? = null,
  ): OperationResult<File>

  suspend fun fetchAuthorCover(
    authorId: String,
    width: Int? = null,
  ): OperationResult<File> = OperationResult.Error(OperationError.InternalError)

  suspend fun fetchBooks(
    libraryId: String,
    pageSize: Int,
    pageNumber: Int,
    extraFilter: Pair<String, String>? = null,
  ): OperationResult<PagedItems<Book>>

  suspend fun fetchLibrary(
    libraryId: String,
    pageSize: Int,
    pageNumber: Int,
    libraryGrouping: LibraryGrouping,
  ): OperationResult<PagedItems<LibraryEntry>> =
    fetchBooks(libraryId, pageSize, pageNumber)
      .map { paged ->
        PagedItems(
          items = paged.items.map { LibraryEntry.BookEntry(it) },
          currentPage = paged.currentPage,
          totalItems = paged.totalItems,
        )
      }

  suspend fun fetchSeriesItems(
    libraryId: String,
    seriesId: String,
  ): OperationResult<List<Book>> = OperationResult.Success(emptyList())

  suspend fun fetchAuthorBooks(
    libraryId: String,
    authorId: String,
  ): OperationResult<List<Book>> = OperationResult.Success(emptyList())

  suspend fun searchBooks(
    libraryId: String,
    query: String,
    limit: Int,
  ): OperationResult<List<Book>>

  /**
   * One page of every book of the library with its searchable fields, for the in-app search
   * index: by title, or the most recently added first when [newestFirst]. Libraries without an
   * index (podcasts) answer UnsupportedError.
   */
  suspend fun fetchSearchIndexPage(
    libraryId: String,
    pageSize: Int,
    pageNumber: Int,
    newestFirst: Boolean = false,
  ): OperationResult<SearchIndexPage> = OperationResult.Error(OperationError.UnsupportedError)

  /** Marks a book finished on the server (it leaves "Continue listening"). Books only. */
  suspend fun markAsFinished(itemId: String): OperationResult<Unit> = OperationResult.Error(OperationError.UnsupportedError)

  /**
   * The listening state of every book the listener has started or finished, in one request
   * (a book missing from it is not started). Books only.
   */
  suspend fun fetchListeningStates(): OperationResult<Map<String, ListeningState>> = OperationResult.Error(OperationError.UnsupportedError)

  /** Marks a book not finished again on the server, keeping its position. Books only. */
  suspend fun markAsUnfinished(itemId: String): OperationResult<Unit> = OperationResult.Error(OperationError.UnsupportedError)

  /** Takes a book off "Continue listening", keeping its position. Books only. */
  suspend fun removeFromContinueListening(itemId: String): OperationResult<Unit> = OperationResult.Error(OperationError.UnsupportedError)

  /** Recently added books for the Home "New" shelf. Empty by default (e.g. for podcasts). */
  suspend fun fetchRecentlyAddedBooks(libraryId: String): OperationResult<List<Book>> = OperationResult.Success(emptyList())

  suspend fun fetchLibraries(): OperationResult<List<Library>>

  suspend fun fetchLibrary(libraryId: String): OperationResult<Library>

  suspend fun startPlayback(
    bookId: String,
    episodeId: String,
    supportedMimeTypes: List<String>,
    deviceId: String,
  ): OperationResult<PlaybackSession>

  fun fetchConnectionHost(): OperationResult<Host>

  suspend fun fetchConnectionInfo(): OperationResult<ConnectionInfo>

  suspend fun fetchRecentListenedBooks(libraryId: String): OperationResult<List<RecentBook>>

  suspend fun fetchBook(bookId: String): OperationResult<DetailedItem>

  suspend fun fetchBookmarks(libraryItemId: String): OperationResult<List<Bookmark>>

  suspend fun dropBookmark(bookmark: Bookmark): OperationResult<Unit>

  suspend fun createBookmark(request: CreateBookmarkRequest): OperationResult<Bookmark>
}
