package org.grakovne.lissen.ui.screens.settings.composable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.grakovne.lissen.R
import org.grakovne.lissen.ui.components.LissenToggle

@Composable
fun SettingsToggleItem(
  title: String,
  description: String,
  initialState: Boolean,
  enabled: Boolean = true,
  onCheckedChange: (Boolean) -> Unit,
) {
  val onStateLabel = stringResource(R.string.a11y_on)
  val offStateLabel = stringResource(R.string.a11y_off)

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .let {
          when (enabled) {
            // toggleable exposes the row as a Switch to TalkBack, with the checked state read out.
            true -> {
              it.toggleable(
                value = initialState,
                role = Role.Switch,
                onValueChange = onCheckedChange,
              )
            }

            // Disabled, the row is still one Switch target (title, description and state in a
            // single stop), read as unavailable, instead of three separate stops.
            false -> {
              it.semantics(mergeDescendants = true) {
                role = Role.Switch
                disabled()
              }
            }
          }
        }.semantics {
          stateDescription = if (initialState) onStateLabel else offStateLabel
        }.padding(horizontal = 24.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(
      modifier = Modifier.weight(1f),
    ) {
      Text(
        text = title,
        style = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(bottom = 2.dp),
        color =
          when (enabled) {
            true -> colorScheme.onBackground
            false -> colorScheme.onBackground.copy(alpha = 0.4f)
          },
      )
      Text(
        text = description,
        style = typography.bodyMedium,
        color =
          when (enabled) {
            true -> colorScheme.onSurfaceVariant
            false -> colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
          },
      )
    }

    LissenToggle(
      checked = initialState,
      enabled = enabled,
    )
  }
}
