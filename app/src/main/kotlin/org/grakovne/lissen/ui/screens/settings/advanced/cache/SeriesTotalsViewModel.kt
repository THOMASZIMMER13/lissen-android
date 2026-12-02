package org.grakovne.lissen.ui.screens.settings.advanced.cache

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject

/**
 * How many books each series of the Downloads tab has on the server, asked once per series
 * (at most 5 s) when its row shows: "4 of 7 downloaded". Offline, nothing is known and the row
 * says the downloaded count only.
 */
@HiltViewModel
class SeriesTotalsViewModel
  @Inject
  constructor(
    private val mediaProvider: LissenMediaProvider,
    private val preferences: LibraryPreferences,
  ) : ViewModel() {
    private val _totals = MutableStateFlow<Map<String, Int>>(emptyMap())
    val totals: StateFlow<Map<String, Int>> = _totals.asStateFlow()

    private val asked = mutableSetOf<String>()

    fun request(
      seriesId: String,
      libraryId: String?,
    ) {
      if (asked.add(seriesId).not()) return
      val library = libraryId ?: preferences.getPreferredLibrary()?.id ?: return

      viewModelScope.launch {
        val total =
          withTimeoutOrNull(TIMEOUT_MS) {
            mediaProvider.fetchSeriesItems(library, seriesId).fold({ it.size }, { null })
          }
        when (total) {
          null -> asked.remove(seriesId)
          else -> _totals.update { it + (seriesId to total) }
        }
      }
    }

    private companion object {
      const val TIMEOUT_MS = 5_000L
    }
  }
