package org.grakovne.lissen.ui.screens.settings.advanced

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.grakovne.lissen.R
import org.grakovne.lissen.persistence.preferences.PlaybackPreferences
import org.grakovne.lissen.ui.screens.settings.composable.CommonSettingsItem
import org.grakovne.lissen.ui.screens.settings.composable.CommonSettingsItemComposable
import org.grakovne.lissen.ui.screens.settings.composable.settingsItem
import javax.inject.Inject

@HiltViewModel
class RewindOnPauseViewModel
  @Inject
  constructor(
    private val preferences: PlaybackPreferences,
  ) : ViewModel() {
    val seconds: StateFlow<Int> =
      preferences.rewindOnPauseSecondsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), preferences.getRewindOnPauseSeconds())

    fun choose(seconds: Int) = preferences.saveRewindOnPauseSeconds(seconds)

    private companion object {
      const val STOP_TIMEOUT_MS = 5_000L
    }
  }

/** Settings > Playback > "Rewind on pause": off (the default), 2, 5, 10 or 15 seconds. */
@Composable
fun RewindOnPauseSettingsComposable(viewModel: RewindOnPauseViewModel = hiltViewModel()) {
  val context = LocalContext.current
  var expanded by remember { mutableStateOf(false) }
  val seconds by viewModel.seconds.collectAsStateWithLifecycle()

  fun label(value: Int): String =
    when (value) {
      0 -> context.getString(R.string.rewind_on_pause_off)
      else -> context.getString(R.string.rewind_on_pause_seconds, value)
    }

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .settingsItem(onClickLabel = stringResource(R.string.a11y_action_change)) { expanded = true }
        .padding(horizontal = 24.dp, vertical = 12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.rewind_on_pause_title),
        style = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(bottom = 4.dp),
        color = colorScheme.onBackground,
      )
      Text(
        text = label(seconds),
        style = typography.bodyMedium,
        color = colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.rewind_on_pause_description),
        style = typography.bodySmall,
        color = colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
      )
    }
  }

  if (expanded) {
    val items = REWIND_CHOICES.map { CommonSettingsItem(it.toString(), label(it), null) }
    CommonSettingsItemComposable(
      items = items,
      selectedItem = items.find { it.id == seconds.toString() } ?: items.first(),
      onDismissRequest = { expanded = false },
      onItemSelected = { item -> item.id.toIntOrNull()?.let { viewModel.choose(it) } },
    )
  }
}

private val REWIND_CHOICES = listOf(0, 2, 5, 10, 15)
