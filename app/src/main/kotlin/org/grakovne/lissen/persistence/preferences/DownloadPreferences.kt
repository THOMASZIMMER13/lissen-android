package org.grakovne.lissen.persistence.preferences

import com.squareup.moshi.Types
import org.grakovne.lissen.common.FinishedDownloadsRetention
import org.grakovne.lissen.common.NetworkTypeAutoCache
import org.grakovne.lissen.common.moshi
import org.grakovne.lissen.domain.DownloadOption
import org.grakovne.lissen.domain.LibraryType
import org.grakovne.lissen.domain.StoragePath
import org.grakovne.lissen.domain.makeDownloadOption
import org.grakovne.lissen.domain.makeId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadPreferences
  @Inject
  constructor(
    private val store: SecurePreferenceStore,
  ) {
    fun getAutoDownloadDelayed(): Boolean = store.getBoolean(KEY_AUTO_DOWNLOAD_DELAYED, false)

    fun saveAutoDownloadDelayed(enabled: Boolean) = store.putBoolean(KEY_AUTO_DOWNLOAD_DELAYED, enabled)

    fun getAutoDownloadNetworkType(): NetworkTypeAutoCache =
      store
        .getString(KEY_PREFERRED_AUTO_DOWNLOAD_NETWORK_TYPE, NetworkTypeAutoCache.WIFI_ONLY.name)
        ?.let { runCatching { NetworkTypeAutoCache.valueOf(it) }.getOrNull() }
        ?: NetworkTypeAutoCache.WIFI_ONLY

    fun saveAutoDownloadNetworkType(networkTypeAutoCache: NetworkTypeAutoCache) =
      store.putString(KEY_PREFERRED_AUTO_DOWNLOAD_NETWORK_TYPE, networkTypeAutoCache.name)

    fun getAutoDownloadLibraryTypes(): List<LibraryType> {
      val json = store.getString(KEY_PREFERRED_AUTO_DOWNLOAD_LIBRARY_TYPE) ?: return LibraryType.meaningfulTypes
      val type = Types.newParameterizedType(List::class.java, LibraryType::class.java)
      val adapter = moshi.adapter<List<LibraryType>>(type)
      return adapter.fromJson(json) ?: LibraryType.meaningfulTypes
    }

    fun saveAutoDownloadLibraryTypes(types: List<LibraryType>) {
      val type = Types.newParameterizedType(List::class.java, LibraryType::class.java)
      val adapter = moshi.adapter<List<LibraryType>>(type)
      store.putString(KEY_PREFERRED_AUTO_DOWNLOAD_LIBRARY_TYPE, adapter.toJson(types))
    }

    fun getAutoDownloadOption(): DownloadOption? =
      store
        .getString(KEY_PREFERRED_AUTO_DOWNLOAD)
        ?.makeDownloadOption()

    fun saveAutoDownloadOption(option: DownloadOption?) =
      when (option) {
        null -> store.remove(KEY_PREFERRED_AUTO_DOWNLOAD)
        else -> store.putString(KEY_PREFERRED_AUTO_DOWNLOAD, option.makeId())
      }

    fun getFinishedDownloadsRetention(): FinishedDownloadsRetention =
      store
        .getString(KEY_FINISHED_DOWNLOADS_RETENTION, FinishedDownloadsRetention.OFF.name)
        ?.let { runCatching { FinishedDownloadsRetention.valueOf(it) }.getOrNull() }
        ?: FinishedDownloadsRetention.OFF

    fun saveFinishedDownloadsRetention(retention: FinishedDownloadsRetention) =
      store.putString(KEY_FINISHED_DOWNLOADS_RETENTION, retention.name)

    /** Finished downloaded books waiting to be removed: book id to the time it was finished. */
    fun getPendingFinishedDeletions(): Map<String, Long> =
      store
        .getString(KEY_PENDING_FINISHED_DELETIONS, null)
        .orEmpty()
        .lineSequence()
        .mapNotNull { line ->
          val id = line.substringBeforeLast('=', "")
          val finishedAt = line.substringAfterLast('=', "").toLongOrNull()
          if (id.isNotEmpty() && finishedAt != null) id to finishedAt else null
        }.toMap()

    fun savePendingFinishedDeletions(pending: Map<String, Long>) {
      store.putString(KEY_PENDING_FINISHED_DELETIONS, pending.entries.joinToString("\n") { "${it.key}=${it.value}" })
    }

    fun getDownloadChaptersCount(): Int = store.getInt(KEY_DOWNLOAD_CHAPTERS_COUNT, DEFAULT_DOWNLOAD_CHAPTERS_COUNT)

    fun saveDownloadChaptersCount(count: Int) = store.putInt(KEY_DOWNLOAD_CHAPTERS_COUNT, count)

    fun getDownloadStoragePath(): StoragePath? =
      store
        .getString(KEY_DOWNLOAD_STORAGE_PATH)
        ?.let { moshi.adapter(StoragePath::class.java).fromJson(it) }

    fun saveDownloadStoragePath(storagePath: StoragePath) =
      store.putString(
        KEY_DOWNLOAD_STORAGE_PATH,
        moshi.adapter(StoragePath::class.java).toJson(storagePath),
      )

    companion object {
      private const val KEY_AUTO_DOWNLOAD_DELAYED = "auto_download_delayed"
      private const val KEY_PREFERRED_AUTO_DOWNLOAD = "preferred_auto_download"
      private const val KEY_PREFERRED_AUTO_DOWNLOAD_NETWORK_TYPE = "preferred_auto_download_network_type"
      private const val KEY_PREFERRED_AUTO_DOWNLOAD_LIBRARY_TYPE = "preferred_auto_download_library_type"
      private const val KEY_DOWNLOAD_CHAPTERS_COUNT = "download_chapters_count"
      private const val KEY_FINISHED_DOWNLOADS_RETENTION = "finished_downloads_retention"
      private const val KEY_PENDING_FINISHED_DELETIONS = "pending_finished_deletions"
      private const val KEY_DOWNLOAD_STORAGE_PATH = "download_storage_path"
      private const val DEFAULT_DOWNLOAD_CHAPTERS_COUNT = 5
    }
  }
