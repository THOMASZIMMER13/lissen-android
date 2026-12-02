package org.grakovne.lissen.content.cache.persistent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import dagger.hilt.android.qualifiers.ApplicationContext
import org.grakovne.lissen.R
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.ui.activity.AppActivity
import org.grakovne.lissen.ui.navigation.SHOW_DOWNLOADS
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class ContentCachingNotificationService
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
  ) {
    private val service = context.getSystemService(NotificationManager::class.java)

    // created once, on first use, instead of at every progress update
    private val channelId: String by lazy { createNotificationChannel() }

    fun cancel() = service.cancel(NOTIFICATION_ID)

    fun updateCachingNotification(items: List<Pair<DetailedItem, CacheState>>): Notification {
      val cachingItems =
        items
          .filter { (_, state) -> listOf(CacheStatus.Caching, CacheStatus.Completed).contains(state.status) }

      val itemProgress =
        cachingItems.sumOf { (_, state) ->
          when (state.status) {
            CacheStatus.Caching -> state.progress
            CacheStatus.Completed -> 1.0
            else -> 0.0
          }
        }

      return Notification
        .Builder(context, channelId)
        .setContentText(items.provideCachingTitles())
        .setContentTitle(context.getString(R.string.notification_content_caching_title))
        .setSmallIcon(R.drawable.ic_downloading)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openDownloadsIntent())
        .addAction(cancelAllAction())
        .setProgress(
          cachingItems.size * 100,
          (itemProgress * 100).roundToInt(),
          cachingItems.isEmpty(),
        ).build()
        .also { service.notify(NOTIFICATION_ID, it) }
    }

    fun updateErrorNotification(): Notification =
      Notification
        .Builder(context, channelId)
        .setContentTitle(context.getString(R.string.notification_content_caching_error_title))
        .setContentText(context.getString(R.string.notification_content_caching_error_description))
        .setSmallIcon(R.drawable.ic_downloading)
        .setContentIntent(openDownloadsIntent())
        .setAutoCancel(true)
        .build()
        .also { service.notify(NOTIFICATION_ID, it) }

    /** A short final notice, replacing the progress one: one title, or how many items finished. */
    fun updateCompletedNotification(titles: List<String>): Notification =
      Notification
        .Builder(context, channelId)
        .setContentTitle(
          when (titles.size) {
            1 -> context.getString(R.string.notification_download_completed, titles.first())
            else -> context.resources.getQuantityString(R.plurals.notification_downloads_completed, titles.size, titles.size)
          },
        ).setSmallIcon(R.drawable.ic_downloading)
        .setContentIntent(openDownloadsIntent())
        .setAutoCancel(true)
        .build()
        .also { service.notify(NOTIFICATION_ID, it) }

    /** Opens the Downloads tab, reusing the running activity (and its playback) if there is one. */
    private fun openDownloadsIntent(): PendingIntent =
      PendingIntent.getActivity(
        context,
        REQUEST_OPEN_DOWNLOADS,
        Intent(context, AppActivity::class.java).apply {
          action = SHOW_DOWNLOADS
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    private fun cancelAllAction(): Notification.Action =
      Notification.Action
        .Builder(
          Icon.createWithResource(context, R.drawable.ic_downloading),
          context.getString(R.string.notification_action_cancel),
          PendingIntent.getService(
            context,
            REQUEST_CANCEL_ALL,
            Intent(context, ContentCachingService::class.java).apply {
              action = ContentCachingService.CANCEL_ALL_ACTION
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
          ),
        ).build()

    private fun createNotificationChannel(): String {
      val channelId = "caching_channel"

      val channel =
        NotificationChannel(
          channelId,
          context.getString(R.string.notification_content_caching_channel),
          NotificationManager.IMPORTANCE_LOW,
        )

      service.createNotificationChannel(channel)
      return channelId
    }

    companion object {
      private fun List<Pair<DetailedItem, CacheState>>.provideCachingTitles() =
        this
          .filter { (_, state) -> CacheStatus.Caching == state.status }
          .joinToString(", ") { (key, _) -> key.title }

      const val NOTIFICATION_ID = 2042025

      private const val REQUEST_OPEN_DOWNLOADS = 1
      private const val REQUEST_CANCEL_ALL = 2
    }
  }
