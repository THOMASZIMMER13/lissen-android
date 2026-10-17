package org.grakovne.lissen.ui.navigation

import android.os.SystemClock
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import org.grakovne.lissen.common.announcement.AnnouncementBus

/**
 * Shows every announcement of [bus] in the root Snackbar. showSnackbar suspends until the
 * previous message is dismissed, so messages queue instead of cutting each other off; the
 * Material 3 Snackbar is a polite live region (TalkBack reads it after the current utterance)
 * and its timeout is lengthened when accessibility services are on. The same text repeated
 * within a short window (e.g. a double tap) is spoken once.
 */
@Composable
fun AnnouncementHost(
  bus: AnnouncementBus,
  snackbarHostState: SnackbarHostState,
) {
  val context = LocalContext.current

  LaunchedEffect(bus) {
    var lastText: String? = null
    var lastShownAt = 0L

    bus.announcements.collect { announcement ->
      val text = context.getString(announcement.messageRes, *announcement.args.toTypedArray())
      val now = SystemClock.elapsedRealtime()

      if (text == lastText && now - lastShownAt < DUPLICATE_WINDOW_MS) {
        return@collect
      }

      lastText = text
      lastShownAt = now
      snackbarHostState.showSnackbar(message = text, duration = SnackbarDuration.Short)
      lastShownAt = SystemClock.elapsedRealtime()
    }
  }
}

private const val DUPLICATE_WINDOW_MS = 3_000L
