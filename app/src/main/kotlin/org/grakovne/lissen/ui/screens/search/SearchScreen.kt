package org.grakovne.lissen.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import org.grakovne.lissen.R
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
  navController: AppNavigationService,
  viewModel: SearchViewModel = hiltViewModel(),
) {
  val query by viewModel.query.collectAsState()
  val results by viewModel.results.collectAsState()
  val favorites by viewModel.favorites.collectAsState(initial = emptySet())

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

    OutlinedTextField(
      value = query,
      onValueChange = viewModel::onQueryChange,
      modifier = Modifier.fillMaxWidth(),
      singleLine = true,
      leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
      placeholder = { Text(stringResource(R.string.search_field_hint)) },
    )

    Spacer(Modifier.height(8.dp))

    if (results.isEmpty()) {
      Text(
        text = stringResource(R.string.search_empty_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
      )
    } else {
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
