package org.grakovne.lissen.content.search

import org.grakovne.lissen.domain.SearchEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class SearchEngineTest {
  private val library =
    listOf(
      SearchEntry("1", "Just One Damned Thing After Another", author = "Taylor Jodi", series = "The Chronicles of St Mary's #1"),
      SearchEntry("2", "A Second Chance", author = "Taylor Jodi", series = "The Chronicles of St Mary's #3"),
      SearchEntry("3", "Inconnu à cette adresse", author = "Kresmann Taylor Kathrine"),
      SearchEntry("4", "Shining", author = "Stephen King", narrator = "Hugues Martel"),
      SearchEntry("5", "The King's Speech", author = "Mark Logue"),
      SearchEntry("6", "L'Étranger", author = "Albert Camus", narrator = "Albert Camus"),
      SearchEntry("7", "Éloïse et les secrets", subtitle = "Un roman", author = "Anne Martin"),
      SearchEntry("8", "Ça", author = "Stephen King", series = "Romans de King"),
    ).map(::IndexedEntry)

  private fun ids(query: String) = searchIndex(library, query, limit = 50).hits.map { it.entry.id }

  @Nested
  inner class Filters {
    @Test
    fun `searching in one field, King as a series finds only the series, not the authors`() {
      val outcome = searchIndex(library, "King", limit = 50, fields = setOf(MatchField.SERIES))

      assertEquals(listOf("8"), outcome.hits.map { it.entry.id })
    }

    @Test
    fun `a filter applies before the count and the limit`() {
      val outcome = searchIndex(library, "Taylor", limit = 1, accept = { it.id != "1" })

      assertEquals(2, outcome.total)
      assertEquals(1, outcome.hits.size)
      assertTrue(outcome.hits.none { it.entry.id == "1" })
    }
  }

  @Nested
  inner class Matching {
    @Test
    fun `an author name finds every book of the authors`() {
      assertEquals(setOf("1", "2", "3"), ids("Taylor").toSet())
    }

    @Test
    fun `case, accents and punctuation are ignored`() {
      assertEquals(listOf("7"), ids("eloise"))
      assertEquals(listOf("6"), ids("l etranger"))
      assertEquals(listOf("6"), ids("L'ÉTRANGER"))
    }

    @Test
    fun `the start of a word is enough`() {
      assertEquals(setOf("1", "2", "3"), ids("tay").toSet())
    }

    @Test
    fun `several words match in any order and in different fields`() {
      assertEquals(listOf("4"), ids("king shining"))
      assertEquals(listOf("4"), ids("shining stephen"))
    }

    @Test
    fun `every word of the query has to be found`() {
      assertTrue(ids("taylor shining").isEmpty())
    }

    @Test
    fun `a typo in a long enough word is tolerated`() {
      assertEquals(setOf("1", "2", "3"), ids("tyalor").toSet())
      assertEquals(listOf("4"), ids("shinnig"))
    }

    @Test
    fun `a short word must match exactly or as a start`() {
      // "cq" is not a typo of "ca": words under 5 letters get no tolerance
      assertTrue(ids("cq").isEmpty())
      // "Ça" (exact title) before "Camus" (start of an author name)
      assertEquals(listOf("8", "6"), ids("ca"))
    }

    @Test
    fun `the narrator and the subtitle are searched too`() {
      assertEquals(listOf("4"), ids("martel"))
      assertEquals(listOf("7"), ids("roman un"))
    }

    @Test
    fun `an empty query finds nothing`() {
      assertEquals(SearchOutcome(0, emptyList()), searchIndex(library, "  ' ", limit = 50))
    }
  }

  @Nested
  inner class Ranking {
    @Test
    fun `a title starting with the query comes first`() {
      // "The King's Speech" is a title match, Stephen King's books author matches
      assertEquals("5", ids("king").first())
    }

    @Test
    fun `each result says where it matched`() {
      val hit = searchIndex(library, "jodi", limit = 50).hits.first()

      assertEquals(MatchField.AUTHOR, hit.field)
      assertEquals("Taylor Jodi", hit.fieldText)
    }

    @Test
    fun `the limit caps the list but not the count`() {
      val outcome = searchIndex(library, "taylor", limit = 2)

      assertEquals(3, outcome.total)
      assertEquals(2, outcome.hits.size)
    }
  }

  @Nested
  inner class Distance {
    @Test
    fun `a swap of two letters counts as one edit`() {
      assertEquals(1, editDistance("tyalor", "taylor", max = 2))
    }

    @Test
    fun `the computation stops past the allowed distance`() {
      assertTrue(editDistance("abcdefgh", "zzzzzzzz", max = 2) > 2)
    }
  }
}
