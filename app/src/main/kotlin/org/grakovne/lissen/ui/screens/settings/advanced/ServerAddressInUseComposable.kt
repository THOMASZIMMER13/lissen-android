package org.grakovne.lissen.ui.screens.settings.advanced

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.audiobookshelf.AudiobookshelfHostProvider
import javax.inject.Inject

@HiltViewModel
class ServerAddressViewModel
  @Inject
  constructor(
    hostProvider: AudiobookshelfHostProvider,
  ) : ViewModel() {
    /** The backup address in use, or null for the usual one. */
    val failoverAddress: StateFlow<String?> = hostProvider.failoverAddress
  }

/** "Address in use: main", or the backup address while the main one does not answer. */
@Composable
fun ServerAddressInUseComposable(viewModel: ServerAddressViewModel = hiltViewModel()) {
  val backup by viewModel.failoverAddress.collectAsStateWithLifecycle()

  Text(
    text =
      when (val address = backup) {
        null -> stringResource(R.string.connection_address_in_use_main)
        else -> stringResource(R.string.connection_address_in_use_backup, address)
      },
    style = typography.bodyMedium,
    color = colorScheme.onSurfaceVariant,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
  )
}
