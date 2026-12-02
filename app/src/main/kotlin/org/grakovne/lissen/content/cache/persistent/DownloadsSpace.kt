package org.grakovne.lissen.content.cache.persistent

import java.io.File

/** The space the downloaded books take, each and in all, and what is left where they are stored. */
data class DownloadsSpace(
  val bookCount: Int,
  val usedBytes: Long,
  val freeBytes: Long,
  val bytesPerBook: Map<String, Long>,
)

/** The size of every file under this folder; 0 when it does not exist. */
internal fun File.folderSize(): Long =
  when (exists()) {
    true -> walkTopDown().filter { it.isFile }.sumOf { it.length() }
    false -> 0L
  }
