package org.grakovne.lissen.ui.screens.settings.composable

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.grakovne.lissen.R
import org.grakovne.lissen.common.update.UpdateState
import org.grakovne.lissen.common.update.UpdateViewModel

/**
 * Settings > Update: the installed version, "Check for an update", then "Download and
 * install" when a newer Lisio is published; Android's installer asks to confirm. Every step is
 * said (the view model announces it) and shown here.
 */
@Composable
fun AppUpdateComposable(viewModel: UpdateViewModel = hiltViewModel()) {
  val context = LocalContext.current
  val state by viewModel.state.collectAsStateWithLifecycle()

  Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
    Text(
      text = stringResource(R.string.update_title),
      style = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
      color = colorScheme.onBackground,
      modifier = Modifier.semantics { heading() },
    )
    Text(
      text = stringResource(R.string.update_installed_version, viewModel.installedCommit),
      style = typography.bodyMedium,
      color = colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 4.dp),
    )

    val status =
      when (val current = state) {
        UpdateState.Idle -> {
          null
        }

        UpdateState.Checking -> {
          stringResource(R.string.update_status_checking)
        }

        UpdateState.UpToDate -> {
          stringResource(R.string.update_status_up_to_date)
        }

        is UpdateState.Available -> {
          stringResource(
            R.string.update_status_available,
            Formatter.formatShortFileSize(context, current.update.sizeBytes),
          )
        }

        is UpdateState.Downloading -> {
          stringResource(R.string.update_status_downloading, current.percent)
        }

        is UpdateState.Ready -> {
          stringResource(R.string.update_status_ready)
        }

        UpdateState.Failed -> {
          stringResource(R.string.update_status_failed)
        }
      }
    status?.let {
      Text(
        text = it,
        style = typography.bodyMedium,
        color = colorScheme.onBackground,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    when (state) {
      is UpdateState.Available -> {
        TextButton(onClick = viewModel::downloadAndInstall) {
          Text(stringResource(R.string.update_download_and_install))
        }
      }

      is UpdateState.Ready -> {
        TextButton(onClick = viewModel::install) {
          Text(stringResource(R.string.update_install))
        }
      }

      is UpdateState.Downloading, UpdateState.Checking -> {
        Unit
      }

      else -> {
        TextButton(onClick = viewModel::check) {
          Text(stringResource(R.string.update_check))
        }
      }
    }
  }
}
