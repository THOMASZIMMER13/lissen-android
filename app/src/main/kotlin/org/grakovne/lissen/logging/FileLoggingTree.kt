package org.grakovne.lissen.logging

import android.util.Log
import timber.log.Timber
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.io.Writer
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FileLoggingTree(
  private val logFile: File,
  private val maxSizeBytes: Int = 10240 * 1024,
  private val trimThresholdBytes: Int = 12800 * 1024,
) : Timber.DebugTree(),
  Closeable {
  private val executor =
    Executors.newSingleThreadExecutor { r ->
      Thread(r, "file-logging").apply { isDaemon = true }
    }

  private val writer: Writer

  init {
    logFile.parentFile?.mkdirs()
    writer =
      OutputStreamWriter(
        BufferedOutputStream(FileOutputStream(logFile, true), BUFFER_SIZE),
        StandardCharsets.UTF_8,
      )
  }

  override fun log(
    priority: Int,
    tag: String?,
    message: String,
    t: Throwable?,
  ) {
    // the file can be read on screen, exported and shared: no server address and no token in
    // it, whatever the message says
    val line = redactSecrets(redactUrls(buildLogLine(priority, tag, message, t)))
    executor.execute { write(line) }
  }

  /**
   * A crash, written before the app closes: the write is waited for (a little), where an
   * ordinary line is written in the background and would be lost with the process.
   */
  fun logCrashNow(
    thread: Thread,
    error: Throwable,
  ) {
    val line =
      redactSecrets(
        redactUrls(buildLogLine(Log.ERROR, CRASH_TAG, "Crash in thread ${thread.name}", error)),
      )
    runCatching { executor.submit { write(line) }.get(CRASH_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
  }

  /** Empties the log ("Clear the log"); what is logged next starts a new one. */
  fun clear() {
    runCatching {
      executor
        .submit {
          writer.flush()
          RandomAccessFile(logFile, "rw").use { it.setLength(0) }
        }.get(CRASH_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }
  }

  private fun write(line: String) {
    try {
      writer.write(line)
      writer.flush()
      if (logFile.length() > trimThresholdBytes) {
        trimFile(logFile, maxSizeBytes)
      }
    } catch (_: IOException) {
    }
  }

  override fun close() {
    executor.execute { writer.close() }
    executor.shutdown()
  }

  private fun buildLogLine(
    priority: Int,
    tag: String?,
    message: String,
    t: Throwable?,
  ): String = buildLogLine(priority, tag, message, t, TIMESTAMP_FORMATTER.format(LocalDateTime.now()))

  private companion object {
    const val BUFFER_SIZE = 8 * 1024
    const val CRASH_TAG = "Crash"
    const val CRASH_WRITE_TIMEOUT_MS = 2_000L
    val TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
  }
}

fun buildLogLine(
  priority: Int,
  tag: String?,
  message: String,
  t: Throwable?,
  timestamp: String,
): String {
  val level = priorityToShortLevel(priority)
  return buildString(message.length + 128) {
    append(timestamp)
    append(' ')
    append(level)
    append('/')
    append(tag ?: DEFAULT_TAG)
    append(": ")
    append(message)
    if (t != null) {
      append('\n')
      append(Log.getStackTraceString(t))
    }
    append('\n')
  }
}

fun priorityToShortLevel(priority: Int): Char =
  when (priority) {
    Log.VERBOSE -> 'V'
    Log.DEBUG -> 'D'
    Log.INFO -> 'I'
    Log.WARN -> 'W'
    Log.ERROR -> 'E'
    Log.ASSERT -> 'A'
    else -> '?'
  }

const val DEFAULT_TAG = "TAG"

@Throws(IOException::class)
fun trimFile(
  logFile: File,
  maxSizeBytes: Int,
) {
  val fileLength = logFile.length()
  if (fileLength <= maxSizeBytes.toLong()) return

  RandomAccessFile(logFile, "rw").use { raf ->
    val startOffset = fileLength - maxSizeBytes.toLong()
    raf.seek(startOffset)

    val buffer = ByteArray(maxSizeBytes)
    val bytesRead = raf.read(buffer)
    if (bytesRead <= 0) return

    val writeOffset = findLineStart(buffer, bytesRead)

    raf.seek(0)
    raf.write(buffer, writeOffset, bytesRead - writeOffset)
    raf.setLength((bytesRead - writeOffset).toLong())
  }
}

fun findLineStart(
  buffer: ByteArray,
  bytesRead: Int,
): Int {
  for (i in 0 until bytesRead) {
    if (buffer[i] == '\n'.code.toByte()) {
      val next = i + 1
      if (next < bytesRead) return next
      break
    }
  }
  return 0
}
