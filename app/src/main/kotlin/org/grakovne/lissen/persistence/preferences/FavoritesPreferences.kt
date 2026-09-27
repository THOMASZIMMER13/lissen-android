package org.grakovne.lissen.persistence.preferences

import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import org.grakovne.lissen.common.moshi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local (on-device) list of favorite book ids. Audiobookshelf has no native "favorites"
 * concept, so favorites are stored locally as a JSON array of ids in the secure preference
 * store. Exposed as a [Flow] so the UI updates as favorites change.
 */
@Singleton
class FavoritesPreferences
  @Inject
  constructor(
    private val store: SecurePreferenceStore,
  ) {
    private val adapter =
      moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java),
      )

    val favoritesFlow: Flow<Set<String>> = store.asFlow(KEY_FAVORITES) { getFavorites() }

    fun getFavorites(): Set<String> {
      val json = store.getString(KEY_FAVORITES) ?: return emptySet()
      return runCatching { adapter.fromJson(json)?.toSet() }.getOrNull() ?: emptySet()
    }

    fun isFavorite(id: String): Boolean = getFavorites().contains(id)

    /** Adds [id] to favorites if absent, otherwise removes it. */
    fun toggleFavorite(id: String) {
      val current = getFavorites().toMutableSet()
      if (!current.add(id)) {
        current.remove(id)
      }
      store.putString(KEY_FAVORITES, adapter.toJson(current.toList()))
    }

    companion object {
      private const val KEY_FAVORITES = "favorite_book_ids"
    }
  }
