package org.grakovne.lissen.logging

/**
 * The entries of a log text, the most recent first, at most [maxEntries]: an entry starts with
 * its timestamp ("2026-12-02 10:15:00.123 I/Tag: message"); the lines after it that do not (a
 * stack trace) belong to it, so a crash reads as one entry.
 */
fun lastLogEntries(
  text: String,
  maxEntries: Int,
): List<String> {
  val entries = mutableListOf<StringBuilder>()

  text.lineSequence().forEach { line ->
    if (line.isBlank()) return@forEach
    when {
      ENTRY_START.containsMatchIn(line) || entries.isEmpty() -> entries.add(StringBuilder(line))
      else -> entries.last().append('\n').append(line)
    }
  }

  return entries.takeLast(maxEntries).map { it.toString() }.asReversed()
}

private val ENTRY_START = Regex("""^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")
