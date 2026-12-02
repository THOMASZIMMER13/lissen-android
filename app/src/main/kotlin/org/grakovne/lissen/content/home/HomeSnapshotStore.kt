package org.grakovne.lissen.content.home

import android.content.Context
import androidx.annotation.Keep
import com.squareup.moshi.JsonClass
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.grakovne.lissen.common.moshi
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A book of a saved Home shelf: what a row shows. */
@Keep
@JsonClass(generateAdapter = true)
data class SnapshotBook(
  val id: String,
  val title: String,
  val author: String? = null,
  val subtitle: String? = null,
  val listenedPercentage: Int? = null,
  val listenedLastUpdate: Long? = null,
)

/** The last Home loaded from the server for one library. */
@Keep
@JsonClass(generateAdapter = true)
data class HomeSnapshot(
  val libraryId: String,
  val continueListening: List<SnapshotBook>,
  val newBooks: List<SnapshotBook>,
  val favorites: List<SnapshotBook>,
)

/**
 * Keeps the last Home loaded from the server, one file per library (a library id belongs to one
 * server, so to one account), so the next launch shows it at once while the server is asked.
 * A few kilobytes; written to a temporary file then renamed, so it is never half written.
 */
@Singleton
class HomeSnapshotStore
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
  ) {
    private val adapter = moshi.adapter(HomeSnapshot::class.java)

    suspend fun load(libraryId: String): HomeSnapshot? =
      withContext(Dispatchers.IO) {
        runCatching {
          file(libraryId)
            .takeIf { it.exists() }
            ?.let { adapter.fromJson(it.readText()) }
            ?.takeIf { it.libraryId == libraryId }
        }.onFailure { Timber.w(it, "Home snapshot unreadable, ignored") }
          .getOrNull()
      }

    suspend fun save(snapshot: HomeSnapshot) =
      withContext(Dispatchers.IO) {
        runCatching {
          val target = file(snapshot.libraryId)
          val temporary = File(target.parentFile, "${target.name}.tmp")
          temporary.writeText(adapter.toJson(snapshot))
          if (temporary.renameTo(target).not()) {
            target.delete()
            temporary.renameTo(target)
          }
        }.onFailure { Timber.w(it, "Home snapshot not saved") }
      }

    // the library id is a server id: only letters, digits and dashes are kept for the file name
    private fun file(libraryId: String) = File(context.filesDir, "home_snapshot_${libraryId.replace(Regex("[^A-Za-z0-9-]"), "_")}.json")
  }
