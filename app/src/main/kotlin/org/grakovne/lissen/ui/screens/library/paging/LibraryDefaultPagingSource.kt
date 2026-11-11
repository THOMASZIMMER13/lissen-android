package org.grakovne.lissen.ui.screens.library.paging

import androidx.paging.PagingState
import kotlinx.coroutines.withTimeoutOrNull
import org.grakovne.lissen.channel.common.OperationError
import org.grakovne.lissen.channel.common.OperationResult
import org.grakovne.lissen.common.LibraryPagingException
import org.grakovne.lissen.common.LibraryPagingSource
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.LibraryEntry
import org.grakovne.lissen.persistence.preferences.LibraryPreferences

/**
 * The library, page by page. When the server is out of reach on the first page (no network, a
 * server switched off, nothing within [LIBRARY_SERVER_TIMEOUT_MS]), the downloaded books are
 * listed instead, with the same grouping, and the next pages stay on the phone too, so one list
 * never mixes both; [onOfflineChanged] tells the screen.
 */
class LibraryDefaultPagingSource(
  private val preferences: LibraryPreferences,
  private val mediaChannel: LissenMediaProvider,
  private val onOfflineChanged: (Boolean) -> Unit = {},
  onTotalCountChanged: (Int) -> Unit,
) : LibraryPagingSource<LibraryEntry>(onTotalCountChanged) {
  private var offline = false

  override fun getRefreshKey(state: PagingState<Int, LibraryEntry>) =
    state
      .anchorPosition
      ?.let { anchorPosition ->
        state
          .closestPageToPosition(anchorPosition)
          ?.prevKey
          ?.plus(1)
          ?: state.closestPageToPosition(anchorPosition)?.nextKey?.minus(1)
      }

  override suspend fun load(params: LoadParams<Int>): LoadResult<Int, LibraryEntry> {
    val libraryId =
      preferences
        .getPreferredLibrary()
        ?.id
        ?: return LoadResult.Page(emptyList(), null, null)

    val pageNumber = params.key ?: 0

    val fromServer =
      when (offline) {
        true -> {
          null
        }

        false -> {
          withTimeoutOrNull(LIBRARY_SERVER_TIMEOUT_MS) {
            mediaChannel.fetchLibrary(libraryId = libraryId, pageSize = params.loadSize, pageNumber = pageNumber)
          } ?: OperationResult.Error(OperationError.NetworkError, "No answer within ${LIBRARY_SERVER_TIMEOUT_MS}ms")
        }
      }

    val result =
      when {
        // out of reach on the first page: the downloaded books for this whole list
        fromServer is OperationResult.Error && pageNumber == 0 && fromServer.code.meansOutOfReach() -> {
          offline = true
          onOfflineChanged(true)
          mediaChannel.fetchDownloadedLibrary(libraryId = libraryId, pageSize = params.loadSize, pageNumber = pageNumber)
        }

        fromServer == null -> {
          mediaChannel.fetchDownloadedLibrary(libraryId = libraryId, pageSize = params.loadSize, pageNumber = pageNumber)
        }

        else -> {
          if (pageNumber == 0 && fromServer is OperationResult.Success) onOfflineChanged(false)
          fromServer
        }
      }

    return result.fold(
      onSuccess = { result ->
        val nextPage = if (result.items.isEmpty()) null else result.currentPage + 1
        val prevKey = if (result.currentPage == 0) null else result.currentPage - 1

        onTotalCountChanged.invoke(result.totalItems)

        LoadResult.Page(
          data = result.items,
          prevKey = prevKey,
          nextKey = nextPage,
        )
      },
      onFailure = {
        LoadResult.Error(LibraryPagingException(it.code, it.message))
      },
    )
  }
}

/** How long the library waits for the server before listing the downloaded books instead. */
internal const val LIBRARY_SERVER_TIMEOUT_MS = 5_000L

/**
 * The failures that mean the server cannot be reached (no network, refused or timed out, or a
 * reverse proxy answering for a server that is down), as opposed to a refusal such as an
 * expired session, which the downloaded books would only hide.
 */
internal fun OperationError.meansOutOfReach(): Boolean =
  when (this) {
    OperationError.NetworkError, OperationError.InternalError -> true
    else -> false
  }
