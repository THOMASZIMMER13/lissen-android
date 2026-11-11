package org.grakovne.lissen.ui.screens.settings.advanced.cache

import android.text.format.Formatter
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.ImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.common.withHaptic
import org.grakovne.lissen.content.cache.persistent.DownloadsSpace
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.PlayingChapter
import org.grakovne.lissen.ui.components.AsyncShimmeringImage
import org.grakovne.lissen.ui.components.BookCoverKey
import org.grakovne.lissen.ui.components.ImageFetcher.Companion.LocalOnlyKey
import org.grakovne.lissen.ui.components.withScrollbar
import org.grakovne.lissen.ui.extensions.withMinimumTime
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.ui.screens.settings.composable.SettingsTopAppBar
import org.grakovne.lissen.viewmodel.CachingModelView
import org.grakovne.lissen.viewmodel.DownloadingItem
import org.grakovne.lissen.viewmodel.PlayerViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun CachedItemsSettingsScreen(
  onBack: () -> Unit,
  imageLoader: ImageLoader,
  titleRes: Int = R.string.settings_screen_cached_items_title,
  showBackButton: Boolean = true,
  grouped: Boolean = false,
  navController: AppNavigationService? = null,
  viewModel: CachingModelView = hiltViewModel(),
  playerViewModel: PlayerViewModel = hiltViewModel(),
) {
  val view: View = LocalView.current
  val scope = rememberCoroutineScope()

  var pullRefreshing by remember { mutableStateOf(false) }
  val cachedItems = viewModel.libraryPager.collectAsLazyPagingItems()
  val allCachedItems by viewModel.allCachedItems.collectAsStateWithLifecycle()
  val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
  val downloadsSpace by viewModel.downloadsSpace.collectAsStateWithLifecycle()

  // The grouped Downloads tab needs the full, unpaged list to build the Author -> Series tree.
  LaunchedEffect(grouped) {
    if (grouped) {
      viewModel.fetchAllCachedItems()
    }
  }

  fun refreshContent(showPullRefreshing: Boolean) {
    scope.launch {
      if (showPullRefreshing) {
        pullRefreshing = true
      }

      val minimumTime =
        when (showPullRefreshing) {
          true -> 500L
          false -> 0L
        }

      withMinimumTime(minimumTime) {
        listOf(
          async { viewModel.fetchCachedItems() },
          async { if (grouped) viewModel.fetchAllCachedItems() },
        ).awaitAll()
      }

      pullRefreshing = false
    }
  }

  val pullRefreshState =
    rememberPullRefreshState(
      refreshing = pullRefreshing,
      onRefresh = {
        withHaptic(view) { refreshContent(showPullRefreshing = true) }
      },
    )

  Scaffold(
    topBar = {
      SettingsTopAppBar(
        title = stringResource(titleRes),
        onBack = onBack,
        showBackButton = showBackButton,
      )
    },
  ) { innerPadding ->
    Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
      downloadsSpace?.takeIf { it.bookCount > 0 }?.let { DownloadsSpaceSummary(it) }

      if (activeDownloads.isNotEmpty()) {
        DownloadingSection(activeDownloads = activeDownloads)
      }

      Box(
        modifier =
          Modifier
            .weight(1f)
            .testTag("libraryScreen")
            .pullRefresh(pullRefreshState)
            .fillMaxSize(),
      ) {
        when {
          grouped -> {
            when (allCachedItems.isEmpty()) {
              true -> {
                CachedItemsFallbackComposable()
              }

              false -> {
                GroupedCachedItemsComposable(
                  items = allCachedItems,
                  imageLoader = imageLoader,
                  viewModel = viewModel,
                  playerViewModel = playerViewModel,
                  navController = navController,
                  onChanged = { viewModel.fetchAllCachedItems() },
                )
              }
            }
          }

          cachedItems.itemCount == 0 -> {
            CachedItemsFallbackComposable()
          }

          else -> {
            CachedItemsComposable(
              cachedItems = cachedItems,
              imageLoader = imageLoader,
              viewModel = viewModel,
              playerViewModel = playerViewModel,
              onItemRemoved = { refreshContent(showPullRefreshing = false) },
            )
          }
        }

        PullRefreshIndicator(
          refreshing = pullRefreshing,
          state = pullRefreshState,
          contentColor = colorScheme.primary,
          modifier = Modifier.align(Alignment.TopCenter),
        )
      }
    }
  }
}

