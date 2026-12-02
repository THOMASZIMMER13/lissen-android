package org.grakovne.lissen.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import org.grakovne.lissen.common.RunningComponent
import org.grakovne.lissen.persistence.preferences.PlaybackPreferences
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where a pause sends playback back to: [seconds] earlier, never before the start of the
 * chapter (each chapter is its own player item, so 0 is its start); null when there is nothing
 * to do (off, or already at the start).
 */
internal fun rewindTarget(
  positionMs: Long,
  seconds: Int,
): Long? {
  if (seconds <= 0) return null
  val target = (positionMs - seconds * MILLIS_PER_SECOND).coerceAtLeast(0L)
  // a seek to the same place is still a seek for every other listener
  return target.takeIf { it < positionMs }
}

private const val MILLIS_PER_SECOND = 1000L

/**
 * "Rewind on pause" (upstream GrakovNe/lissen-android#551, without its auto-skip): when
 * playback is paused, it goes back a few seconds, so it continues with what was said last. Any
 * pause counts (the user, unplugged headphones, an audio focus lost for good, a duration sleep
 * timer); not a seek or a stall, not the end of a chapter reached by a "end of chapter" sleep
 * timer (paused at the end of the item: replaying it would undo the timer), not the end of the
 * book. Off by default.
 */
@Singleton
@OptIn(UnstableApi::class)
class RewindOnPauseService
  @Inject
  constructor(
    private val player: ExoPlayer,
    private val preferences: PlaybackPreferences,
  ) : RunningComponent {
    // audio has played since the last jump or pause: without it a pause has nothing to repeat, and
    // onPlayWhenReadyChanged fires again when only the reason of the pause changes
    private var played = false

    private val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
          if (isPlaying) played = true
        }

        override fun onPositionDiscontinuity(
          oldPosition: Player.PositionInfo,
          newPosition: Player.PositionInfo,
          reason: Int,
        ) {
          // the audio runs on through a chapter that follows on its own and a gap in the source
          if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION && reason != Player.DISCONTINUITY_REASON_INTERNAL) {
            played = false
          }
        }

        override fun onPlayWhenReadyChanged(
          playWhenReady: Boolean,
          reason: Int,
        ) {
          if (playWhenReady.not()) rewind(reason)
        }
      }

    override fun onCreate() {
      player.addListener(listener)
    }

    private fun rewind(reason: Int) {
      if (played.not()) return
      played = false

      if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
      if (player.playbackState == Player.STATE_ENDED || player.playbackState == Player.STATE_IDLE) return

      val position = player.currentPosition
      val target = rewindTarget(position, preferences.getRewindOnPauseSeconds()) ?: return

      Timber.d("Rewind on pause: chapter=${player.currentMediaItemIndex}, fromMs=$position, toMs=$target")
      player.seekTo(target)
    }
  }

@Module
@InstallIn(SingletonComponent::class)
interface RewindOnPauseModule {
  @Binds
  @IntoSet
  fun bindRewindOnPauseService(service: RewindOnPauseService): RunningComponent
}
