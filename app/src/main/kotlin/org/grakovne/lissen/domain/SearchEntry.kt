package org.grakovne.lissen.domain

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

/** One book of the library search index: only what can be searched and shown in a result. */
@Keep
@JsonClass(generateAdapter = true)
data class SearchEntry(
  val id: String,
  val title: String,
  val subtitle: String? = null,
  val author: String? = null,
  val narrator: String? = null,
  val series: String? = null,
)

/** One page of the library's books for the search index, with the library's total count. */
data class SearchIndexPage(
  val total: Int,
  val entries: List<SearchEntry>,
)
