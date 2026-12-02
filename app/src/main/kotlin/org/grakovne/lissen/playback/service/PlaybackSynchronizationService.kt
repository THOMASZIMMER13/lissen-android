package org.grakovne.lissen.playback.service

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.PlaybackProgress
import org.grakovne.lissen.domain.PlaybackSession
import org.grakovne.lissen.domain.PlaybackSessionSource
import org.grakovne.lissen.persistence.preferences.SessionPreferences
import org.grakovne.lissen.playback.service.PlaybackService.Companion.CHAPTER_START_MS
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackSynchronizationService
  @Inject
  constructor(
    private val exoPlayer: ExoPlayer,
    private val mediaChannel: LissenMediaProvider,
    private val sharedPreferences: SessionPreferences,
    private val announcements: AnnouncementBus,
  ) {
    // "session expired" is said once per streak of refused sessions, not at every sync attempt
    @Volatile
    private var sessionExpiredAnnounced = false

    // written from the main thread and from the media session's and the sync's own dispatchers
    @Volatile
    private var currentItem: DetailedItem? = null

    @Volatile
    private var currentChapterIndex: Int? = null

    @Volatile
    private var playbackSession: PlaybackSession? = null

    // played or moved by the user since the book was prepared
    @Volatile
    private var engaged = false
    private var listeningMark = ListeningMark(playingSince = null, unsyncedMs = 0)
    private val serviceScope = MainScope()
    private var syncJob: Job? = null
    private val syncRunner = CoalescingRunner<SyncSnapshot>()

    init {
      exoPlayer.addListener(
        object : Player.Listener {
          override fun onEvents(
            player: Player,
            events: Player.Events,
          ) {
            if (syncEvents.any(events::contains)) {
              handleSyncEvent()
            }
          }

          override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
          ) {
            // the user moved the position: from now on it is reported (a queue swap and the
            // prepare seek, done before the synchronization restarts, do not count)
            if (reason != Player.DISCONTINUITY_REASON_SEEK) return
            engaged = true
            // a seek while buffering raises no other event
            handleSyncEvent()
          }
        },
      )
    }

    fun startPlaybackSynchronization(item: DetailedItem) {
      Timber.d("Starting playback synchronization for ${item.id}")
      serviceScope.coroutineContext.cancelChildren()
      syncJob = null
      currentItem = item
      // a book just prepared reports nothing until it is played or its position moved
      engaged = false
      listeningMark = listeningMark.copy(playingSince = null)
    }

    fun cancelSynchronization() {
      Timber.d("Cancelling playback synchronization for ${currentItem?.id}")
      serviceScope.coroutineContext.cancelChildren()
      syncJob = null
      listeningMark = listeningMark.copy(playingSince = null)
    }

    private fun handleSyncEvent() {
      serviceScope.launch { runSync() }

      if (syncJob?.isActive == true) return

      syncJob =
        serviceScope
          .launch {
            while (
              isActive &&
              exoPlayer.playWhenReady &&
              exoPlayer.playbackState != Player.STATE_ENDED
            ) {
              delay(chooseSyncInterval(exoPlayer.duration, exoPlayer.currentPosition))

              runSync()
            }
          }.also { job ->
            job.invokeOnCompletion { syncJob = null }
          }
    }

    private suspend fun runSync() {
      val overallProgress = getProgress(exoPlayer) ?: return
      val currentItem = currentItem ?: return

      Timber.d("Trying to sync $overallProgress for ${currentItem.id}")

      // asked to play: the position is the user's from now on
      if (exoPlayer.playWhenReady) engaged = true

      if (overallProgress.currentTotalTime == 0.0) {
        Timber.d("Skipping sync for ${currentItem.id} due to playing doesn't started ")
        return
      }

      // only opened, not played nor moved: the prepared position (the server's, maybe another
      // device's, sent back truncated to ms) must not be reported, it would overwrite progress
      // and drop the finished mark (upstream GrakovNe/lissen-android#558)
      if (shouldReportPosition(engaged).not()) {
        Timber.d("Skipping sync for ${currentItem.id}: opened, not played nor moved yet")
        return
      }

      listeningMark = accumulateListening(listeningMark, exoPlayer.isPlaying, SystemClock.elapsedRealtime())

      val snapshot =
        SyncSnapshot(
          progress = overallProgress,
          timeListened = listeningMark.unsyncedMs / 1000.0,
        )

      withContext(Dispatchers.IO) {
        syncRunner.submit(snapshot) { value ->
          try {
            performSync(currentItem, value)
          } catch (e: Exception) {
            Timber.e(e, "Error during sync")
          }
        }
      }
    }

    private suspend fun performSync(
      currentItem: DetailedItem,
      snapshot: SyncSnapshot,
    ) {
      val currentIndex = calculateChapterIndex(currentItem, snapshot.progress.currentTotalTime)
      val chapterChanged = currentIndex != currentChapterIndex

      if (shouldReopenSession(playbackSession, currentItem, chapterChanged)) {
        openPlaybackSession(snapshot.progress)
      }
      currentChapterIndex = currentIndex

      when (val session = playbackSession) {
        // no session could be opened (expired session, server error): the position is still
        // kept locally, pending, and the queue sends it once the server accepts it again
        null -> {
          mediaChannel.saveLocalProgress(currentItem, snapshot.progress)
        }

        else -> {
          requestSync(
            item = currentItem,
            session = session,
            snapshot = snapshot,
          )
        }
      }
    }

    private suspend fun requestSync(
      item: DetailedItem,
      session: PlaybackSession,
      snapshot: SyncSnapshot,
    ): Unit? =
      mediaChannel
        .syncProgress(
          sessionId = session.sessionId,
          detailedItem = item,
          progress = snapshot.progress,
          timeListened = snapshot.timeListened,
        ).foldAsync(
          onSuccess = {
            withContext(serviceScope.coroutineContext) {
              val sentMs = (snapshot.timeListened * 1000).toLong()
              listeningMark = listeningMark.copy(unsyncedMs = listeningMark.unsyncedMs - sentMs)
            }
          },
          onFailure = {
            when (it.code) {
              OperationError.NotFoundError -> openPlaybackSession(snapshot.progress)
              else -> Unit
            }
          },
        )

    private suspend fun openPlaybackSession(overallProgress: PlaybackProgress) =
      currentItem
        ?.let { item ->
          Timber.d("Opening new playback session for ${item.id} at position=${overallProgress.currentTotalTime.toInt()}s")
          val chapterIndex = calculateChapterIndex(item, overallProgress.currentTotalTime)
          mediaChannel
            .startPlayback(
              itemId = item.id,
              deviceId = sharedPreferences.getDeviceId(),
              supportedMimeTypes = MimeTypeProvider.getSupportedMimeTypes(),
              chapterId = item.chapters[chapterIndex].id,
              libraryType = item.libraryType,
            ).fold(
              onSuccess = {
                playbackSession = it
                sessionExpiredAnnounced = false
              },
              // only a network failure becomes a local session; anything else lands here
              onFailure = { error ->
                Timber.w("Unable to open a playback session for ${item.id}: ${error.code}")
                // never keep syncing into the previous item's session
                playbackSession = null

                if (error.code == OperationError.Unauthorized && sessionExpiredAnnounced.not()) {
                  sessionExpiredAnnounced = true
                  announcements.announce(R.string.announcement_session_expired)
                }
              },
            )
        }

    private fun getProgress(exoPlayer: ExoPlayer): PlaybackProgress? =
      exoPlayer.currentMediaItem
        ?.mediaMetadata
        ?.extras
        ?.getLong(CHAPTER_START_MS, -1)
        ?.takeIf { it >= 0 }
        ?.let { currentChapterOffsetMs ->
          PlaybackProgress(
            currentTotalTime = (currentChapterOffsetMs + exoPlayer.currentPosition) / 1000.0,
            currentChapterTime = exoPlayer.currentPosition / 1000.0,
          )
        }

    companion object {
      private val syncEvents =
        listOf(
          Player.EVENT_MEDIA_ITEM_TRANSITION,
          Player.EVENT_PLAYBACK_STATE_CHANGED,
          Player.EVENT_IS_PLAYING_CHANGED,
        )
    }
  }

