package org.grakovne.lissen.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.grakovne.lissen.content.LissenMediaProvider
import org.grakovne.lissen.domain.RecentBook
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences
import org.grakovne.lissen.persistence.preferences.LibraryPreferences
import javax.inject.Inject

/**
 * Backs the Home tab. For now it exposes the "continue listening" shelf and the local
 * favorites; the "new" and dedicated favorites shelves are added in a later step.
 */
@HiltViewModel
class HomeViewModel
  @Inject
  constructor(
    private val mediaChannel: LissenMediaProvider,
    private val preferences: LibraryPreferences,
    private val favoritesPreferences: FavoritesPreferences,
  ) : ViewModel() {
    private val _continueListening = MutableStateFlow<List<RecentBook>>(emptyList())
    val continueListening: StateFlow<List<RecentBook>> = _continueListening.asStateFlow()

    val favorites: Flow<Set<String>> = favoritesPreferences.favoritesFlow

    fun refresh() {
      val libraryId = preferences.getPreferredLibrary()?.id ?: return
      viewModelScope.launch {
        mediaChannel
          .fetchRecentListenedBooks(libraryId)
          .fold(
            onSuccess = { _continueListening.value = it },
            onFailure = { },
          )
      }
    }

    fun toggleFavorite(id: String) = favoritesPreferences.toggleFavorite(id)
  }
