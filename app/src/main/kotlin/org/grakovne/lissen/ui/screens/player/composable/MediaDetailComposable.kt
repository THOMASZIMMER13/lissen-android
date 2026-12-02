package org.grakovne.lissen.ui.screens.player.composable

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AvTimer
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import org.grakovne.lissen.R
import org.grakovne.lissen.content.progress.FinishedActionsViewModel
import org.grakovne.lissen.domain.DetailedItem
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.ui.components.LissenModalBottomSheet
import org.grakovne.lissen.ui.extensions.formatTime
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.ui.screens.player.InfoRow
import org.grakovne.lissen.viewmodel.PlayerViewModel
import org.grakovne.lissen.viewmodel.SettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDetailComposable(
  playingBook: DetailedItem?,
  onDismissRequest: () -> Unit,
  playingViewModel: PlayerViewModel,
  settingsViewModel: SettingsViewModel,
  navController: AppNavigationService,
  finishedActions: FinishedActionsViewModel = hiltViewModel(),
) {
  // The position ticks every 500 ms: only the two small pieces below that show it read it, to
  // the second, so the rest of this sheet does not recompose with it.
  val positionSeconds = remember(playingViewModel) { playingViewModel.wholeSecondPosition() }
  val totalDuration = playingBook?.chapters?.sumOf { it.duration }
  val preferredLibrary by settingsViewModel.preferredLibrary.collectAsStateWithLifecycle()
  val libraryType = playingBook?.libraryType ?: preferredLibrary?.type ?: LibraryType.UNKNOWN

  LissenModalBottomSheet(
    onDismissRequest = onDismissRequest,
    containerColor = colorScheme.surface,
    scrollable = false,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(vertical = 16.dp, horizontal = 4.dp),
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
      ) {
        val seriesItems = playingBook?.series.orEmpty()

        playingBook
          ?.title
          ?.takeIf { it.isNotEmpty() }
          ?.let {
            Text(
              text = it,
              style =
                typography.titleLarge.copy(
                  fontWeight = FontWeight.Bold,
                ),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              color = colorScheme.onSurface,
              modifier =
                when (seriesItems.isNotEmpty()) {
                  true -> Modifier
                  else -> Modifier.padding(bottom = 8.dp)
                },
            )
          }

        seriesItems.forEach { series ->
          val showSeriesBooksLabel = stringResource(R.string.a11y_show_books_of, series.name)
          val seriesLabel =
            buildString {
              append(series.name)
              series.serialNumber
                ?.takeIf(String::isNotBlank)
                ?.let { append(" #$it") }
            }

          Text(
            text = seriesLabel,
            style = typography.titleSmall,
            color = colorScheme.onBackground.copy(alpha = 0.6f),
            textDecoration = TextDecoration.Underline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
              Modifier
                .testTag("linkedSearchSeries")
                .padding(vertical = 4.dp)
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClickLabel = showSeriesBooksLabel,
                ) {
                  onDismissRequest()
                  navController.showLinkedSearch(series.name)
                }.semantics { role = Role.Button },
          )
        }

        playingBook
          ?.author
          ?.takeIf { it.isNotEmpty() }
          ?.let {
            InfoRow(
              icon = Icons.Outlined.Person,
              label = stringResource(R.string.playing_item_details_author),
              textValue = it,
              onClick = {
                onDismissRequest()
                navController.showLinkedSearch(it)
              },
              testTag = "linkedSearchAuthor",
              onClickLabel = stringResource(R.string.a11y_show_books_of, it),
            )
          }

        playingBook
          ?.narrator
          ?.takeIf { it.isNotEmpty() }
          ?.let {
            InfoRow(
              icon = Icons.Outlined.MicNone,
              label = stringResource(R.string.playing_item_details_narrator),
              textValue = it,
            )
          }

        if (libraryType == LibraryType.LIBRARY) {
          totalDuration?.let {
            InfoRow(
              icon = Icons.Filled.AvTimer,
              label = stringResource(R.string.playing_item_details_duration),
              textValue = it.toInt().formatTime(),
            )

            RemainingTimeInfoRow(
              totalDuration = it,
              positionSeconds = positionSeconds,
              initialSeconds = playingViewModel.totalPosition.value.toInt(),
            )
          }
        }

        playingBook
          ?.publisher
          ?.takeIf { it.isNotEmpty() }
          ?.let {
            InfoRow(
              icon = Icons.Outlined.Business,
              label = stringResource(R.string.playing_item_details_publisher),
              textValue = it,
            )
          }

        playingBook
          ?.year
          ?.takeIf { it.isNotEmpty() }
          ?.let {
            InfoRow(
              icon = Icons.Outlined.CalendarMonth,
              label = stringResource(R.string.playing_item_details_year),
              textValue = it,
            )
          }
      }

      // Finished / not finished for this book: buttons here, where the book's details are.
      if (playingBook != null && libraryType == LibraryType.LIBRARY) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
          TextButton(onClick = { finishedActions.markAsFinished(playingBook.id, playingBook.title) }) {
            Text(stringResource(R.string.home_action_mark_as_finished))
          }
          TextButton(onClick = { finishedActions.markAsUnfinished(playingBook.id, playingBook.title) }) {
            Text(stringResource(R.string.action_mark_as_unfinished))
          }
        }
      }

      if (null != totalDuration && libraryType == LibraryType.LIBRARY) {
        ListeningProgressDivider(
          totalDuration = totalDuration,
          positionSeconds = positionSeconds,
          initialSeconds = playingViewModel.totalPosition.value.toInt(),
        )
      } else {
        HorizontalDivider(
          modifier =
            Modifier
              .padding(vertical = 16.dp, horizontal = 16.dp)
              .alpha(0.2f),
        )
      }

      playingBook
        ?.abstract
        ?.takeIf { it.isNotEmpty() }
        ?.let {
          val html: String = it.replace("\n", "<br>")
          val spanned = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)

          Text(
            text = spanned.toString(),
            style = typography.bodyMedium.copy(lineHeight = 22.sp),
            color = colorScheme.onSurface,
            textAlign = TextAlign.Justify,
            modifier = Modifier.padding(horizontal = 16.dp),
          )
        }
    }
  }
}

/** "Time remaining", the only line of the details that follows the playback position. */
@Composable
private fun RemainingTimeInfoRow(
  totalDuration: Double,
  positionSeconds: Flow<Int>,
  initialSeconds: Int,
) {
  val position by positionSeconds.collectAsStateWithLifecycle(initialValue = initialSeconds)

  InfoRow(
    icon = Icons.Filled.HourglassEmpty,
    label = stringResource(R.string.playing_item_details_time_remaining),
    textValue = (totalDuration - position).toInt().formatTime(),
  )
}

/** The thin divider that doubles as a listening progress bar. */
@Composable
private fun ListeningProgressDivider(
  totalDuration: Double,
  positionSeconds: Flow<Int>,
  initialSeconds: Int,
) {
  val position by positionSeconds.collectAsStateWithLifecycle(initialValue = initialSeconds)

  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(vertical = 16.dp, horizontal = 16.dp)
        .height(1.dp)
        .alpha(0.3f),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(colorScheme.onSurface.copy(alpha = 0.2f)),
    )
    Box(
      modifier =
        Modifier
          .fillMaxHeight()
          .fillMaxWidth((position / totalDuration).toFloat().coerceIn(0f, 1f))
          .background(colorScheme.primary)
          .alpha(0.3f),
    )
  }
}
