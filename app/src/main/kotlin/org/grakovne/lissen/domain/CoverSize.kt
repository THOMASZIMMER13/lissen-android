package org.grakovne.lissen.domain

/**
 * The size a book cover is asked for. The server scales covers itself and keeps each size in its
 * cache, so a list does not download the original image (sometimes several megabytes).
 */
enum class CoverSize(
  val width: Int,
) {
  /** Lists, the mini player, downloads, series and authors. */
  THUMBNAIL(400),

  /** The player screen, the notification, Android Auto and widgets. */
  LARGE(1024),
}
