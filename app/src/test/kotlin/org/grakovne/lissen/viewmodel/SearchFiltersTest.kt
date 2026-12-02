package org.grakovne.lissen.viewmodel

import org.grakovne.lissen.content.search.MatchField
import org.grakovne.lissen.domain.ListeningState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchFiltersTest {
  private val downloaded = setOf("d1")
  private val states = mapOf("p1" to ListeningState.IN_PROGRESS, "f1" to ListeningState.FINISHED)

  private fun SearchFilters.ids(vararg ids: String) = ids.filter { accepts(it, downloaded, states) }

  @Test
  fun `no filter keeps everything`() {
    assertEquals(listOf("d1", "p1", "f1", "x"), SearchFilters().ids("d1", "p1", "f1", "x"))
    assertFalse(SearchFilters().active)
  }

  @Test
  fun `downloaded only keeps the books on the phone`() {
    assertEquals(listOf("d1"), SearchFilters(downloadedOnly = true).ids("d1", "p1", "x"))
  }

  @Test
  fun `a book without any progress is not started`() {
    assertEquals(listOf("d1", "x"), SearchFilters(listening = ListeningFilter.NOT_STARTED).ids("d1", "p1", "f1", "x"))
    assertEquals(listOf("p1"), SearchFilters(listening = ListeningFilter.IN_PROGRESS).ids("d1", "p1", "f1", "x"))
    assertEquals(listOf("f1"), SearchFilters(listening = ListeningFilter.FINISHED).ids("d1", "p1", "f1", "x"))
  }

  @Test
  fun `search in one field, or everywhere`() {
    assertEquals(setOf(MatchField.SERIES), SearchFilters(field = MatchField.SERIES).fields)
    assertEquals(MatchField.entries.toSet(), SearchFilters().fields)
    assertTrue(SearchFilters(field = MatchField.SERIES).active)
  }

  @Test
  fun `server results go through the filters, and none left is nothing found`() {
    val results =
      SearchUiState.Results(
        items = listOf(SearchResultItem("p1", "Dune", null), SearchResultItem("x", "Ça", null)),
        total = 2,
      )

    assertEquals(SearchUiState.Results(listOf(SearchResultItem("p1", "Dune", null)), 1), results.filtered("q") { it == "p1" })
    assertEquals(SearchUiState.Empty("q"), results.filtered("q") { false })
  }
}
