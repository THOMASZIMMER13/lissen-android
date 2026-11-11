package org.grakovne.lissen.content.search

import org.grakovne.lissen.domain.SearchEntry
import java.text.Normalizer
import java.util.Locale

/** Where a result matched, most telling first (it also weighs the score). */
enum class MatchField(
  val weight: Int,
) {
  TITLE(5),
  AUTHOR(4),
  SERIES(3),
  NARRATOR(2),
  SUBTITLE(1),
}

data class SearchHit(
  val entry: SearchEntry,
  val score: Int,
  // the field that contributed most, with its text, to say why the book is listed
  val field: MatchField,
  val fieldText: String,
)

data class SearchOutcome(
  val total: Int,
  val hits: List<SearchHit>,
)

/** An entry with its fields already normalized and split into words, built once per index. */
class IndexedEntry(
  val entry: SearchEntry,
) {
  internal val words: Map<MatchField, List<String>> =
    buildMap {
      put(MatchField.TITLE, words(entry.title))
      entry.author?.let { put(MatchField.AUTHOR, words(it)) }
      entry.series?.let { put(MatchField.SERIES, words(it)) }
      entry.narrator?.let { put(MatchField.NARRATOR, words(it)) }
      entry.subtitle?.let { put(MatchField.SUBTITLE, words(it)) }
    }

  internal val normalizedTitle: String = normalize(entry.title)

  internal fun text(field: MatchField): String =
    when (field) {
      MatchField.TITLE -> entry.title
      MatchField.AUTHOR -> entry.author.orEmpty()
      MatchField.SERIES -> entry.series.orEmpty()
      MatchField.NARRATOR -> entry.narrator.orEmpty()
      MatchField.SUBTITLE -> entry.subtitle.orEmpty()
    }
}

/**
 * Searches the library like a search engine: case, accents and punctuation are ignored; every
 * word of the query must be found somewhere in the book (title, author, series, narrator or
 * subtitle), in any order; a word matches a whole word, the start of a word, a part of a word
 * (3 letters or more), or a word with a typo (1 letter off from 5 letters, 2 from 8). Results
 * are ranked by how well and where they match, then by title; [limit] caps what is returned,
 * [SearchOutcome.total] counts every match.
 */
fun searchIndex(
  entries: List<IndexedEntry>,
  query: String,
  limit: Int,
  // "Search in": only these fields count (every field by default)
  fields: Set<MatchField> = MatchField.entries.toSet(),
  // the user's filters (downloaded, listening state), applied before the count and the limit
  accept: (SearchEntry) -> Boolean = { true },
): SearchOutcome {
  val queryWords = words(query)
  if (queryWords.isEmpty()) return SearchOutcome(total = 0, hits = emptyList())

  val normalizedQuery = queryWords.joinToString(" ")

  val hits =
    entries
      .filter { accept(it.entry) }
      .mapNotNull { indexed -> scoreEntry(indexed, queryWords, normalizedQuery, fields) }
      .sortedWith(compareByDescending<SearchHit> { it.score }.thenBy { it.entry.title.lowercase(Locale.ROOT) })

  return SearchOutcome(total = hits.size, hits = hits.take(limit))
}

private fun scoreEntry(
  indexed: IndexedEntry,
  queryWords: List<String>,
  normalizedQuery: String,
  fields: Set<MatchField>,
): SearchHit? {
  var total = 0
  val perField = mutableMapOf<MatchField, Int>()

  for (queryWord in queryWords) {
    var best = 0
    var bestField: MatchField? = null

    for ((field, fieldWords) in indexed.words) {
      if (field !in fields) continue
      val score = fieldWords.maxOfOrNull { wordScore(queryWord, it) } ?: 0
      val weighted = score * field.weight
      if (weighted > best) {
        best = weighted
        bestField = field
      }
    }

    // every word of the query has to be found somewhere
    if (bestField == null) return null

    total += best
    perField[bestField] = (perField[bestField] ?: 0) + best
  }

  if (MatchField.TITLE in fields && indexed.normalizedTitle.startsWith(normalizedQuery)) total += TITLE_START_BONUS

  val field = perField.maxBy { it.value }.key
  return SearchHit(entry = indexed.entry, score = total, field = field, fieldText = indexed.text(field))
}

/** How well one query word matches one word of a book: 0 when it does not. */
internal fun wordScore(
  query: String,
  word: String,
): Int =
  when {
    word == query -> EXACT
    word.startsWith(query) -> PREFIX
    query.length >= 3 && word.contains(query) -> INSIDE
    isTypo(query, word) -> TYPO
    else -> 0
  }

private fun isTypo(
  query: String,
  word: String,
): Boolean {
  val allowed =
    when {
      query.length >= 8 -> 2
      query.length >= 5 -> 1
      else -> return false
    }
  if (kotlin.math.abs(query.length - word.length) > allowed) return false

  return editDistance(query, word, allowed) <= allowed
}

/** Damerau-Levenshtein distance (a swap of two letters counts as one), stopping past [max]. */
internal fun editDistance(
  a: String,
  b: String,
  max: Int,
): Int {
  val previous2 = IntArray(b.length + 1)
  var previous = IntArray(b.length + 1) { it }
  var current = IntArray(b.length + 1)

  for (i in 1..a.length) {
    current[0] = i
    var rowMin = current[0]

    for (j in 1..b.length) {
      val cost = if (a[i - 1] == b[j - 1]) 0 else 1
      var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
      if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
        value = minOf(value, previous2[j - 2] + 1)
      }
      current[j] = value
      rowMin = minOf(rowMin, value)
    }

    if (rowMin > max) return max + 1

    previous.copyInto(previous2)
    val swap = previous
    previous = current
    current = swap
  }

  return previous[b.length]
}

/** Lowercase, without accents nor punctuation, split into words. */
internal fun words(text: String): List<String> =
  normalize(text)
    .split(' ')
    .filter { it.isNotEmpty() }

internal fun normalize(text: String): String =
  Normalizer
    .normalize(text, Normalizer.Form.NFD)
    .replace(DIACRITICS, "")
    .lowercase(Locale.ROOT)
    .replace(NOT_LETTER_OR_DIGIT, " ")
    .trim()
    .replace(SPACES, " ")

private val DIACRITICS = Regex("\\p{Mn}+")
private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{N}]+")
private val SPACES = Regex(" +")

private const val EXACT = 100
private const val PREFIX = 70
private const val INSIDE = 40
private const val TYPO = 20
private const val TITLE_START_BONUS = 200
