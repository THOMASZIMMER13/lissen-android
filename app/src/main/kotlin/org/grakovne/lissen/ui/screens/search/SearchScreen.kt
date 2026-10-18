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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.grakovne.lissen.R
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.SearchUiState
import org.grakovne.lissen.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
  navController: AppNavigationService,
  viewModel: SearchViewModel = hiltViewModel(),
) {
  val query by viewModel.query.collectAsStateWithLifecycle()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle(initialValue = emptySet())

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

    SearchStatus(state = state)

    val results = (state as? SearchUiState.Results)?.items.orEmpty()

    if (results.isNotEmpty()) {
      LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(results, key = { it.id }) { book ->
          SearchResultRow(
            title = book.title,
            author = book.author,
            isFavorite = favorites.contains(book.id),
            onClick = { navController.showPlayer(book.id, book.title, null) },
            onToggleFavorite = { viewModel.toggleFavorite(book.id) },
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
      is SearchUiState.Results -> pluralStringResource(R.plurals.search_results_count, state.items.size, state.items.size)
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

@Composable
private fun SearchResultRow(
  title: String,
  author: String?,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
) {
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
          customActions =
            listOf(
              CustomAccessibilityAction(favoriteActionLabel) {
                onToggleFavorite()
                true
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
  }
}
