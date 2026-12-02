package org.grakovne.lissen.ui.screens.settings.advanced.cache

import android.content.Context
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.grakovne.lissen.R
import org.grakovne.lissen.common.FinishedDownloadsRetention
import org.grakovne.lissen.ui.screens.settings.composable.CommonSettingsItem
import org.grakovne.lissen.ui.screens.settings.composable.CommonSettingsItemComposable
import org.grakovne.lissen.ui.screens.settings.composable.settingsItem
import org.grakovne.lissen.viewmodel.SettingsViewModel

/**
 * "Remove finished books": off (the default), or 24 hours / 7 days after a downloaded book is
 * finished. Never right away, so the end can be heard again, even without network.
 */
@Composable
fun FinishedDownloadsSettingsComposable(viewModel: SettingsViewModel) {
  val context = LocalContext.current
  var expanded by remember { mutableStateOf(false) }
  val retention by viewModel.finishedDownloadsRetention.collectAsStateWithLifecycle()

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .settingsItem(onClickLabel = stringResource(R.string.a11y_action_change)) { expanded = true }
        .padding(horizontal = 24.dp, vertical = 12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.settings_finished_downloads_title),
        style = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(bottom = 4.dp),
        color = colorScheme.onBackground,
      )
      Text(
        text = retention.toItem(context).name,
        style = typography.bodyMedium,
        color = colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.settings_finished_downloads_description),
        style = typography.bodySmall,
        color = colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
      )
    }
  }

  if (expanded) {
    CommonSettingsItemComposable(
      items = FinishedDownloadsRetention.entries.map { it.toItem(context) },
      selectedItem = retention.toItem(context),
      onDismissRequest = { expanded = false },
      onItemSelected = { item ->
        FinishedDownloadsRetention
          .entries
          .find { it.name == item.id }
          ?.let { viewModel.preferFinishedDownloadsRetention(it) }
      },
    )
  }
}

private fun FinishedDownloadsRetention.toItem(context: Context): CommonSettingsItem {
  val name =
    when (this) {
      FinishedDownloadsRetention.OFF -> context.getString(R.string.settings_finished_downloads_off)
      FinishedDownloadsRetention.ONE_DAY -> context.getString(R.string.settings_finished_downloads_one_day)
      FinishedDownloadsRetention.ONE_WEEK -> context.getString(R.string.settings_finished_downloads_one_week)
    }

  return CommonSettingsItem(this.name, name, null)
}
