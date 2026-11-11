package org.grakovne.lissen.ui.screens.library.paging

import androidx.paging.PagingSource.LoadParams
import androidx.paging.PagingSource.LoadResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.LibraryPagingException
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.Library
import org.grakovne.lissen.domain.LibraryEntry
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.PagedItems
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibraryPagingSourceErrorTest {
  private val preferences =
    mockk<LibraryPreferences> {
      every { getPreferredLibrary() } returns Library("lib-1", "Library", LibraryType.LIBRARY)
    }

  private val mediaChannel = mockk<LissenMediaProvider>()

  private val refreshParams: LoadParams<Int> = LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false)

  @Test
  fun `default source surfaces an expired session as load error`() =
    runTest {
      // not a matter of reach: the downloaded books would only hide it
      coEvery { mediaChannel.fetchLibrary(any(), any(), any()) } returns
        OperationResult.Error(OperationError.Unauthorized)

      val source = LibraryDefaultPagingSource(preferences, mediaChannel) {}

      val result = source.load(refreshParams)

      assertTrue(result is LoadResult.Error)
      val error = (result as LoadResult.Error).throwable as LibraryPagingException
      assertEquals(OperationError.Unauthorized, error.code)
    }

  @Test
  fun `without the server the downloaded books are listed, and the next pages stay local`() =
    runTest {
      val downloaded = Book(id = "d1", subtitle = null, series = null, title = "Downloaded", author = null)
      coEvery { mediaChannel.fetchLibrary(any(), any(), any()) } returns OperationResult.Error(OperationError.NetworkError)
      coEvery { mediaChannel.fetchDownloadedLibrary("lib-1", any(), any()) } returns
        OperationResult.Success(PagedItems(items = listOf(LibraryEntry.BookEntry(downloaded)), currentPage = 0, totalItems = 1))

      var offline = false
      val source = LibraryDefaultPagingSource(preferences, mediaChannel, onOfflineChanged = { offline = it }) {}

      val first = source.load(refreshParams)
      source.load(LoadParams.Append(key = 1, loadSize = 20, placeholdersEnabled = false))

      assertTrue(offline)
      assertEquals(listOf("d1"), (first as LoadResult.Page).data.map { (it as LibraryEntry.BookEntry).book.id })
      // one server attempt only: the next page went straight to the phone
      io.mockk.coVerify(exactly = 1) { mediaChannel.fetchLibrary(any(), any(), any()) }
      io.mockk.coVerify { mediaChannel.fetchDownloadedLibrary("lib-1", any(), 1) }
    }

  @Test
  fun `a server that does not answer in time counts as out of reach`() =
    runTest {
      coEvery { mediaChannel.fetchLibrary(any(), any(), any()) } coAnswers {
        kotlinx.coroutines.delay(60_000)
        OperationResult.Success(PagedItems(items = emptyList(), currentPage = 0, totalItems = 0))
      }
      coEvery { mediaChannel.fetchDownloadedLibrary(any(), any(), any()) } returns
        OperationResult.Success(PagedItems(items = emptyList(), currentPage = 0, totalItems = 0))

      var offline = false
      val source = LibraryDefaultPagingSource(preferences, mediaChannel, onOfflineChanged = { offline = it }) {}

      source.load(refreshParams)

      assertTrue(offline)
      assertEquals(LIBRARY_SERVER_TIMEOUT_MS, testScheduler.currentTime)
    }

  @Test
  fun `default source returns page on success`() =
    runTest {
      val book = Book(id = "b1", subtitle = null, series = null, title = "Book", author = null)
      coEvery { mediaChannel.fetchLibrary(any(), any(), any()) } returns
        OperationResult.Success(
          PagedItems(items = listOf(LibraryEntry.BookEntry(book)), currentPage = 0, totalItems = 1),
        )

      var totalCount = 0
      val source = LibraryDefaultPagingSource(preferences, mediaChannel) { totalCount = it }

      val result = source.load(refreshParams)

      assertTrue(result is LoadResult.Page)
      assertEquals(1, (result as LoadResult.Page).data.size)
      assertEquals(1, totalCount)
    }

  @Test
  fun `search source surfaces network failure as load error`() =
    runTest {
      coEvery { mediaChannel.searchBooks(any(), any(), any()) } returns
        OperationResult.Error(OperationError.NetworkError)

      val source =
        LibrarySearchPagingSource(
          preferences = preferences,
          mediaChannel = mediaChannel,
          searchToken = "query",
          limit = 50,
        ) {}

      val result = source.load(refreshParams)

      assertTrue(result is LoadResult.Error)
      val error = (result as LoadResult.Error).throwable as LibraryPagingException
      assertEquals(OperationError.NetworkError, error.code)
    }

  @Test
  fun `search source returns page on success`() =
    runTest {
      val book = Book(id = "b1", subtitle = null, series = null, title = "Book", author = null)
      coEvery { mediaChannel.searchBooks(any(), any(), any()) } returns
        OperationResult.Success(listOf(book))

      val source =
        LibrarySearchPagingSource(
          preferences = preferences,
          mediaChannel = mediaChannel,
          searchToken = "query",
          limit = 50,
        ) {}

      val result = source.load(refreshParams)

      assertTrue(result is LoadResult.Page)
      assertEquals(1, (result as LoadResult.Page).data.size)
    }
}
