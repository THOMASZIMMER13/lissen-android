package org.grakovne.lissen.content.cache.persistent

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import org.grakovne.lissen.R
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.AllItemsDownloadOption
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.domain.ContentCachingTask
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.DownloadOption
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.NumberItemDownloadOption
import org.grakovne.lissen.persistence.preferences.DownloadPreferences
import timber.log.Timber
import java.io.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single way to start a download, from the player's download sheet as from the quick
 * "Download" action of Home and Library: hands the task to the caching service and says the
 * outcome once ("download started", or an Error state the DownloadAnnouncer speaks).
 */
@Singleton
class DownloadStarter
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val mediaProvider: LissenMediaProvider,
    private val downloadPreferences: DownloadPreferences,
    private val cacheProgress: ContentCachingProgress,
    private val announcements: AnnouncementBus,
  ) {
    /** Starts downloading [item] with [option] from [position]; returns whether the service took it. */
    suspend fun start(
      item: DetailedItem,
      position: Double,
      option: DownloadOption,
      // false for a group (a whole series or author): the group says its count once instead
      announce: Boolean = true,
    ): Boolean {
      val task =
        ContentCachingTask(
          itemId = item.id,
          options = option,
          currentPosition = position,
          libraryType = item.libraryType,
        )

      val intent =
        Intent(context, ContentCachingService::class.java).apply {
          action = ContentCachingService.CACHE_ITEM_ACTION
          putExtra(ContentCachingService.CACHING_TASK_EXTRA, task as Serializable)
        }

      val started = ContentCachingService.requestStart(context, intent)

      when (started) {
        true -> {
          if (announce) announcements.announce(R.string.announcement_download_started, item.title)
        }

        // the download screens show the failure, and the DownloadAnnouncer speaks it once
        false -> {
          Timber.w("Download of ${item.id} not started: the download service could not start")
          cacheProgress.emit(item.id, CacheState(CacheStatus.Error))
        }
      }

      return started
    }

    /** The quick "Download" action of a row: the item is fetched, then downloaded per [quickDownloadPlan]. */
    suspend fun quickDownload(
      itemId: String,
      announce: Boolean = true,
    ): Boolean =
      mediaProvider
        .fetchBook(itemId)
        .foldAsync(
          onSuccess = { item ->
            val plan = quickDownloadPlan(item, downloadPreferences.getDownloadChaptersCount())
            start(item, plan.position, plan.option, announce)
          },
          onFailure = { error ->
            Timber.w("Download of $itemId not started: its details are unavailable (${error.code})")
            if (announce) announcements.announce(R.string.announcement_download_start_failed)
            false
          },
        )
  }

/** What the quick "Download" action fetches, and from which position. */
data class DownloadPlan(
  val option: DownloadOption,
  val position: Double,
)

/**
 * A book is downloaded whole, from the start (one may want to listen again). A podcast gets the
 * next [chaptersCount] episodes from where the listener is, the same count as the player's
 * download sheet, rather than every episode of the show. An item of unknown type counts as a book.
 */
internal fun quickDownloadPlan(
  item: DetailedItem,
  chaptersCount: Int,
): DownloadPlan =
  when (item.libraryType) {
    LibraryType.PODCAST -> {
      DownloadPlan(
        option = NumberItemDownloadOption(chaptersCount.coerceAtLeast(1)),
        position = item.progress?.currentTime ?: 0.0,
      )
    }

    else -> {
      DownloadPlan(option = AllItemsDownloadOption, position = 0.0)
    }
  }
