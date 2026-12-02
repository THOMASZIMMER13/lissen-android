package org.grakovne.lissen.content.cache.persistent

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.common.RunningComponent
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.domain.CacheStatus
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Announces the end of each download, whichever screen (or background service) started it:
 * "<title> downloaded" or "<title> download failed". Started with the app, before any download,
 * so the progress bus never replays an old outcome to it; only the transition into Completed or
 * Error is announced, never the per-percent progress.
 */
@Singleton
class DownloadAnnouncer
  @Inject
  constructor(
    private val cacheProgress: ContentCachingProgress,
    private val localCacheRepository: LocalCacheRepository,
    private val announcements: AnnouncementBus,
  ) : RunningComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lastStatuses = mutableMapOf<String, CacheStatus>()

    override fun onCreate() {
      scope.launch {
        cacheProgress.statusFlow.collect { (itemId, state) ->
          val outcome = downloadOutcome(lastStatuses[itemId], state.status)
          lastStatuses[itemId] = state.status

          when (outcome) {
            DownloadOutcome.COMPLETED -> announceCompleted(itemId)
            DownloadOutcome.FAILED -> announceFailed(itemId)
            null -> Unit
          }
        }
      }
    }

    private suspend fun announceCompleted(itemId: String) {
      when (val title = titleOf(itemId)) {
        null -> announcements.announce(R.string.announcement_download_completed_generic)
        else -> announcements.announce(R.string.announcement_download_completed, title)
      }
    }

    private suspend fun announceFailed(itemId: String) {
      when (val title = titleOf(itemId)) {
        null -> announcements.announce(R.string.announcement_download_failed_generic)
        else -> announcements.announce(R.string.announcement_download_failed, title)
      }
    }

    private suspend fun titleOf(itemId: String): String? = runCatching { localCacheRepository.fetchBook(itemId)?.title }.getOrNull()
  }

internal enum class DownloadOutcome {
  COMPLETED,
  FAILED,
}

/** The outcome worth announcing when an item's download status goes from [previous] to [current]. */
internal fun downloadOutcome(
  previous: CacheStatus?,
  current: CacheStatus,
): DownloadOutcome? =
  when {
    current == previous -> null
    current == CacheStatus.Completed -> DownloadOutcome.COMPLETED
    current == CacheStatus.Error -> DownloadOutcome.FAILED
    else -> null
  }
