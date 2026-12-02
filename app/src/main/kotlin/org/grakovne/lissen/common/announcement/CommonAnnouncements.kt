package org.grakovne.lissen.common.announcement

import org.grakovne.lissen.R
import org.grakovne.lissen.persistence.preferences.FavoritesPreferences

/**
 * Toggles a favorite and says what happened: the custom TalkBack action alone only changes its
 * own label, which the listener does not hear.
 */
internal fun toggleFavoriteAndAnnounce(
  id: String,
  favoritesPreferences: FavoritesPreferences,
  announcements: AnnouncementBus,
) {
  val wasFavorite = favoritesPreferences.isFavorite(id)
  favoritesPreferences.toggleFavorite(id)

  announcements.announce(
    when (wasFavorite) {
      true -> R.string.announcement_favorite_removed
      false -> R.string.announcement_favorite_added
    },
  )
}
