package org.grakovne.lissen.content.series

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.BookSeries
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class NextInSeriesTest {
  private fun tome(sequence: String) =
    Book(id = "t$sequence", subtitle = null, series = "Dune #$sequence", title = "Tome $sequence", author = "Frank Herbert")

  @Nested
  inner class Order {
    @Test
    fun `the next book follows the series order, not the list order`() {
      val books = listOf(tome("3"), tome("1"), tome("2"))

      assertEquals("t2", nextInSeries(books, "t1")?.id)
      assertEquals("t3", nextInSeries(books, "t2")?.id)
    }

    @Test
    fun `numbers are compared as numbers`() {
      assertEquals("t10", nextInSeries(listOf(tome("10"), tome("9")), "t9")?.id)
    }

    @Test
    fun `a book in several series is ordered by this series' number`() {
      // "Ryanverse #7, Jack Ryan #2": second in Jack Ryan, whatever its Ryanverse number
      val first = Book(id = "jr1", subtitle = null, series = "Ryanverse #9, Jack Ryan #1", title = "One", author = null)
      val second = Book(id = "jr2", subtitle = null, series = "Ryanverse #7, Jack Ryan #2", title = "Two", author = null)
      val third = Book(id = "jr3", subtitle = null, series = "Ryanverse #3, Jack Ryan #3", title = "Three", author = null)

      assertEquals("jr2", nextInSeries(listOf(third, second, first), "jr1", seriesName = "Jack Ryan")?.id)
    }

    @Test
    fun `the last book, or one not in the series, has no next`() {
      val books = listOf(tome("1"), tome("2"))

      assertNull(nextInSeries(books, "t2"))
      assertNull(nextInSeries(books, "elsewhere"))
    }
  }

  @Nested
  inner class Lookup {
    private val provider = mockk<LissenMediaProvider>()
    private val preferences = mockk<LibraryPreferences>(relaxed = true)
    private val finder = NextInSeriesFinder(provider, preferences)

    private val dune1 =
      mockk<DetailedItem>(relaxed = true) {
        every { id } returns "t1"
        every { libraryType } returns LibraryType.LIBRARY
        every { libraryId } returns "lib"
        every { series } returns listOf(BookSeries(serialNumber = "1", name = "Dune", id = "ser-dune"))
      }

    @Test
    fun `the series is asked from the server`() =
      runTest {
        coEvery { provider.fetchSeriesItems("lib", "ser-dune") } returns OperationResult.Success(listOf(tome("1"), tome("2")))

        assertEquals("t2", finder.find(dune1)?.id)
      }

    @Test
    fun `offline, the next downloaded book is still found`() =
      runTest {
        coEvery { provider.fetchSeriesItems(any(), any()) } returns OperationResult.Error(OperationError.NetworkError)
        coEvery { provider.fetchDownloadedSeriesItems("lib", "ser-dune") } returns OperationResult.Success(listOf(tome("1"), tome("2")))

        assertEquals("t2", finder.find(dune1)?.id)
      }

    @Test
    fun `a server that does not answer is not waited for long`() =
      runTest {
        coEvery { provider.fetchSeriesItems(any(), any()) } coAnswers {
          delay(60_000)
          OperationResult.Success(emptyList())
        }
        coEvery { provider.fetchDownloadedSeriesItems(any(), any()) } returns OperationResult.Success(listOf(tome("1"), tome("2")))

        assertEquals("t2", finder.find(dune1)?.id)
        assertEquals(SERIES_LOOKUP_TIMEOUT_MS, testScheduler.currentTime)
      }

    @Test
    fun `a podcast or a book outside a series has no next book`() =
      runTest {
        every { dune1.libraryType } returns LibraryType.PODCAST
        assertNull(finder.find(dune1))

        every { dune1.libraryType } returns LibraryType.LIBRARY
        every { dune1.series } returns emptyList()
        assertNull(finder.find(dune1))
      }
  }
}
