package org.grakovne.lissen.ui.screens.settings.composable

import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.grakovne.lissen.R
import org.grakovne.lissen.common.withHaptic
import org.grakovne.lissen.ui.components.LissenModalBottomSheet
import org.grakovne.lissen.viewmodel.SettingsViewModel

/**
 * Lets the user pick the default playback speed applied when a book starts. The value is stored
 * in [org.grakovne.lissen.persistence.preferences.PlaybackPreferences] and already consumed by
 * the player, so this only exposes it in the UI.
 */
@Composable
fun PlaybackSpeedSettingsComposable(viewModel: SettingsViewModel) {
  var expanded by remember { mutableStateOf(false) }
  val preferredSpeed by viewModel.preferredPlaybackSpeed.collectAsStateWithLifecycle()

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .settingsItem(onClickLabel = stringResource(R.string.a11y_action_change)) { expanded = true }
        .padding(horizontal = 24.dp, vertical = 12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.playback_default_speed_title),
        style = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(bottom = 4.dp),
      )
      Text(
        text = formatSpeed(preferredSpeed),
        style = typography.bodyMedium,
        color = colorScheme.onSurfaceVariant,
      )
    }
  }

  if (expanded) {
    PlaybackSpeedBottomSheet(
      current = preferredSpeed,
      onDismissRequest = { expanded = false },
      onUpdate = { viewModel.preferPlaybackSpeed(it) },
    )
  }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PlaybackSpeedBottomSheet(
  current: Float,
  onDismissRequest: () -> Unit,
  onUpdate: (Float) -> Unit,
) {
  val view: View = LocalView.current
  var selected by remember { mutableFloatStateOf(current) }

  LissenModalBottomSheet(
    containerColor = colorScheme.background,
    onDismissRequest = onDismissRequest,
    content = {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = stringResource(R.string.playback_default_speed_title),
          style = typography.bodyLarge,
          modifier = Modifier.padding(bottom = 16.dp),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          playbackSpeedPresets.forEach { preset ->
            FilledTonalButton(
              onClick = {
                withHaptic(view) {
                  selected = preset
                  onUpdate(preset)
                }
              },
              modifier = Modifier.size(56.dp),
              shape = CircleShape,
              colors =
                ButtonDefaults.filledTonalButtonColors(
                  containerColor =
                    if (selected == preset) colorScheme.primary else colorScheme.surfaceContainer,
                  contentColor =
                    if (selected == preset) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                ),
              contentPadding = PaddingValues(0.dp),
            ) {
              Text(
                text = formatSpeed(preset),
                style =
                  if (selected == preset) {
                    typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                  } else {
                    typography.labelMedium
                  },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    },
  )
}

private fun formatSpeed(value: Float): String = if (value % 1f == 0f) "${value.toInt()}×" else "$value×"

private val playbackSpeedPresets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
