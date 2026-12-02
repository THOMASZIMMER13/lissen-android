package org.grakovne.lissen.content.cache.persistent

import org.grakovne.lissen.content.cache.common.toFileKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OrphanDownloadsTest {
  @Test
  fun `a book folder no downloaded book owns is an interrupted download`() {
    val kept = "book-1".toFileKey()
    val interrupted = "book-2".toFileKey()

    assertEquals(listOf(interrupted), orphanFolders(listOf(kept, interrupted), downloadedBookIds = setOf("book-1")))
  }

  @Test
  fun `folders that are not book folders are never touched`() {
    assertEquals(emptyList<String>(), orphanFolders(listOf("authors", "tmp", "abc"), downloadedBookIds = emptySet()))
  }
}
