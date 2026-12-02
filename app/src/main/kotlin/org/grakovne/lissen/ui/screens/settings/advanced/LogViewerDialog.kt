package org.grakovne.lissen.ui.screens.settings.advanced

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.grakovne.lissen.R
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.logging.LissenLogProvider
import javax.inject.Inject

@HiltViewModel
class LogViewModel
  @Inject
  constructor(
    private val logProvider: LissenLogProvider,
    private val announcements: AnnouncementBus,
  ) : ViewModel() {
    private val _entries = MutableStateFlow<List<String>?>(null)

    /** The log's last entries, the most recent first; null while it is read. */
    val entries: StateFlow<List<String>?> = _entries.asStateFlow()

    fun load() {
      viewModelScope.launch {
        _entries.value = withContext(Dispatchers.IO) { runCatching { logProvider.recentLines() }.getOrDefault(emptyList()) }
      }
    }

    fun clear() {
      viewModelScope.launch {
        withContext(Dispatchers.IO) { runCatching { logProvider.clearLog() } }
        _entries.value = emptyList()
        announcements.announce(R.string.announcement_log_cleared)
      }
    }
  }

/**
 * "View the log", full screen: the last entries of the activity log, the most recent first,
 * one per item so TalkBack reads them one by one (a crash with its stack trace as one entry).
 * Tokens and server addresses are already masked in the file.
 */
@Composable
fun LogViewerDialog(
  onDismissRequest: () -> Unit,
  viewModel: LogViewModel = hiltViewModel(),
) {
  val entries by viewModel.entries.collectAsStateWithLifecycle()
  val title = stringResource(R.string.log_viewer_title)

  LaunchedEffect(Unit) { viewModel.load() }

  Dialog(
    onDismissRequest = onDismissRequest,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .background(colorScheme.background)
          .systemBarsPadding()
          .semantics { paneTitle = title },
    ) {
      Text(
        text = title,
        style = typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        color = colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
      )

      Row(modifier = Modifier.padding(horizontal = 8.dp)) {
        TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.log_viewer_close)) }
        TextButton(onClick = viewModel::clear, enabled = entries?.isNotEmpty() == true) {
          Text(stringResource(R.string.log_viewer_clear))
        }
      }

      val current = entries
      when {
        current == null -> {
          Text(
            text = stringResource(R.string.log_viewer_loading),
            color = colorScheme.onBackground,
            modifier = Modifier.padding(16.dp),
          )
        }

        current.isEmpty() -> {
          Text(
            text = stringResource(R.string.log_viewer_empty),
            color = colorScheme.onBackground,
            modifier = Modifier.padding(16.dp),
          )
        }

        else -> {
          Text(
            text = stringResource(R.string.log_viewer_order, current.size),
            style = typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
          )
          LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(current) { index, entry ->
              Text(
                text = entry,
                style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
              )
              if (index < current.lastIndex) HorizontalDivider()
            }
          }
        }
      }
    }
  }
}
