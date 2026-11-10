package org.grakovne.lissen.content.home

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class HomeSnapshotStoreTest {
  @TempDir
  lateinit var filesDir: File

  private val context = mockk<Context>()
  private lateinit var store: HomeSnapshotStore

  private val snapshot =
    HomeSnapshot(
      libraryId = "c24288f4-0636-46c2-80a7-68431b9563a5",
      continueListening = listOf(SnapshotBook("r1", "Dune", "Frank Herbert", listenedPercentage = 42, listenedLastUpdate = 5L)),
      newBooks = listOf(SnapshotBook("n1", "Shining", "Stephen King")),
      favorites = listOf(SnapshotBook("f1", "Ça", "Stephen King")),
    )

  @BeforeEach
  fun setup() {
    every { context.filesDir } returns filesDir
    store = HomeSnapshotStore(context)
  }

  @Test
  fun `a saved Home comes back as it was`() =
    runBlocking {
      store.save(snapshot)

      assertEquals(snapshot, store.load(snapshot.libraryId))
    }

  @Test
  fun `each library keeps its own Home`() =
    runBlocking {
      store.save(snapshot)
      store.save(snapshot.copy(libraryId = "other", newBooks = emptyList()))

      assertEquals(snapshot, store.load(snapshot.libraryId))
      assertEquals(emptyList<SnapshotBook>(), store.load("other")?.newBooks)
    }

  @Test
  fun `nothing saved yet, or an unreadable file, is no Home`() =
    runBlocking {
      assertNull(store.load("never-saved"))

      File(filesDir, "home_snapshot_broken.json").writeText("{ not json")
      assertNull(store.load("broken"))
    }
}
