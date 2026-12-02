package org.grakovne.lissen.ui.screens.library.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.common.LibraryGrouping
import org.grakovne.lissen.content.cache.persistent.CacheState
import org.grakovne.lissen.content.progress.FinishedActionsViewModel
import org.grakovne.lissen.domain.Book
import org.grakovne.lissen.domain.CacheStatus
import org.grakovne.lissen.playback.QuickPlayAction
import org.grakovne.lissen.playback.QuickPlayViewModel
import org.grakovne.lissen.playback.quickPlayAction
import org.grakovne.lissen.ui.components.AsyncShimmeringImage
import org.grakovne.lissen.ui.components.BookCoverKey
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.CachingModelView

val LibraryItemCoverSize = 64.dp

@Composable
fun BookComposable(
  book: Book,
  imageLoader: ImageLoader,
  navController: AppNavigationService,
  grouping: LibraryGrouping = LibraryGrouping.NONE,
  leading: (@Composable () -> Unit)? = null,
  isFavorite: Boolean = false,
  onToggleFavorite: (() -> Unit)? = null,
  onDownload: (() -> Unit)? = null,
  cachingModelView: CachingModelView? = null,
  finishedActions: FinishedActionsViewModel? = null,
  // "Play" / "Pause" first in TalkBack's actions
  quickPlay: QuickPlayViewModel? = null,
) {
  val playingBookId by remember(quickPlay) {
    quickPlay?.playingBookId ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
  }.collectAsStateWithLifecycle()
  val quickPlayLabel =
    stringResource(
      when (quickPlayAction(book.id, playingBookId, playingBookId != null)) {
        QuickPlayAction.PLAY -> R.string.action_play
        QuickPlayAction.PAUSE -> R.string.action_pause
      },
    )
  val markFinishedActionLabel = stringResource(R.string.home_action_mark_as_finished)
  val markUnfinishedActionLabel = stringResource(R.string.action_mark_as_unfinished)
  val context = LocalContext.current

  // When a CachingModelView is supplied, the download action and the spoken state follow the
  // book's real download state (Room-backed flow + live progress), as on the Home screen.
  // one shared query for every row (instead of one Room query per book)
  val cachedBookIds by remember(cachingModelView) {
    cachingModelView?.cachedBookIds ?: flowOf(emptySet())
  }.collectAsStateWithLifecycle(initialValue = emptySet())
  val isDownloaded = book.id in cachedBookIds
  val cacheState by remember(book.id, cachingModelView) {
    cachingModelView?.getProgress(book.id) ?: flowOf(CacheState(CacheStatus.Idle))
  }.collectAsStateWithLifecycle(initialValue = CacheState(CacheStatus.Idle))
  val downloadingPercent =
    if (cacheState.status is CacheStatus.Caching) {
      (cacheState.progress.coerceIn(0.0, 1.0) * 100).toInt()
    } else {
      null
    }
  val coroutineScope = rememberCoroutineScope()

  val openLabel = stringResource(R.string.a11y_open)
  // Precompute here: stringResource is not available inside the semantics lambda.
  val favoriteActionLabel =
    stringResource(
      if (isFavorite) R.string.home_action_remove_favorite else R.string.home_action_add_favorite,
    )
  val downloadActionLabel = stringResource(R.string.home_action_download)
  val removeDownloadActionLabel = stringResource(R.string.home_action_remove_download)
  val downloadText =
    when {
      downloadingPercent != null -> stringResource(R.string.player_screen_download_in_progress, downloadingPercent)
      isDownloaded -> stringResource(R.string.home_downloaded_badge)
      else -> null
    }

  val imageRequest =
    remember(book.id) {
      ImageRequest
        .Builder(context)
        .data(BookCoverKey(book.id))
        .build()
    }

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) {
          // TalkBack custom actions (double-tap-and-hold) for secondary actions, so the card
          // stays one simple target. Only added when the caller wires the callbacks.
          val actions = mutableListOf<CustomAccessibilityAction>()
          // first: play the book here, at its position, without opening the player
          quickPlay?.takeIf { it.available() }?.let { player ->
            actions.add(
              CustomAccessibilityAction(quickPlayLabel) {
                player.playOrPause(book.id, book.title)
                true
              },
            )
          }
          onToggleFavorite?.let { callback ->
            actions.add(
              CustomAccessibilityAction(favoriteActionLabel) {
                callback()
                true
              },
            )
          }
          onDownload?.let { callback ->
            // No download action while a download is running; once downloaded, offer removal.
            when {
              downloadingPercent != null -> {
                Unit
              }

              isDownloaded && cachingModelView != null -> {
                actions.add(
                  CustomAccessibilityAction(removeDownloadActionLabel) {
                    coroutineScope.launch { cachingModelView.dropCache(book.id) }
                    true
                  },
                )
              }

              else -> {
                actions.add(
                  CustomAccessibilityAction(downloadActionLabel) {
                    callback()
                    true
                  },
                )
              }
            }
          }
          // finished / not finished: books libraries only (the actions know)
          finishedActions?.takeIf { it.available() }?.let { finished ->
            actions.add(
              CustomAccessibilityAction(markFinishedActionLabel) {
                finished.markAsFinished(book.id, book.title)
                true
              },
            )
            actions.add(
              CustomAccessibilityAction(markUnfinishedActionLabel) {
                finished.markAsUnfinished(book.id, book.title)
                true
              },
            )
          }
          if (actions.isNotEmpty()) {
            customActions = actions
          }
          if (downloadText != null) {
            stateDescription = downloadText
          }
        }.clickable(onClickLabel = openLabel, role = Role.Button) {
          navController.showPlayer(book.id, book.title, book.subtitle)
        }.testTag("bookItem_${book.id}")
        .padding(horizontal = 4.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    leading?.invoke()

    AsyncShimmeringImage(
      imageRequest = imageRequest,
      imageLoader = imageLoader,
      contentDescription = null,
      contentScale = ContentScale.FillBounds,
      modifier =
        Modifier
          .size(LibraryItemCoverSize)
          .aspectRatio(1f)
          .clip(RoundedCornerShape(4.dp)),
      error = painterResource(R.drawable.cover_fallback),
    )

    Spacer(Modifier.width(16.dp))

    Column(
      Modifier
        .weight(1f),
    ) {
      Column {
        Text(
          text = book.title,
          style =
            MaterialTheme.typography.bodyMedium.copy(
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onBackground,
            ),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      BookMetadataComposable(book, grouping)
    }

    Spacer(Modifier.width(16.dp))
  }
}

@Composable
fun BookMetadataComposable(
  book: Book,
  grouping: LibraryGrouping = LibraryGrouping.NONE,
) {
  val series = book.series?.takeIf { it.isNotBlank() && grouping != LibraryGrouping.SERIES }
  val author = book.author?.takeIf { it.isNotBlank() && grouping != LibraryGrouping.AUTHOR }

  if (series != null || author != null) {
    Spacer(modifier = Modifier.height(2.dp))
  }

  author?.let {
    Text(
      text = it,
      style =
        MaterialTheme.typography.bodyMedium.copy(
          color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }

  series?.let {
    Text(
      text = it,
      style =
        MaterialTheme.typography.bodyMedium.copy(
          color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
