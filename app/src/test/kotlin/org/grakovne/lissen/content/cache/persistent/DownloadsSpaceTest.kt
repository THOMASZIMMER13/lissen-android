package org.grakovne.lissen.content.cache.persistent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DownloadsSpaceTest {
  @TempDir
  lateinit var dir: File

  @Test
  fun `a book's size is every file of its folder, chapters in subfolders included`() {
    val book = File(dir, "book-1").apply { mkdirs() }
    File(book, "cover.jpg").writeBytes(ByteArray(100))
    File(book, "chapters").mkdirs()
    File(book, "chapters/01.mp3").writeBytes(ByteArray(1_000))
    File(book, "chapters/02.mp3").writeBytes(ByteArray(2_000))

    assertEquals(3_100L, book.folderSize())
  }

  @Test
  fun `a book without a folder takes no space`() {
    assertEquals(0L, File(dir, "never-downloaded").folderSize())
  }
}
