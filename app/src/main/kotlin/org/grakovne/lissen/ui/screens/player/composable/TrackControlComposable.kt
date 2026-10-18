package org.grakovne.lissen.ui.screens.player.composable

import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PauseCircleFilled
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.grakovne.lissen.R
import org.grakovne.lissen.common.withHaptic
import org.grakovne.lissen.ui.extensions.formatTime
import org.grakovne.lissen.ui.extensions.spokenDuration
import org.grakovne.lissen.ui.screens.player.composable.common.provideForwardIcon
import org.grakovne.lissen.ui.screens.player.composable.common.provideReplayIcon
import org.grakovne.lissen.viewmodel.PlayerViewModel
import org.grakovne.lissen.viewmodel.SettingsViewModel

@Composable
fun TrackControlComposable(
  viewModel: PlayerViewModel,
  settingsViewModel: SettingsViewModel,
  modifier: Modifier = Modifier,
) {
  val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
  val currentTrackIndex by viewModel.currentChapterIndex.collectAsStateWithLifecycle()
  val currentTrackPosition by viewModel.currentChapterPosition.collectAsStateWithLifecycle()
  val currentTrackDuration by viewModel.currentChapterDuration.collectAsStateWithLifecycle()

  val seekTime by settingsViewModel.seekTime.collectAsStateWithLifecycle()

  val book by viewModel.book.collectAsStateWithLifecycle()
  val chapters = book?.chapters ?: emptyList()

  val view: View = LocalView.current

  var sliderPosition by remember { mutableDoubleStateOf(0.0) }
  var isDragging by remember { mutableStateOf(false) }

  LaunchedEffect(currentTrackPosition, currentTrackIndex, currentTrackDuration) {
    if (!isDragging) {
      sliderPosition = safeSliderPosition(currentTrackPosition, currentTrackDuration)
    }
  }

  Column(
    modifier =
      modifier
        .testTag("trackControls")
        .fillMaxWidth()
        .padding(horizontal = 12.dp),
  ) {
    val positionLabel = stringResource(R.string.a11y_playback_position)
    // Spoken to the minute: the position ticks every 500 ms, and a state that changed that often
    // would be re-announced continuously while TalkBack focus rests on the slider.
    val spokenPosition =
      stringResource(
        R.string.a11y_position_of,
        spokenDuration(wholeMinutes(sliderPosition)),
        spokenDuration(currentTrackDuration.toInt()),
      )
    val sliderDuration = safeSliderDuration(currentTrackDuration)

    // TalkBack announces every change of a focused slider's value, not only of its spoken state:
    // the value it sees is therefore the position to the minute too, so it changes once a minute
    // instead of at every 500 ms tick.
    val a11yPosition = wholeMinutes(sliderPosition).toFloat().coerceIn(0f, sliderDuration)

    // The Box replaces the slider's own semantics: TalkBack's adjust gesture (swipe up / down)
    // moves by the app's seek step instead of the default 5% of the chapter, and the spoken state
    // is the rounded position. Dragging with a finger is unaffected.
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .clearAndSetSemantics {
            contentDescription = positionLabel
            stateDescription = spokenPosition
            progressBarRangeInfo =
              ProgressBarRangeInfo(
                current = a11yPosition,
                range = 0f..sliderDuration,
                steps = seekSteps(currentTrackDuration, seekTime.forward),
              )
            // TalkBack asks for (rounded value ± one step): the step is applied to the real
            // position, so a swipe moves exactly 30 s and never snaps back to the minute.
            setProgress { requested ->
              val position = a11ySeekTarget(sliderPosition, a11yPosition, requested, sliderDuration)
              sliderPosition = position
              viewModel.seekTo(position)
              true
            }
          },
    ) {
      Slider(
        value = sliderPosition.toFloat(),
        onValueChange = { newPosition ->
          isDragging = true
          sliderPosition = newPosition.toDouble()
        },
        onValueChangeFinished = {
          isDragging = false
          viewModel.seekTo(sliderPosition)
        },
        valueRange = 0f..sliderDuration,
        colors =
          SliderDefaults.colors(
            thumbColor = colorScheme.primary,
            activeTrackColor = colorScheme.primary,
          ),
        modifier = Modifier.fillMaxWidth(),
      )
    }

    Box(
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .offset(y = (-4).dp)
              .padding(horizontal = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = sliderPosition.toInt().formatTime(true),
            style = typography.bodySmall,
            color = colorScheme.onBackground.copy(alpha = 0.6f),
            modifier = Modifier.clearAndSetSemantics {},
          )
          Text(
            text =
              maxOf(0.0, currentTrackDuration - sliderPosition)
                .toInt()
                .formatTime(true),
            style = typography.bodySmall,
            color = colorScheme.onBackground.copy(alpha = 0.6f),
            modifier = Modifier.clearAndSetSemantics {},
          )
        }
      }

      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .align(Alignment.BottomCenter),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = {
            withHaptic(view) { viewModel.previousTrack() }
          },
          enabled = true,
        ) {
          Icon(
            imageVector = Icons.Rounded.SkipPrevious,
            contentDescription = stringResource(R.string.a11y_previous_track),
            tint = colorScheme.onBackground,
            modifier = Modifier.size(36.dp),
          )
        }

        IconButton(
          onClick = { withHaptic(view) { viewModel.rewind() } },
        ) {
          Icon(
            imageVector = provideReplayIcon(seekTime),
            contentDescription = stringResource(R.string.a11y_rewind_seconds, seekTime.rewind),
            tint = colorScheme.onBackground,
            modifier = Modifier.size(48.dp),
          )
        }

        IconButton(
          onClick = { withHaptic(view) { viewModel.togglePlayPause() } },
          modifier = Modifier.size(72.dp),
        ) {
          Icon(
            imageVector = if (isPlaying) Icons.Rounded.PauseCircleFilled else Icons.Rounded.PlayCircleFilled,
            contentDescription = if (isPlaying) stringResource(R.string.a11y_pause) else stringResource(R.string.a11y_play),
            tint = colorScheme.primary,
            modifier = Modifier.fillMaxSize(),
          )
        }

        IconButton(
          onClick = { withHaptic(view) { viewModel.forward() } },
        ) {
          Icon(
            imageVector = provideForwardIcon(seekTime),
            contentDescription = stringResource(R.string.a11y_fast_forward_seconds, seekTime.forward),
            tint = colorScheme.onBackground,
            modifier = Modifier.size(48.dp),
          )
        }

        IconButton(
          onClick = {
            if (currentTrackIndex < chapters.size - 1) {
              withHaptic(view) { viewModel.nextTrack() }
            }
          },
          enabled = currentTrackIndex < chapters.size - 1,
        ) {
          Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = stringResource(R.string.a11y_next_track),
            tint =
              if (currentTrackIndex < chapters.size - 1) {
                colorScheme.onBackground
              } else {
                colorScheme.onBackground.copy(
                  alpha = 0.3f,
                )
              },
            modifier = Modifier.size(36.dp),
          )
        }
      }
    }
  }
}

