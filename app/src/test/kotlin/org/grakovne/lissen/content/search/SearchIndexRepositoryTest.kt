package org.grakovne.lissen.content.search

import android.content.Context
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.SearchEntry
import org.grakovne.lissen.domain.SearchIndexPage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SearchIndexRepositoryTest {
  @TempDir
  lateinit var filesDir: File

  private val context = mockk<Context>(relaxed = true)
  private val provider = mockk<LissenMediaProvider>(relaxed = true)
  private val announcements = mockk<AnnouncementBus>(relaxed = true)

  private var now = 0L
  private var unmetered = true

  private fun book(id: String) = SearchEntry(id = id, title = "Title $id", author = "Author $id")

  private fun page(
    total: Int,
    vararg ids: String,
  ) = OperationResult.Success(SearchIndexPage(total = total, entries = ids.map(::book)))

  private fun repository() =
    SearchIndexRepository(context, provider, announcements).also {
      it.clock = { now }
      it.dispatcher = Dispatchers.Unconfined
      it.isUnmeteredNetwork = { unmetered }
    }

  private fun readyIds(repository: SearchIndexRepository) = (repository.state.value as SearchIndexState.Ready).entries.map { it.entry.id }

  @BeforeEach
  fun setup() {
    every { context.filesDir } returns filesDir
    coEvery { provider.fetchSearchIndexPage("lib", any(), any(), true) } returns page(0)
  }

  @Test
  fun `the first preparation builds the whole library page by page and saves it`() =
    runBlocking {
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns page(3, "1", "2")
      coEvery { provider.fetchSearchIndexPage("lib", any(), 1, false) } returns page(3, "3")

      val repository = repository()
      repository.prepare("lib")

      assertEquals(listOf("1", "2", "3"), readyIds(repository))
      assertTrue(File(filesDir, "search_index.json").exists())
    }

  @Test
  fun `a saved index is used at once, with only the newest books fetched`() =
    runBlocking {
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns page(2, "1", "2")
      repository().prepare("lib")

      // a new start of the app, a book added on the server since
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, true) } returns page(3, "9", "2")
      now += 60_000
      val restarted = repository()
      restarted.prepare("lib")

      assertEquals(listOf("9", "1", "2"), readyIds(restarted))
      coVerify(exactly = 1) { provider.fetchSearchIndexPage("lib", any(), 0, false) }
    }

  @Test
  fun `a day-old index is rebuilt on an unmetered network only`() =
    runBlocking {
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns page(1, "1")
      repository().prepare("lib")
      now += SearchIndexRepository.REBUILD_AFTER_MS

      unmetered = false
      repository().prepare("lib")
      coVerify(exactly = 1) { provider.fetchSearchIndexPage("lib", any(), 0, false) }

      unmetered = true
      repository().prepare("lib")
      coVerify(exactly = 2) { provider.fetchSearchIndexPage("lib", any(), 0, false) }
    }

  @Test
  fun `a failed first build leaves the search to the server`() =
    runBlocking {
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns OperationResult.Error(OperationError.NetworkError)

      val repository = repository()
      repository.prepare("lib")

      assertInstanceOf(SearchIndexState.Failed::class.java, repository.state.value)
    }

  @Test
  fun `a failed rebuild keeps the current index and says so`() =
    runBlocking {
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns page(1, "1")
      val repository = repository()
      repository.prepare("lib")

      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns OperationResult.Error(OperationError.NetworkError)
      repository.rebuild("lib")

      assertEquals(listOf("1"), readyIds(repository))
      verify { announcements.announce(R.string.announcement_search_index_failed) }
    }

  @Test
  fun `a rebuild asked by the user announces the number of books`() =
    runBlocking {
      coEvery { provider.fetchSearchIndexPage("lib", any(), 0, false) } returns page(2, "1", "2")
      val repository = repository()

      repository.rebuild("lib")

      verify { announcements.announce(R.string.announcement_search_index_updated, 2) }
    }
}
