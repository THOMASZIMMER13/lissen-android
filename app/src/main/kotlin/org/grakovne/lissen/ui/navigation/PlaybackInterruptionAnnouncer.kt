package org.grakovne.lissen.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import org.grakovne.lissen.R
import org.grakovne.lissen.playback.PlaybackInterruption
import org.grakovne.lissen.playback.interruptionToAnnounce
import org.grakovne.lissen.viewmodel.PlayerViewModel

/**
 * Speaks playback interruptions from any screen: the first retry after a playback error, the
 * failure once retries are exhausted, and the recovery. Composed once, above the navigation
 * graph, so the listener hears it whichever tab or screen is shown.
 */
@Composable
fun PlaybackInterruptionAnnouncer(playerViewModel: PlayerViewModel = hiltViewModel()) {
  val interruption by playerViewModel.playbackInterruption.collectAsState()
  val view = LocalView.current

  val retryingMessage = stringResource(R.string.a11y_playback_interrupted_retrying)
  val failedMessage = stringResource(R.string.a11y_playback_interrupted_failed)
  val resumedMessage = stringResource(R.string.a11y_playback_resumed)

  var previous by remember { mutableStateOf(PlaybackInterruption.NONE) }

  LaunchedEffect(interruption) {
    val message =
      when (interruptionToAnnounce(previous, interruption)) {
        PlaybackInterruption.RETRYING -> retryingMessage
        PlaybackInterruption.FAILED -> failedMessage
        PlaybackInterruption.RECOVERED -> resumedMessage
        PlaybackInterruption.NONE, null -> null
      }

    previous = interruption

    message?.let {
      @Suppress("DEPRECATION")
      view.announceForAccessibility(it)
    }
  }
}
