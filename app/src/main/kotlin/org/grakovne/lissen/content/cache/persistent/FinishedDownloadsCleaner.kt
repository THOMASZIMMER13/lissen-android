package org.grakovne.lissen.content.cache.persistent

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.grakovne.lissen.R
import org.grakovne.lissen.common.FinishedDownloadsRetention
import org.grakovne.lissen.common.RunningComponent
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.persistence.preferences.DownloadPreferences
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** The books finished long enough ago to be removed now. */
internal fun dueDeletions(
  pending: Map<String, Long>,
  retention: FinishedDownloadsRetention,
  now: Long,
): Set<String> {
  val delayMs = retention.delayMs ?: return emptySet()
  return pending.filterValues { finishedAt -> now - finishedAt >= delayMs }.keys
}

/**
 * The "Remove finished books" setting (off by default): a downloaded book that is finished
 * (played to its end, or marked finished) is removed from the phone once the chosen delay has
 * passed, never right away. Listening to it again, or marking it not finished, keeps it. Only the
 * files on the phone go; the server and the listening progress are untouched.
 */
@Singleton
class FinishedDownloadsCleaner
  @Inject
  constructor(
    private val preferences: DownloadPreferences,
    private val cachingManager: ContentCachingManager,
    private val announcements: AnnouncementBus,
  ) : RunningComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    // a clock tests can move
    internal var clock: () -> Long = System::currentTimeMillis

    override fun onCreate() {
      scope.launch {
        while (true) {
          cleanUpDue()
          delay(CHECK_INTERVAL_MS)
        }
      }
    }

    /** A book was finished: if it is downloaded and the setting is on, it is set to be removed. */
    fun onBookFinished(bookId: String) {
      scope.launch {
        lock.withLock {
          if (preferences.getFinishedDownloadsRetention() == FinishedDownloadsRetention.OFF) return@withLock
          if (bookId !in cachingManager.provideCachedBookIds().first()) return@withLock

          preferences.savePendingFinishedDeletions(preferences.getPendingFinishedDeletions() + (bookId to clock()))
        }
      }
    }

    /** The book is listened to again, or marked not finished: it stays. */
    fun keep(bookId: String) {
      scope.launch {
        lock.withLock {
          val pending = preferences.getPendingFinishedDeletions()
          if (bookId in pending) preferences.savePendingFinishedDeletions(pending - bookId)
        }
      }
    }

    /** Removes the books whose delay has passed, said once; turning the setting off forgets them all. */
    suspend fun cleanUpDue() =
      lock.withLock {
        val pending = preferences.getPendingFinishedDeletions()
        if (pending.isEmpty()) return@withLock

        val retention = preferences.getFinishedDownloadsRetention()
        if (retention == FinishedDownloadsRetention.OFF) {
          preferences.savePendingFinishedDeletions(emptyMap())
          return@withLock
        }

        val due = dueDeletions(pending, retention, clock())
        if (due.isEmpty()) return@withLock

        due.forEach { bookId ->
          runCatching { cachingManager.dropCache(bookId) }
            .onFailure { Timber.w(it, "Unable to remove finished book $bookId") }
        }
        preferences.savePendingFinishedDeletions(pending - due)
        announcements.announce(R.string.announcement_finished_downloads_removed, due.size)
      }

    private companion object {
      const val CHECK_INTERVAL_MS = 60L * 60 * 1000
    }
  }

@Module
@InstallIn(SingletonComponent::class)
interface FinishedDownloadsCleanerModule {
  @Binds
  @IntoSet
  fun bindFinishedDownloadsCleaner(cleaner: FinishedDownloadsCleaner): RunningComponent
}
