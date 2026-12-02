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
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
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
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.playback.QuickPlayAction
import org.grakovne.lissen.playback.QuickPlayViewModel
import org.grakovne.lissen.playback.quickPlayAction
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.CachingModelView
import org.grakovne.lissen.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
  navController: AppNavigationService,
  viewModel: HomeViewModel = hiltViewModel(),
  cachingModelView: CachingModelView = hiltViewModel(),
  quickPlay: QuickPlayViewModel = hiltViewModel(),
) {
  // Each time the tab is shown; a no-op while the last successful load is still fresh.
  LaunchedEffect(Unit) { viewModel.refresh() }

  val continueListening by viewModel.continueListening.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle(initialValue = emptySet())
  val favoriteBooks by viewModel.favoriteBooks.collectAsStateWithLifecycle()
  val newBooks by viewModel.newBooks.collectAsStateWithLifecycle()
  val loading by viewModel.loading.collectAsStateWithLifecycle()
  val loadFailed by viewModel.loadFailed.collectAsStateWithLifecycle()
  val offline by viewModel.offline.collectAsStateWithLifecycle()
  val canUpdateContinueListening = offline.not() && viewModel.canUpdateContinueListening()

  val isEmpty = continueListening.isEmpty() && newBooks.isEmpty() && favoriteBooks.isEmpty()

  LazyColumn(
    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
  ) {
    // Screen title, exposed as the first heading so TalkBack announces where the user landed,
    // followed by the entry point to the app settings (the Library is no longer the only way in).
    item(key = "home_title") {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.home_title),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          modifier =
            Modifier
              .weight(1f)
              .semantics { heading() },
        )

        // A button rather than pull-to-refresh, which TalkBack users cannot rely on.
        IconButton(onClick = { viewModel.refresh(force = true) }) {
          Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = stringResource(R.string.a11y_refresh_home),
          )
        }

        IconButton(onClick = { navController.showSettings() }) {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.a11y_settings),
          )
        }
      }
    }

    // Without the server, Home shows the downloaded books; this says so and offers to retry.
    // Not a live region: the switch is announced once by the view model.
    if (offline) {
      item(key = "home_offline") {
        HomeOfflineBanner(
          nothingDownloaded = isEmpty,
          onRetry = { viewModel.refresh(force = true) },
        )
      }
    }

    if (loadFailed && loading.not()) {
      item(key = "home_error") {
        HomeLoadError(onRetry = { viewModel.refresh(force = true) })
      }
    } else if (isEmpty && offline.not()) {
      item(key = "home_status") {
        // Polite live region: announces "Loading…" then the content once it arrives, so a
        // screen-reader user is not left in silence while the shelves are being fetched.
        Text(
          text = stringResource(if (loading) R.string.home_loading else R.string.home_empty),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(vertical = 24.dp)
              .semantics { liveRegion = LiveRegionMode.Polite },
        )
      }
    }

    // "Continue listening" first: the most common daily action is resuming the current book.
    if (continueListening.isNotEmpty()) {
      item(key = "section_continue_listening") {
        SectionHeader(
          title = stringResource(R.string.library_screen_continue_listening_title),
          count = continueListening.size,
        )
      }

      items(continueListening, key = { "continue_${it.id}" }) { book ->
        HomeBookRow(
          bookId = book.id,
          cachingModelView = cachingModelView,
          quickPlay = quickPlay,
          title = book.title,
          author = book.author,
          isFavorite = favorites.contains(book.id),
          onClick = { navController.showPlayer(book.id, book.title, book.subtitle) },
          onToggleFavorite = { viewModel.toggleFavorite(book.id) },
          onDownload = { viewModel.download(book.id) },
          progressPercent = book.listenedPercentage,
          // these change the server: not offered while Home shows the downloaded books
          onRemoveFromContinueListening = { viewModel.removeFromContinueListening(book.id) }.takeIf { canUpdateContinueListening },
          onMarkAsFinished = { viewModel.markAsFinished(book.id) }.takeIf { canUpdateContinueListening },
        )
      }
    }

    if (newBooks.isNotEmpty()) {
      item(key = "section_new") {
        SectionHeader(
          // offline, this shelf holds every downloaded book instead of the recently added ones
          title = stringResource(if (offline) R.string.home_section_downloaded else R.string.home_section_new),
          count = newBooks.size,
        )
      }

      items(newBooks, key = { "new_${it.id}" }) { book ->
        HomeBookRow(
          bookId = book.id,
          cachingModelView = cachingModelView,
          quickPlay = quickPlay,
          title = book.title,
          author = book.author,
          isFavorite = favorites.contains(book.id),
          onClick = { navController.showPlayer(book.id, book.title, null) },
          onToggleFavorite = { viewModel.toggleFavorite(book.id) },
          onDownload = { viewModel.download(book.id) },
        )
      }
    }

    if (favoriteBooks.isNotEmpty()) {
      item(key = "section_favorites") {
        SectionHeader(
          title = stringResource(R.string.home_section_favorites),
          count = favoriteBooks.size,
        )
      }

      items(favoriteBooks, key = { "favorite_${it.id}" }) { book ->
        HomeBookRow(
          bookId = book.id,
          cachingModelView = cachingModelView,
          quickPlay = quickPlay,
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

/** Home is showing the downloaded books because the server is out of reach. */
@Composable
private fun HomeOfflineBanner(
  nothingDownloaded: Boolean,
  onRetry: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
    Text(
      text = stringResource(if (nothingDownloaded) R.string.home_offline_nothing_downloaded else R.string.home_offline_banner),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onRetry) {
      Text(stringResource(R.string.home_retry))
    }
  }
}

/**
 * Shown when a shelf could not be loaded. The message is a polite live region so TalkBack
 * announces the failure instead of leaving the user with a silent, empty or stale screen.
 */
@Composable
private fun HomeLoadError(onRetry: () -> Unit) {
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
    Text(
      text = stringResource(R.string.home_load_failed),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.error,
      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    TextButton(onClick = onRetry) {
      Text(text = stringResource(R.string.home_retry))
    }
  }
}

/**
 * Section title exposed to screen readers as a heading, so TalkBack can jump between sections.
 * The item count is folded into the spoken label ("New, 8 books") so the user knows how much
 * content follows before swiping into it.
 */
@Composable
private fun SectionHeader(
  title: String,
  count: Int,
) {
  val countText = pluralStringResource(R.plurals.home_section_books_count, count, count)

  Text(
    text = title,
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.SemiBold,
    modifier =
      Modifier
        .padding(top = 16.dp, bottom = 8.dp)
        .semantics {
          heading()
          contentDescription = "$title, $countText"
        },
  )
}

@Composable
private fun HomeBookRow(
  bookId: String,
  cachingModelView: CachingModelView,
  // "Play" / "Pause" first in TalkBack's actions (books libraries only)
  quickPlay: QuickPlayViewModel,
  title: String,
  author: String?,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDownload: () -> Unit,
  progressPercent: Int? = null,
  // only on "Continue listening" (and only when the server can be reached)
  onRemoveFromContinueListening: (() -> Unit)? = null,
  onMarkAsFinished: (() -> Unit)? = null,
) {
  // Same reactive sources as the player: the Room-backed flow re-emits whenever the book is
  // added to or removed from the local cache, and the progress flow tracks an ongoing download,
  // so the row's actions and spoken state follow the download without a manual refresh.
  // one shared query for every row (instead of one Room query per book)
  val cachedBookIds by cachingModelView.cachedBookIds.collectAsStateWithLifecycle()
  val isDownloaded = bookId in cachedBookIds
  val cacheState by remember(bookId) { cachingModelView.getProgress(bookId) }
    .collectAsStateWithLifecycle(initialValue = CacheState(CacheStatus.Idle))
  val downloadingPercent =
    if (cacheState.status is CacheStatus.Caching) {
      (cacheState.progress.coerceIn(0.0, 1.0) * 100).toInt()
    } else {
      null
    }
  val coroutineScope = rememberCoroutineScope()

  // Exposed to TalkBack as custom actions (double-tap-and-hold menu), so the whole row stays a
  // single, simple target while still offering favorite and download actions.
  val favoriteActionLabel =
    stringResource(
      if (isFavorite) R.string.home_action_remove_favorite else R.string.home_action_add_favorite,
    )
  val downloadActionLabel = stringResource(R.string.home_action_download)
  val removeDownloadActionLabel = stringResource(R.string.home_action_remove_download)
  val removeFromContinueListeningLabel = stringResource(R.string.home_action_remove_from_continue_listening)
  val markAsFinishedLabel = stringResource(R.string.home_action_mark_as_finished)
  val playingBookId by quickPlay.playingBookId.collectAsStateWithLifecycle()
  val quickPlayLabel =
    stringResource(
      when (quickPlayAction(bookId, playingBookId, playingBookId != null)) {
        QuickPlayAction.PLAY -> R.string.action_play
        QuickPlayAction.PAUSE -> R.string.action_pause
      },
    )
  val quickPlayAvailable = remember(quickPlay) { quickPlay.available() }
  val favoriteBadge = stringResource(R.string.home_favorite_badge)
  // Progress is spoken as the row's state ("45% listened") instead of being a separate swipe stop.
  val progressText = progressPercent?.let { stringResource(R.string.home_progress_percent, it) }
  val downloadText =
    when {
      downloadingPercent != null -> stringResource(R.string.player_screen_download_in_progress, downloadingPercent)
      isDownloaded -> stringResource(R.string.home_downloaded_badge)
      else -> null
    }
  val stateText = listOfNotNull(progressText, downloadText).joinToString(", ").ifEmpty { null }

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .semantics(mergeDescendants = true) {
          role = Role.Button
          if (stateText != null) {
            stateDescription = stateText
          }
          customActions =
            listOfNotNull(
              // first: play the book here, at its position, without opening the player
              CustomAccessibilityAction(quickPlayLabel) {
                quickPlay.playOrPause(bookId, title)
                true
              }.takeIf { quickPlayAvailable },
              CustomAccessibilityAction(favoriteActionLabel) {
                onToggleFavorite()
                true
              },
              // No download action while a download is running; once downloaded, offer removal.
              when {
                downloadingPercent != null -> {
                  null
                }

                isDownloaded -> {
                  CustomAccessibilityAction(removeDownloadActionLabel) {
                    coroutineScope.launch { cachingModelView.dropCache(bookId) }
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
              onRemoveFromContinueListening?.let { remove ->
                CustomAccessibilityAction(removeFromContinueListeningLabel) {
                  remove()
                  true
                }
              },
              onMarkAsFinished?.let { markFinished ->
                CustomAccessibilityAction(markAsFinishedLabel) {
                  markFinished()
                  true
                }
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

    if (isDownloaded && downloadingPercent == null) {
      Icon(
        imageVector = Icons.Filled.DownloadDone,
        // Decorative: the downloaded state is already spoken through the row's stateDescription.
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp),
      )
    }

    if (isFavorite) {
      Icon(
        imageVector = Icons.Filled.Favorite,
        // Announced by TalkBack (via the merged row) so the favorite state is spoken, not just shown.
        contentDescription = favoriteBadge,
        tint = MaterialTheme.colorScheme.primary,
      )
    }
  }
}
