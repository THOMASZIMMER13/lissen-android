package org.grakovne.lissen.ui.screens.settings.advanced.cache

import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.common.withHaptic
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.ui.components.AsyncShimmeringImage
import org.grakovne.lissen.ui.components.BookCoverKey
import org.grakovne.lissen.ui.components.ImageFetcher.Companion.LocalOnlyKey
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.viewmodel.CachingModelView
import org.grakovne.lissen.viewmodel.PlayerViewModel

/** Stops playback when the book being deleted is the one currently playing. */
private fun clearPlayingIfNeeded(
  playerViewModel: PlayerViewModel,
  ids: List<String>,
) {
  playerViewModel.book.value?.let { if (it.id in ids) playerViewModel.clearPlayingBook() }
}

/** One author node of the Downloads tree, holding its series (and a "no series" bucket). */
data class DownloadsAuthorGroup(
  val authorName: String,
  val seriesGroups: List<DownloadsSeriesGroup>,
  val bookIds: List<String>,
)

/** One series node; [seriesName] is null for the standalone ("no series") bucket. */
data class DownloadsSeriesGroup(
  val key: String,
  val seriesName: String?,
  val books: List<DetailedItem>,
  val bookIds: List<String>,
  // to ask the server how many books the whole series has ("4 of 7 downloaded")
  val seriesId: String? = null,
  val libraryId: String? = null,
)

/**
 * Groups downloaded books into Author -> Series -> books, alphabetically by author and
 * series, tomes ordered by their sequence number. Standalone books land in a per-author
 * "no series" bucket that is always listed last.
 */
fun groupDownloads(
  items: List<DetailedItem>,
  unknownAuthorLabel: String,
): List<DownloadsAuthorGroup> =
  items
    .groupBy { it.author?.takeIf { name -> name.isNotBlank() } ?: unknownAuthorLabel }
    .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    .map { (authorName, authorBooks) ->
      val withSeries = authorBooks.filter { it.series.isNotEmpty() }
      val withoutSeries = authorBooks.filter { it.series.isEmpty() }

      val seriesGroups =
        withSeries
          .groupBy { it.series.first().id }
          .map { (seriesId, seriesBooks) ->
            DownloadsSeriesGroup(
              key = "$authorName|series|$seriesId",
              seriesName =
                seriesBooks
                  .first()
                  .series
                  .first()
                  .name,
              books =
                seriesBooks.sortedBy {
                  it.series
                    .firstOrNull()
                    ?.serialNumber
                    ?.toDoubleOrNull() ?: Double.MAX_VALUE
                },
              bookIds = seriesBooks.map { it.id },
              seriesId = seriesId,
              libraryId = seriesBooks.first().libraryId,
            )
          }.sortedBy { it.seriesName?.lowercase() }

      val noSeriesGroup =
        withoutSeries
          .takeIf { it.isNotEmpty() }
          ?.let { standalone ->
            DownloadsSeriesGroup(
              key = "$authorName|no-series",
              seriesName = null,
              books = standalone.sortedBy { it.title.lowercase() },
              bookIds = standalone.map { it.id },
            )
          }

      DownloadsAuthorGroup(
        authorName = authorName,
        seriesGroups = seriesGroups + listOfNotNull(noSeriesGroup),
        bookIds = authorBooks.map { it.id },
      )
    }

