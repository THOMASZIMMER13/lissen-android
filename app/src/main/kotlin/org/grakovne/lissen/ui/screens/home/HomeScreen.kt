package org.grakovne.lissen.ui.screens.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import org.grakovne.lissen.R
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
  navController: AppNavigationService,
  viewModel: HomeViewModel = hiltViewModel(),
) {
  LaunchedEffect(Unit) { viewModel.refresh() }

  val continueListening by viewModel.continueListening.collectAsState()
  val favorites by viewModel.favorites.collectAsState(initial = emptySet())
  val favoriteBooks by viewModel.favoriteBooks.collectAsState()
  val newBooks by viewModel.newBooks.collectAsState()

  LazyColumn(
    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
  ) {
    if (newBooks.isNotEmpty()) {
      item(key = "section_new") {
        SectionHeader(title = stringResource(R.string.home_section_new))
      }

      items(newBooks, key = { "new_${it.id}" }) { book ->
        HomeBookRow(
          title = book.title,
          author = book.author,
          isFavorite = favorites.contains(book.id),
          onClick = { navController.showPlayer(book.id, book.title, null) },
          onToggleFavorite = { viewModel.toggleFavorite(book.id) },
          onDownload = { viewModel.download(book.id) },
        )
      }
    }

    if (continueListening.isNotEmpty()) {
      item(key = "section_continue_listening") {
        SectionHeader(title = stringResource(R.string.library_screen_continue_listening_title))
      }

      items(continueListening, key = { "continue_${it.id}" }) { book ->
        HomeBookRow(
          title = book.title,
          author = book.author,
          isFavorite = favorites.contains(book.id),
          onClick = { navController.showPlayer(book.id, book.title, book.subtitle) },
          onToggleFavorite = { viewModel.toggleFavorite(book.id) },
          onDownload = { viewModel.download(book.id) },
        )
      }
    }

    if (favoriteBooks.isNotEmpty()) {
      item(key = "section_favorites") {
        SectionHeader(title = stringResource(R.string.home_section_favorites))
      }

      items(favoriteBooks, key = { "favorite_${it.id}" }) { book ->
        HomeBookRow(
          title = book.title,
          author = book.author,
          isFavorite = true,
          onClick = { navController.showPlayer(book.id, book.title, null) },
          onToggleFavorite = { viewModel.toggleFavorite(book.id) },
          onDownload = { viewModel.download(book.id) },
        )
      }
    }
  }
}

/** Section title exposed to screen readers as a heading, so TalkBack can jump between sections. */
@Composable
private fun SectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.SemiBold,
    modifier =
      Modifier
        .padding(top = 16.dp, bottom = 8.dp)
        .semantics { heading() },
  )
}

@Composable
private fun HomeBookRow(
  title: String,
  author: String?,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDownload: () -> Unit,
) {
  // Exposed to TalkBack as custom actions (double-tap-and-hold menu), so the whole row stays a
  // single, simple target while still offering favorite and download actions.
  val favoriteActionLabel =
    stringResource(
      if (isFavorite) R.string.home_action_remove_favorite else R.string.home_action_add_favorite,
    )
  val downloadActionLabel = stringResource(R.string.home_action_download)

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .semantics(mergeDescendants = true) {
          customActions =
            listOf(
              CustomAccessibilityAction(favoriteActionLabel) {
                onToggleFavorite()
                true
              },
              CustomAccessibilityAction(downloadActionLabel) {
                onDownload()
                true
              },
            )
        }.padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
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

    if (isFavorite) {
      Icon(
        imageVector = Icons.Filled.Favorite,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    }
  }
}
