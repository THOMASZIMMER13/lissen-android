package org.grakovne.lissen.playback.service

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.grakovne.lissen.domain.CurrentEpisodeTimerOption
import org.grakovne.lissen.domain.TimerOption
import org.grakovne.lissen.playback.PlaybackEvent
import org.grakovne.lissen.playback.PlaybackEventBus
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackTimer
  @Inject
  constructor(
    private val playbackEventBus: PlaybackEventBus,
    private val exoPlayer: ExoPlayer,
  ) {
    private var option: TimerOption? = null
    private var timer: SuspendableCountDownTimer? = null

    // a chapter-end timer expires when the player actually stops at the end of the chapter, not
    // when the countdown (thrown off by buffering while streaming) reaches zero
    private var waitingForChapterEnd = false

    private val playerListener =
      object : Player.Listener {
        override fun onPlayWhenReadyChanged(
          playWhenReady: Boolean,
          reason: Int,
        ) {
          if (shouldExpireAtChapterEnd(waitingForChapterEnd, playWhenReady, reason)) {
            Timber.d("Chapter ended with a chapter-end timer, expiring")
            expire()
          }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
          val currentTimer = timer ?: return

          if (option == CurrentEpisodeTimerOption) {
            when (isPlaying) {
              true -> {
                timer = currentTimer.resume()
              }

              false -> {
                currentTimer.pause()
                playbackEventBus.emit(PlaybackEvent.TimerPaused)
              }
            }
          }
        }
      }

    @OptIn(UnstableApi::class)
    fun startTimer(
      delayInSeconds: Double,
      option: TimerOption,
    ) {
      Timber.d("Starting timer: ${delayInSeconds.toInt()}s, option=$option")
      stopTimer()

      val totalMillis = (delayInSeconds * 1000).toLong()
      if (totalMillis <= 0L) return

      broadcastRemaining(delayInSeconds.toLong())

      timer =
        SuspendableCountDownTimer(
          totalMillis = totalMillis,
          intervalMillis = 500L,
          onTickSeconds = { seconds -> broadcastRemaining(seconds) },
          onFinished = {
            when (option) {
              // the countdown only drives the display and the fade; the player pauses itself
              // at the chapter's actual end, which then expires the timer
              CurrentEpisodeTimerOption -> Timber.d("Chapter-end countdown over, waiting for the chapter to end")

              else -> expire()
            }
          },
        ).also { it.start() }

      exoPlayer.removeListener(playerListener)
      exoPlayer.addListener(playerListener)

      this.option = option
      waitingForChapterEnd = option == CurrentEpisodeTimerOption
      // Media3 pauses exactly at the end of the current item: one chapter (or episode) per item
      exoPlayer.pauseAtEndOfMediaItems = waitingForChapterEnd

      if (exoPlayer.isPlaying.not() && option == CurrentEpisodeTimerOption) {
        timer?.pause()
      }
    }

    private fun broadcastRemaining(seconds: Long) {
      playbackEventBus.emit(PlaybackEvent.TimerTick(seconds))
    }

    private fun expire() {
      Timber.d("Timer expired, broadcasting")
      // An expiry is not a cancellation: drop the timer first so stopTimer() below
      // does not emit TimerCancelled and make the fade revert the volume at the pause.
      timer?.cancel()
      timer = null
      playbackEventBus.emit(PlaybackEvent.TimerExpired)
      stopTimer()
    }

    @OptIn(UnstableApi::class)
    fun stopTimer() {
      Timber.d("Stopping timer")
      timer?.let { playbackEventBus.emit(PlaybackEvent.TimerCancelled) }
      timer?.cancel()
      timer = null

      waitingForChapterEnd = false
      exoPlayer.pauseAtEndOfMediaItems = false
      exoPlayer.removeListener(playerListener)
    }
  }

/**
 * Whether a pause reported by the player is the end of the chapter a chapter-end timer waits
 * for: the player stopped by itself at the end of the current item, not a pause by the listener.
 */
internal fun shouldExpireAtChapterEnd(
  waitingForChapterEnd: Boolean,
  playWhenReady: Boolean,
  reason: Int,
): Boolean = waitingForChapterEnd && !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