/**
 * Corrupted chapter metadata can report a negative or non-finite duration, which made
 * the slider build an empty range and crash on value coercion. A slider range must
 * always start at zero and end at a non-negative value.
 */
internal fun safeSliderDuration(duration: Double): Float = if (duration.isFinite() && duration > 0) duration.toFloat() else 0f

/**
 * Steps of the position slider for TalkBack's adjust gesture, so one swipe moves by [stepSeconds]
 * (the app's seek setting) rather than the default 5% of the chapter. Compose moves by
 * range / (steps + 1); a chapter shorter than two steps keeps the continuous default.
 */
internal fun seekSteps(
  durationSeconds: Double,
  stepSeconds: Int,
): Int {
  if (!durationSeconds.isFinite() || durationSeconds <= 0 || stepSeconds <= 0) return 0

  return ((durationSeconds / stepSeconds).toInt() - 1).coerceAtLeast(0)
}

/**
 * Where TalkBack's adjust gesture lands. TalkBack only knows the value exposed to it
 * ([exposedPosition], rounded to the minute) and asks for that value plus or minus one step
 * ([requested]); the difference is the step, applied to the real position, clamped to the
 * chapter.
 */
internal fun a11ySeekTarget(
  realPosition: Double,
  exposedPosition: Float,
  requested: Float,
  duration: Float,
): Double = (realPosition + (requested - exposedPosition)).coerceIn(0.0, duration.toDouble().coerceAtLeast(0.0))

/** The position rounded down to the minute, in seconds, for the spoken slider state. */
internal fun wholeMinutes(positionSeconds: Double): Int {
  if (!positionSeconds.isFinite() || positionSeconds <= 0) return 0

  return (positionSeconds.toInt() / 60) * 60
}

internal fun safeSliderPosition(
  position: Double,
  duration: Double,
): Double {
  if (!position.isFinite()) return 0.0

  return position.coerceIn(0.0, safeSliderDuration(duration).toDouble())
}
