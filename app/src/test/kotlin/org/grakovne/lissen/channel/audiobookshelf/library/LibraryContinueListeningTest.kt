package org.grakovne.lissen.channel.audiobookshelf.library

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.grakovne.lissen.channel.audiobookshelf.common.api.AudioBookshelfRepository
import org.grakovne.lissen.channel.audiobookshelf.common.converter.LibraryListResponseConverter
import org.grakovne.lissen.channel.audiobookshelf.common.model.MediaProgressResponse
import org.grakovne.lissen.channel.audiobookshelf.library.converter.LibrarySearchItemsConverter
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

class LibraryContinueListeningTest {
  private val repository = mockk<AudioBookshelfRepository>()

  private val channel =
    LibraryAudiobookshelfChannel(
      hostProvider = mockk(relaxed = true),
      repository = repository,
      recentListeningResponseConverter = mockk(relaxed = true),
      preferences = mockk(relaxed = true),
      syncService = mockk(relaxed = true),
      sessionResponseConverter = mockk(relaxed = true),
      libraryResponseConverter = mockk(relaxed = true),
      connectionInfoResponseConverter = mockk(relaxed = true),
      bookmarksResponseConverter = mockk(relaxed = true),
      bookmarkItemResponseConverter = mockk(relaxed = true),
      libraryOrderingRequestConverter = mockk(relaxed = true),
      libraryFilteringRequestConverter = mockk(relaxed = true),
      libraryPageResponseConverter = mockk(relaxed = true),
      libraryAuthorsResponseConverter = mockk(relaxed = true),
      bookResponseConverter = mockk(relaxed = true),
      librarySearchItemsConverter = LibrarySearchItemsConverter(),
      libraryListResponseConverter = LibraryListResponseConverter(),
    )

  private fun progress(id: String?) =
    OperationResult.Success(
      MediaProgressResponse(
        id = id,
        libraryItemId = "book-1",
        episodeId = null,
        currentTime = 120.0,
        isFinished = false,
        lastUpdate = 1L,
        progress = 0.01,
      ),
    )

  @Test
  fun `removing uses the progress's own id, not the book's`() =
    runBlocking {
      // seen on Audiobookshelf 2.37: the progress id is a UUID distinct from the book id
      coEvery { repository.fetchLibraryItemProgress("book-1") } returns progress("6f1c2d3e-0000-4000-8000-000000000001")
      coEvery { repository.removeFromContinueListening(any()) } returns OperationResult.Success(Unit)

      val result = channel.removeFromContinueListening("book-1")

      assertInstanceOf(OperationResult.Success::class.java, result)
      coVerify { repository.removeFromContinueListening("6f1c2d3e-0000-4000-8000-000000000001") }
    }

  @Test
  fun `no progress id means nothing to remove`() =
    runBlocking {
      coEvery { repository.fetchLibraryItemProgress("book-1") } returns progress(null)

      val result = channel.removeFromContinueListening("book-1")

      assertEquals(OperationError.NotFoundError, (result as OperationResult.Error).code)
      coVerify(exactly = 0) { repository.removeFromContinueListening(any()) }
    }

  @Test
  fun `an unreachable server is reported as such`() =
    runBlocking {
      coEvery { repository.fetchLibraryItemProgress("book-1") } returns OperationResult.Error(OperationError.NetworkError)

      val result = channel.removeFromContinueListening("book-1")

      assertEquals(OperationError.NetworkError, (result as OperationResult.Error).code)
    }

  @Test
  fun `marking finished goes to the book's progress`() =
    runBlocking {
      coEvery { repository.markLibraryItemFinished("book-1") } returns OperationResult.Success(Unit)

      channel.markAsFinished("book-1")

      coVerify { repository.markLibraryItemFinished("book-1") }
    }
}
