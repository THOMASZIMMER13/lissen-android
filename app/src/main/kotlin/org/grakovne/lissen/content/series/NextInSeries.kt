package org.grakovne.lissen.content.series

import kotlinx.coroutines.withTimeoutOrNull
import org.grakovne.lissen.common.sortedBySeriesPosition
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject
import javax.inject.Singleton

/** The book after [currentId] in reading order, or null (last of the series, or not found). */
internal fun nextInSeries(
  books: List<Book>,
  currentId: String,
  // a book in several series carries one number per series: this series' one orders them
  seriesName: String? = null,
): Book? {
  val ordered = books.sortedBySeriesPosition(seriesName)
  val index = ordered.indexOfFirst { it.id == currentId }
  return if (index < 0) null else ordered.getOrNull(index + 1)
}

/**
 * Finds the next book of a series when one ends, to offer it. The series is asked from the
 * server (at most [SERIES_LOOKUP_TIMEOUT_MS], so a book ending offline is not left waiting),
 * otherwise from the downloaded books, so the next downloaded book is still offered offline.
 * Nothing for a podcast or a book outside a series.
 */
@Singleton
class NextInSeriesFinder
  @Inject
  constructor(
    private val mediaProvider: LissenMediaProvider,
    private val preferences: LibraryPreferences,
  ) {
    suspend fun find(book: DetailedItem): Book? {
      if (book.libraryType == LibraryType.PODCAST) return null

      val series = book.series.firstOrNull { it.id != null } ?: return null
      val seriesId = series.id ?: return null
      val libraryId = book.libraryId ?: preferences.getPreferredLibrary()?.id ?: return null

      val fromServer =
        withTimeoutOrNull(SERIES_LOOKUP_TIMEOUT_MS) {
          mediaProvider.fetchSeriesItems(libraryId, seriesId).fold({ it }, { null })
        }
      val books =
        fromServer
          ?: mediaProvider.fetchDownloadedSeriesItems(libraryId, seriesId).fold({ it }, { null })
          ?: return null

      return nextInSeries(books, book.id, series.name)
    }
  }

internal const val SERIES_LOOKUP_TIMEOUT_MS = 5_000L