@Composable
private fun CachedItemsComposable(
  cachedItems: LazyPagingItems<DetailedItem>,
  imageLoader: ImageLoader,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
  onItemRemoved: () -> Unit,
) {
  val state = rememberLazyListState()
  val itemsCount by viewModel.totalCount.collectAsStateWithLifecycle()

  val showScrollbar by remember {
    derivedStateOf {
      val scrolledDown = state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0
      state.isScrollInProgress && scrolledDown
    }
  }

  val scrollbarAlpha by animateFloatAsState(
    targetValue = if (showScrollbar) 1f else 0f,
    animationSpec = tween(durationMillis = 300),
  )

  LazyColumn(
    state = state,
    modifier =
      Modifier
        .withScrollbar(
          state = state,
          color = colorScheme.onBackground.copy(alpha = scrollbarAlpha),
          totalItems = itemsCount,
        ).fillMaxSize(),
  ) {
    items(count = cachedItems.itemCount, key = { index -> cachedItems[index]?.id ?: "cached_library_item_$index" }) {
      val item = cachedItems[it] ?: return@items
      CachedItemComposable(
        book = item,
        imageLoader = imageLoader,
        viewModel = viewModel,
        playerViewModel = playerViewModel,
        onItemRemoved = onItemRemoved,
      )
    }
  }
}

@Composable
private fun CachedItemComposable(
  book: DetailedItem,
  imageLoader: ImageLoader,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
  onItemRemoved: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  var expanded by remember { mutableStateOf(false) }

  // Precompute labels here (stringResource is not available inside the semantics lambda).
  val deleteSeriesLabel = stringResource(R.string.downloads_action_delete_series)
  val deleteAuthorLabel = stringResource(R.string.downloads_action_delete_author)
  val space by viewModel.downloadsSpace.collectAsStateWithLifecycle()
  val sizeText =
    space
      ?.bytesPerBook
      ?.get(book.id)
      ?.takeIf { it > 0 }
      ?.let { Formatter.formatShortFileSize(context, it) }
  val seriesId = book.series.firstOrNull()?.id
  val authorName = book.author

  val imageRequest =
    remember(book.id) {
      ImageRequest
        .Builder(context)
        .data(BookCoverKey(book.id))
        .apply { extras[LocalOnlyKey] = true }
        .build()
    }

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) {
          // TalkBack custom actions (double-tap-and-hold): bulk-delete this series or author.
          val actions = mutableListOf<CustomAccessibilityAction>()
          if (seriesId != null) {
            actions.add(
              CustomAccessibilityAction(deleteSeriesLabel) {
                scope.launch {
                  viewModel.dropCacheForSeries(book.libraryId.orEmpty(), seriesId)
                  onItemRemoved()
                }
                true
              },
            )
          }
          if (!authorName.isNullOrBlank()) {
            actions.add(
              CustomAccessibilityAction(deleteAuthorLabel) {
                scope.launch {
                  viewModel.dropCacheForAuthor(book.libraryId.orEmpty(), authorName)
                  onItemRemoved()
                }
                true
              },
            )
          }
          if (actions.isNotEmpty()) {
            customActions = actions
          }
        }.clickable(role = Role.Button) { expanded = expanded.not() }
        .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Column {
      Row(verticalAlignment = Alignment.CenterVertically) {
        AsyncShimmeringImage(
          imageRequest = imageRequest,
          imageLoader = imageLoader,
          contentDescription = null,
          contentScale = ContentScale.FillBounds,
          modifier =
            Modifier
              .size(64.dp)
              .aspectRatio(1f)
              .clip(RoundedCornerShape(4.dp)),
          error = painterResource(R.drawable.cover_fallback),
        )

        Spacer(Modifier.width(spacing))

        Column(modifier = Modifier.weight(1f)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = book.title,
              style =
                typography.bodyMedium.copy(
                  fontWeight = FontWeight.SemiBold,
                  color = colorScheme.onBackground,
                ),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )

            Spacer(Modifier.width(4.dp))

            Icon(
              imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = colorScheme.onBackground,
            )
          }

          book
            .author
            ?.takeIf { it.isNotBlank() }
            ?.let {
              Text(
                modifier = Modifier.padding(vertical = 2.dp),
                text = it,
                style =
                  typography.bodyMedium.copy(
                    color = colorScheme.onBackground.copy(alpha = 0.6f),
                  ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

          // the space this book takes on the phone
          sizeText?.let {
            Text(
              text = it,
              style = typography.bodySmall.copy(color = colorScheme.onBackground.copy(alpha = 0.6f)),
            )
          }
        }

        Spacer(Modifier.width(spacing))

        IconButton(onClick = {
          scope
            .launch {
              dropCache(
                item = book,
                cachingModelView = viewModel,
                playerViewModel = playerViewModel,
              )

              onItemRemoved()
            }
        }) {
          Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = null,
            tint = colorScheme.onSurface,
          )
        }
      }

      if (expanded) {
        CachedItemChapterComposable(book, onItemRemoved, viewModel, playerViewModel)
      }
    }
  }
}

