package org.grakovne.lissen.channel.audiobookshelf.common.model

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

/** Body of PATCH api/me/progress/{itemId}: only the fields sent are changed. */
@Keep
@JsonClass(generateAdapter = true)
data class MediaProgressUpdateRequest(
  val isFinished: Boolean,
)