@Composable
fun GroupedCachedItemsComposable(
  items: List<DetailedItem>,
  imageLoader: ImageLoader,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
  navController: AppNavigationService?,
  onChanged: () -> Unit,
) {
  val unknownAuthorLabel = stringResource(R.string.downloads_unknown_author)
  val groups = remember(items) { groupDownloads(items, unknownAuthorLabel) }

  // Expansion is keyed by author name and by series key; authors start collapsed.
  val expanded = remember { mutableStateMapOf<String, Boolean>() }

  LazyColumn(modifier = Modifier.fillMaxSize()) {
    groups.forEach { author ->
      val authorExpanded = expanded[author.authorName] ?: false

      item(key = "author:${author.authorName}") {
        AuthorHeaderRow(
          author = author,
          expanded = authorExpanded,
          onToggle = { expanded[author.authorName] = authorExpanded.not() },
          viewModel = viewModel,
          playerViewModel = playerViewModel,
          onChanged = onChanged,
        )
      }

      if (authorExpanded) {
        author.seriesGroups.forEach { series ->
          val seriesExpanded = expanded[series.key] ?: false

          item(key = "series:${series.key}") {
            SeriesHeaderRow(
              series = series,
              expanded = seriesExpanded,
              onToggle = { expanded[series.key] = seriesExpanded.not() },
              viewModel = viewModel,
              playerViewModel = playerViewModel,
              onChanged = onChanged,
            )
          }

          if (seriesExpanded) {
            items(items = series.books, key = { "book:${it.id}" }) { book ->
              BookLeafRow(
                book = book,
                imageLoader = imageLoader,
                viewModel = viewModel,
                playerViewModel = playerViewModel,
                navController = navController,
                onChanged = onChanged,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AuthorHeaderRow(
  author: DownloadsAuthorGroup,
  expanded: Boolean,
  onToggle: () -> Unit,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
  onChanged: () -> Unit,
) {
  val view: View = LocalView.current
  val scope = rememberCoroutineScope()

  val expandedLabel = stringResource(R.string.a11y_expanded)
  val collapsedLabel = stringResource(R.string.a11y_collapsed)
  val deleteAuthorLabel = stringResource(R.string.downloads_action_delete_author)

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button) { withHaptic(view) { onToggle() } }
        .semantics(mergeDescendants = true) {
          heading()
          stateDescription = if (expanded) expandedLabel else collapsedLabel
          customActions =
            listOf(
              CustomAccessibilityAction(deleteAuthorLabel) {
                scope.launch {
                  clearPlayingIfNeeded(playerViewModel, author.bookIds)
                  viewModel.dropCache(author.bookIds)
                  onChanged()
                }
                true
              },
            )
        }.padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
      contentDescription = null,
      modifier = Modifier.size(24.dp),
      tint = colorScheme.onBackground,
    )
    Spacer(Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = author.authorName,
        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = colorScheme.onBackground,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      // how many of this author's books are on the phone
      Text(
        text = pluralStringResource(R.plurals.downloads_group_count, author.bookIds.size, author.bookIds.size),
        style = typography.bodySmall,
        color = colorScheme.onBackground.copy(alpha = 0.7f),
      )
    }
  }
}

@Composable
private fun SeriesHeaderRow(
  series: DownloadsSeriesGroup,
  expanded: Boolean,
  onToggle: () -> Unit,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
  onChanged: () -> Unit,
  seriesTotals: SeriesTotalsViewModel = hiltViewModel(),
) {
  val view: View = LocalView.current
  val scope = rememberCoroutineScope()

  val expandedLabel = stringResource(R.string.a11y_expanded)
  val collapsedLabel = stringResource(R.string.a11y_collapsed)
  val deleteSeriesLabel = stringResource(R.string.downloads_action_delete_series)
  val seriesTitle = series.seriesName ?: stringResource(R.string.downloads_group_no_series)
  val totals by seriesTotals.totals.collectAsStateWithLifecycle()

  LaunchedEffect(series.seriesId) {
    series.seriesId?.let { seriesTotals.request(it, series.libraryId) }
  }

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button) { withHaptic(view) { onToggle() } }
        .semantics(mergeDescendants = true) {
          stateDescription = if (expanded) expandedLabel else collapsedLabel
          // The standalone bucket is not a real series, so no bulk "delete series" action.
          if (series.seriesName != null) {
            customActions =
              listOf(
                CustomAccessibilityAction(deleteSeriesLabel) {
                  scope.launch {
                    clearPlayingIfNeeded(playerViewModel, series.bookIds)
                    viewModel.dropCache(series.bookIds)
                    onChanged()
                  }
                  true
                },
              )
          }
        }.padding(start = 44.dp, end = 16.dp)
        .padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
      contentDescription = null,
      modifier = Modifier.size(20.dp),
      tint = colorScheme.onBackground.copy(alpha = 0.8f),
    )
    Spacer(Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = seriesTitle,
        style = typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
        color = colorScheme.onBackground.copy(alpha = 0.9f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      // "4 of 7 downloaded" once the server said how many the series has, else the count
      Text(
        text =
          when (val total = series.seriesId?.let { totals[it] }) {
            null -> pluralStringResource(R.plurals.downloads_group_count, series.bookIds.size, series.bookIds.size)
            else -> stringResource(R.string.downloads_series_count_of_total, series.bookIds.size, total)
          },
        style = typography.bodySmall,
        color = colorScheme.onBackground.copy(alpha = 0.7f),
      )
    }
  }
}

@Composable
private fun BookLeafRow(
  book: DetailedItem,
  imageLoader: ImageLoader,
  viewModel: CachingModelView,
  playerViewModel: PlayerViewModel,
  navController: AppNavigationService?,
  onChanged: () -> Unit,
) {
  val view: View = LocalView.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val deleteBookLabel = stringResource(R.string.downloads_action_delete_book)
  val serialNumber = book.series.firstOrNull()?.serialNumber
  val positionText =
    serialNumber
      ?.takeIf { it.isNotBlank() }
      ?.let { stringResource(R.string.downloads_book_position, it) }

  val imageRequest =
    remember(book.id) {
      ImageRequest
        .Builder(context)
        .data(BookCoverKey(book.id))
        .apply { extras[LocalOnlyKey] = true }
        .build()
    }

  fun deleteBook() {
    scope.launch {
      clearPlayingIfNeeded(playerViewModel, listOf(book.id))
      viewModel.dropCache(book.id)
      onChanged()
    }
  }

  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button) {
          navController?.showPlayer(book.id, book.title, book.subtitle)
        }.semantics(mergeDescendants = true) {
          customActions =
            listOf(
              CustomAccessibilityAction(deleteBookLabel) {
                deleteBook()
                true
              },
            )
        }.padding(start = 72.dp, end = 8.dp)
        .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AsyncShimmeringImage(
      imageRequest = imageRequest,
      imageLoader = imageLoader,
      contentDescription = null,
      contentScale = ContentScale.FillBounds,
      modifier =
        Modifier
          .size(48.dp)
          .aspectRatio(1f)
          .clip(RoundedCornerShape(4.dp)),
      error = painterResource(R.drawable.cover_fallback),
    )

    Spacer(Modifier.width(12.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = book.title,
        style = typography.bodyMedium.copy(color = colorScheme.onBackground),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      positionText?.let {
        Text(
          text = it,
          style = typography.bodySmall.copy(color = colorScheme.onBackground.copy(alpha = 0.6f)),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    IconButton(onClick = { withHaptic(view) { deleteBook() } }) {
      Icon(
        imageVector = Icons.Outlined.Delete,
        contentDescription = deleteBookLabel,
        tint = colorScheme.onSurface,
      )
    }
  }
}