@Composable
private fun CachedItemChapterComposable(
  item: DetailedItem,
  onItemRemoved: () -> Unit,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
) {
  val scope = rememberCoroutineScope()

  Spacer(modifier = Modifier.height(spacing))

  val availableChapters =
    item
      .chapters
      .filter { it.available }

  availableChapters.forEachIndexed { index, chapter ->
    key(chapter.id) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(vertical = spacing / 2)
            .padding(start = chapterIndent),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(text = chapter.title, style = typography.bodyMedium)
        }

        Box(
          modifier =
            Modifier
              .size(48.dp)
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                  scope.launch {
                    dropCache(
                      item = item,
                      chapter = chapter,
                      cachingModelView = viewModel,
                      playerViewModel = playerViewModel,
                    )
                    onItemRemoved()
                  }
                },
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = null,
            tint = colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
          )
        }
      }

      if (index < availableChapters.lastIndex) {
        HorizontalDivider(
          thickness = 1.dp,
          modifier =
            Modifier.padding(
              start = chapterIndent,
              end = spacing,
            ),
        )
      }
    }
  }
}

private suspend fun dropCache(
  item: DetailedItem,
  chapter: PlayingChapter,
  cachingModelView: CachingModelView,
  playerViewModel: PlayerViewModel,
) {
  playerViewModel.book.value?.let { playingBook ->
    if (playingBook.id == item.id) {
      playerViewModel.clearPlayingBook()
    }
  }

  val isLatestChapter =
    item
      .chapters
      .filter { it.available }
      .let { it - chapter }
      .isEmpty()

  when (isLatestChapter) {
    true -> dropCache(item, cachingModelView, playerViewModel)
    false -> cachingModelView.dropCache(item, chapter)
  }
}

private suspend fun dropCache(
  item: DetailedItem,
  cachingModelView: CachingModelView,
  playerViewModel: PlayerViewModel,
) {
  playerViewModel.book.value?.let { playingBook ->
    if (playingBook.id == item.id) {
      playerViewModel.clearPlayingBook()
    }
  }

  cachingModelView.dropCache(item.id)
}

private val thumbnailSize = 64.dp
private val spacing = 16.dp
private val chapterIndent = thumbnailSize + spacing

/** The books and the space they take, above the list (read first by TalkBack). */
@Composable
private fun DownloadsSpaceSummary(space: DownloadsSpace) {
  val context = LocalContext.current
  Text(
    text =
      pluralStringResource(
        R.plurals.downloads_space_summary,
        space.bookCount,
        space.bookCount,
        Formatter.formatShortFileSize(context, space.usedBytes),
        Formatter.formatShortFileSize(context, space.freeBytes),
      ),
    style = typography.bodyMedium,
    color = colorScheme.onBackground,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
  )
}

/**
 * "Downloading" section shown at the top of the Downloads tab: for each book being downloaded,
 * its title, an exact percentage and a progress bar. Each row is merged into one node whose
 * stateDescription carries the percentage, so TalkBack announces "Title, 45%".
 */
@Composable
private fun DownloadingSection(activeDownloads: List<DownloadingItem>) {
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Text(
      text = stringResource(R.string.downloads_downloading_section),
      style = typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      modifier =
        Modifier
          .padding(vertical = 8.dp)
          .semantics { heading() },
    )

    activeDownloads.forEach { item ->
      val percent = (item.progress * 100).toInt().coerceIn(0, 100)
      val percentText = stringResource(R.string.downloads_progress_percent, percent)

      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { stateDescription = percentText },
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = item.title,
            style = typography.bodyMedium,
            maxLines = 2,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = percentText,
            style = typography.bodyMedium,
            color = colorScheme.onSurfaceVariant,
          )
        }

        LinearProgressIndicator(
          progress = { item.progress.toFloat().coerceIn(0f, 1f) },
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(top = 4.dp),
        )
      }
    }
  }
}
