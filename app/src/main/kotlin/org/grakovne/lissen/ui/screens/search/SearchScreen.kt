package org.grakovne.lissen.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.content.cache.persistent.CacheState
import org.grakovne.lissen.content.progress.FinishedActionsViewModel
import org.grakovne.lissen.content.search.MatchField
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.playback.QuickPlayAction
import org.grakovne.lissen.playback.QuickPlayViewModel
import org.grakovne.lissen.playback.quickPlayAction
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.CachingModelView
import org.grakovne.lissen.viewmodel.SearchResultItem
import org.grakovne.lissen.viewmodel.SearchUiState
import org.grakovne.lissen.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
  navController: AppNavigationService,
  viewModel: SearchViewModel = hiltViewModel(),
  cachingModelView: CachingModelView = hiltViewModel(),
  finishedActions: FinishedActionsViewModel = hiltViewModel(),
  quickPlay: QuickPlayViewModel = hiltViewModel(),
) {
  // the downloaded books, one shared query for every result (as on Home)
  val cachedBookIds by cachingModelView.cachedBookIds.collectAsStateWithLifecycle()
  val coroutineScope = rememberCoroutineScope()
  val query by viewModel.query.collectAsStateWithLifecycle()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle(initialValue = emptySet())
  val filters by viewModel.filters.collectAsStateWithLifecycle()

  // the filters' data: the listening states, asked when the tab opens, and the downloaded books
  LaunchedEffect(Unit) { viewModel.refreshListeningStates() }
  LaunchedEffect(cachedBookIds) { viewModel.updateDownloaded(cachedBookIds) }

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
  ) {
    // Screen title exposed as a heading, so TalkBack announces the tab on arrival.
    Text(
      text = stringResource(R.string.bottom_tab_search),
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
    )

    // A label (not a placeholder): it stays visible above the typed text and is always read by
    // TalkBack as the field's name.
    OutlinedTextField(
      value = query,
      onValueChange = viewModel::onQueryChange,
      modifier = Modifier.fillMaxWidth(),
      singleLine = true,
      leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
      label = { Text(stringResource(R.string.search_field_hint)) },
    )

    Spacer(Modifier.height(8.dp))

    // Which library the search looks in: it is the one picked in the Library tab, which the
    // Search tab never said.
    viewModel.searchedLibraryTitle()?.let { title ->
      Text(
        text = stringResource(R.string.search_in_library, title),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    SearchFiltersRow(
      filters = filters,
      offerFields = viewModel.usesSearchIndex(),
      onChange = viewModel::setFilters,
      onClear = viewModel::clearFilters,
    )

    SearchStatus(state = state)

    // The index is refreshed by itself (new books at each visit, everything once a day on
    // Wi-Fi); this forces a full rebuild, e.g. after editing books on the server.
    if (viewModel.usesSearchIndex() && state !is SearchUiState.Preparing) {
      TextButton(onClick = viewModel::rebuildIndex) {
        Text(stringResource(R.string.search_rebuild_index))
      }
    }

    val results = (state as? SearchUiState.Results)?.items.orEmpty()

    if (results.isNotEmpty()) {
      LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(results, key = { it.id }) { book ->
          SearchResultRow(
            item = book,
            isFavorite = favorites.contains(book.id),
            isDownloaded = book.id in cachedBookIds,
            cachingModelView = cachingModelView,
            onClick = { navController.showPlayer(book.id, book.title, null) },
            onToggleFavorite = { viewModel.toggleFavorite(book.id) },
            onDownload = { viewModel.download(book.id) },
            onRemoveDownload = { coroutineScope.launch { cachingModelView.dropCache(book.id) } },
            finishedActions = finishedActions.takeIf { it.available() },
            quickPlay = quickPlay.takeIf { it.available() },
          )
        }
      }
    }
  }
}

/**
 * The search outcome under the field, as a polite live region: TalkBack reads it once the
 * results arrive, after the typed characters are echoed. While a search is running the text is
 * empty and only a spinner (hidden from TalkBack) shows, so typing does not trigger an
 * announcement at every keystroke.
 */
@Composable
private fun SearchStatus(state: SearchUiState) {
  val text =
    when (state) {
      SearchUiState.Idle -> stringResource(R.string.search_empty_hint)
      SearchUiState.Loading -> ""
      is SearchUiState.Preparing -> stringResource(R.string.search_preparing, state.percent)
      is SearchUiState.Results -> resultsSummary(state)
      is SearchUiState.Empty -> stringResource(R.string.search_no_results, state.query)
      SearchUiState.Error -> stringResource(R.string.search_failed)
    }

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (state == SearchUiState.Loading) {
      CircularProgressIndicator(
        modifier = Modifier.size(16.dp).clearAndSetSemantics {},
        strokeWidth = 2.dp,
      )
    }

    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color =
        when (state) {
          SearchUiState.Error -> MaterialTheme.colorScheme.error
          else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
      modifier =
        Modifier
          .weight(1f)
          .semantics { liveRegion = LiveRegionMode.Polite },
    )
  }
}

