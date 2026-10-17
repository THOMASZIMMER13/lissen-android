package org.grakovne.lissen.common.announcement

import org.grakovne.lissen.R
import org.grakovne.lissen.domain.DetailedItem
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

/** Says whether the caching service accepted the download of [item]. */
internal fun announceDownloadStart(
  item: DetailedItem,
  started: Boolean,
  announcements: AnnouncementBus,
) {
  when (started) {
    true -> announcements.announce(R.string.announcement_download_started, item.title)
    false -> announcements.announce(R.string.announcement_download_start_failed)
  }
}
