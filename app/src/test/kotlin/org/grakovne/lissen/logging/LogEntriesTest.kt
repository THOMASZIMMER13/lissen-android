package org.grakovne.lissen.logging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LogEntriesTest {
  private val log =
    """
    2026-12-02 10:00:00.000 I/Home: loaded
    2026-12-02 10:00:01.000 E/Crash: Crash in thread main
    java.lang.IllegalStateException: boom
        at org.grakovne.lissen.Foo.bar(Foo.kt:12)
    2026-12-02 10:00:02.000 W/Downloads: b1 refused: already downloaded

    """.trimIndent()

  @Test
  fun `the most recent entry comes first`() {
    val entries = lastLogEntries(log, maxEntries = 10)

    assertEquals(3, entries.size)
    assertEquals("2026-12-02 10:00:02.000 W/Downloads: b1 refused: already downloaded", entries.first())
  }

  @Test
  fun `a stack trace stays with its entry`() {
    val crash = lastLogEntries(log, maxEntries = 10)[1]

    assertEquals(true, crash.startsWith("2026-12-02 10:00:01.000 E/Crash"))
    assertEquals(true, crash.contains("IllegalStateException: boom"))
    assertEquals(true, crash.contains("Foo.kt:12"))
  }

  @Test
  fun `only the last entries are kept`() {
    assertEquals(listOf("2026-12-02 10:00:02.000 W/Downloads: b1 refused: already downloaded"), lastLogEntries(log, maxEntries = 1))
  }
}
