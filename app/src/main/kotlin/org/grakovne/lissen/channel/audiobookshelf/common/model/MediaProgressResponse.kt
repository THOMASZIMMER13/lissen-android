package org.grakovne.lissen.channel.audiobookshelf.common.model

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

@Keep
@JsonClass(generateAdapter = true)
data class MediaProgressResponse(
  val libraryItemId: String,
  val episodeId: String?,
  val currentTime: Double,
  val isFinished: Boolean,
  val lastUpdate: Long,
  val progress: Double,
  // the progress's own id (a UUID), needed to take it off "Continue listening"; last, with a
  // default, so existing positional constructions keep compiling
  val id: String? = null,
)