private data class SyncSnapshot(
  val progress: PlaybackProgress,
  val timeListened: Double,
)

/**
 * Whether the next sync needs a new Audiobookshelf listening session: none yet, another item, a
 * local stand-in session (to move to a real one as soon as the server answers), or a new episode
 * of a podcast, each episode having its own session. A book keeps one session from chapter to
 * chapter (the server ignores the chapter when it opens a book session); an item of unknown type
 * keeps the per-chapter behaviour, the safe side for a podcast.
 */
internal fun shouldReopenSession(
  session: PlaybackSession?,
  item: DetailedItem,
  chapterChanged: Boolean,
): Boolean =
  when {
    session == null -> true
    session.itemId != item.id -> true
    session.sessionSource == PlaybackSessionSource.LOCAL -> true
    chapterChanged -> item.libraryType != LibraryType.LIBRARY
    else -> false
  }

internal const val SYNC_INTERVAL_LONG = 45_000L
internal const val SYNC_INTERVAL_SHORT = 5_000L

private const val SHORT_SYNC_WINDOW_MS = 90_000L

internal fun chooseSyncInterval(
  durationMs: Long,
  positionMs: Long,
): Long {
  val nearStart = positionMs < SHORT_SYNC_WINDOW_MS
  val nearEnd = durationMs != C.TIME_UNSET && durationMs - positionMs < SHORT_SYNC_WINDOW_MS

  return when (nearStart || nearEnd) {
    true -> SYNC_INTERVAL_SHORT
    false -> SYNC_INTERVAL_LONG
  }
}

/**
 * Whether the position may be reported to the server: only once the user played the book or
 * moved its position since it was prepared. A book only opened keeps the server's position,
 * which reporting back (truncated to the millisecond) would overwrite, maybe with another
 * device's, and whose "finished" mark it would drop (upstream GrakovNe/lissen-android#558).
 */
internal fun shouldReportPosition(engaged: Boolean): Boolean = engaged
