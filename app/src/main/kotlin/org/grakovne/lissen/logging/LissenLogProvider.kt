package org.grakovne.lissen.logging

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import org.grakovne.lissen.persistence.preferences.DiagnosticsPreferences
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LissenLogProvider
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: DiagnosticsPreferences,
  ) {
    private val tree: FileLoggingTree by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
      FileLoggingTree(profileLogFile())
    }

    fun profileLogFile(): File = File(context.cacheDir, FILE_LOG_NAME)

    fun provideLoggingTree(): FileLoggingTree = tree

    fun enableLogging() {
      preferences.saveActivityLoggingEnabled(true)
    }

    fun disableLogging() {
      preferences.saveActivityLoggingEnabled(false)
    }

    /**
     * The last lines of the log, the most recent first (at most [maxLines], read from the end
     * of the file only): what "View the log" shows.
     */
    fun recentLines(maxLines: Int = RECENT_LINES): List<String> {
      val logFile = profileLogFile()
      if (logFile.exists().not() || logFile.length() == 0L) return emptyList()

      val text =
        java.io.RandomAccessFile(logFile, "r").use { file ->
          val start = (file.length() - RECENT_BYTES).coerceAtLeast(0)
          file.seek(start)
          val bytes = ByteArray((file.length() - start).toInt())
          file.readFully(bytes)
          String(bytes, Charsets.UTF_8).let { if (start > 0) it.substringAfter('\n') else it }
        }

      return lastLogEntries(text, maxLines)
    }

    /** "Clear the log": empties it (through the logging tree when it is writing). */
    fun clearLog() {
      if (preferences.isActivityLoggingEnabled()) {
        tree.clear()
      } else {
        profileLogFile().takeIf { it.exists() }?.writeText("")
      }
    }

    fun archiveLogFile(): File? {
      val logFile = profileLogFile()
      if (!logFile.exists() || logFile.length() == 0L) return null

      val archiveFile = File(context.cacheDir, FILE_LOG_ARCHIVE_NAME)
      archiveFile.delete()

      val parameters =
        ZipParameters().apply {
          compressionMethod = CompressionMethod.DEFLATE
          compressionLevel = CompressionLevel.ULTRA
        }

      ZipFile(archiveFile).use { zip ->
        zip.addFile(logFile, parameters)
      }

      return archiveFile
    }

    companion object {
      private const val RECENT_LINES = 300
      private const val RECENT_BYTES = 256L * 1024
      private const val FILE_LOG_NAME = "lisio_log.txt"
      private const val FILE_LOG_ARCHIVE_NAME = "lisio_logs.zip"
    }
  }