/** "58 results", and when more matched than shown, "(first 200 shown)". */
@Composable
private fun resultsSummary(state: SearchUiState.Results): String {
  val count = pluralStringResource(R.plurals.search_results_count, state.total, state.total)

  return when (state.total > state.items.size) {
    true -> "$count (${stringResource(R.string.search_results_shown_first, state.items.size)})"
    false -> count
  }
}

@Composable
private fun SearchResultRow(
  item: SearchResultItem,
  isFavorite: Boolean,
  isDownloaded: Boolean,
  cachingModelView: CachingModelView,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDownload: () -> Unit,
  onRemoveDownload: () -> Unit,
  finishedActions: FinishedActionsViewModel? = null,
  // "Play" / "Pause" first in TalkBack's actions (only passed for a books library)
  quickPlay: QuickPlayViewModel? = null,
) {
  val playingBookId by remember(quickPlay) {
    quickPlay?.playingBookId ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
  }.collectAsStateWithLifecycle()
  val quickPlayLabel =
    stringResource(
      when (quickPlayAction(item.id, playingBookId, playingBookId != null)) {
        QuickPlayAction.PLAY -> R.string.action_play
        QuickPlayAction.PAUSE -> R.string.action_pause
      },
    )
  val markFinishedActionLabel = stringResource(R.string.home_action_mark_as_finished)
  val markUnfinishedActionLabel = stringResource(R.string.action_mark_as_unfinished)
  // a download of this book running now, as on Home: its percentage, and no second "Download"
  val cacheState by remember(item.id) { cachingModelView.getProgress(item.id) }
    .collectAsStateWithLifecycle(initialValue = CacheState(CacheStatus.Idle))
  val downloadingPercent =
    (cacheState.progress.coerceIn(0.0, 1.0) * 100).toInt().takeIf { cacheState.status is CacheStatus.Caching }
  val downloadText =
    when {
      downloadingPercent != null -> stringResource(R.string.player_screen_download_in_progress, downloadingPercent)
      isDownloaded -> stringResource(R.string.home_downloaded_badge)
      else -> null
    }
  val downloadActionLabel = stringResource(R.string.home_action_download)
  val removeDownloadActionLabel = stringResource(R.string.home_action_remove_download)

  val title = item.title
  val author = item.author
  // why the book is listed when the title does not say it ("Author: Jodi Taylor")
  val reason =
    item.matchText?.let { text ->
      when (item.matchField) {
        MatchField.AUTHOR -> stringResource(R.string.search_match_author, text)
        MatchField.SERIES -> stringResource(R.string.search_match_series, text)
        MatchField.NARRATOR -> stringResource(R.string.search_match_narrator, text)
        MatchField.SUBTITLE -> stringResource(R.string.search_match_subtitle, text)
        MatchField.TITLE, null -> null
      }
    }

  val favoriteActionLabel =
    stringResource(
      if (isFavorite) R.string.home_action_remove_favorite else R.string.home_action_add_favorite,
    )

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .semantics(mergeDescendants = true) {
          role = Role.Button
          downloadText?.let { stateDescription = it }
          customActions =
            listOfNotNull(
              // first: play the book here, at its position, without opening the player
              quickPlay?.let { player ->
                CustomAccessibilityAction(quickPlayLabel) {
                  player.playOrPause(item.id, item.title)
                  true
                }
              },
              CustomAccessibilityAction(favoriteActionLabel) {
                onToggleFavorite()
                true
              },
              // the same download actions as on Home, in TalkBack's actions menu
              when {
                downloadingPercent != null -> {
                  null
                }

                isDownloaded -> {
                  CustomAccessibilityAction(removeDownloadActionLabel) {
                    onRemoveDownload()
                    true
                  }
                }

                else -> {
                  CustomAccessibilityAction(downloadActionLabel) {
                    onDownload()
                    true
                  }
                }
              },
              // finished / not finished (only passed for a books library)
              finishedActions?.let { finished ->
                CustomAccessibilityAction(markFinishedActionLabel) {
                  finished.markAsFinished(item.id, item.title)
                  true
                }
              },
              finishedActions?.let { finished ->
                CustomAccessibilityAction(markUnfinishedActionLabel) {
                  finished.markAsUnfinished(item.id, item.title)
                  true
                }
              },
            )
        }.padding(vertical = 12.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodyLarge,
      maxLines = 2,
    )
    author?.let {
      Text(
        text = it,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
    // the author is already on the line above: only say other reasons
    reason?.takeIf { item.matchField != MatchField.AUTHOR }?.let {
      Text(
        text = it,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
    // shown, but not read again: TalkBack already says it as the row's state
    downloadText?.let {
      Text(
        text = it,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics {},
      )
    }
  }
}
