package org.grakovne.lissen.content.cache.persistent

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.grakovne.lissen.common.RunningComponent
import org.grakovne.lissen.content.cache.common.toFileKey
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The folders left by downloads that never finished: a book is recorded as downloaded only once
 * all its files arrived, so a folder named like a book (its id's SHA-256) that no downloaded book
 * owns is the remains of an interrupted download. Nothing else (the authors' pictures) is touched.
 */
internal fun orphanFolders(
  folderNames: List<String>,
  downloadedBookIds: Set<String>,
): List<String> {
  val owned = downloadedBookIds.map { it.toFileKey() }.toSet()
  return folderNames.filter { BOOK_FOLDER.matches(it) && it !in owned }
}

private val BOOK_FOLDER = Regex("^[0-9a-fA-F]{64}$")

/**
 * At launch, once no download runs, removes the files of interrupted downloads: invisible (no
 * book owns them) but taking room on the phone. Logged.
 */
@Singleton
class OrphanDownloadsCleaner
  @Inject
  constructor(
    private val properties: OfflineBookStorageProperties,
    private val cachingManager: ContentCachingManager,
    private val registry: CachingSessionRegistry,
  ) : RunningComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
      scope.launch {
        delay(START_DELAY_MS)
        runCatching { clean() }.onFailure { Timber.w(it, "Interrupted downloads not cleaned") }
      }
    }

    internal suspend fun clean() {
      if (registry.inProgress()) return

      val root = properties.provideActiveStorage()
      val folders = root.listFiles()?.filter(File::isDirectory).orEmpty()
      val orphans = orphanFolders(folders.map { it.name }, cachingManager.provideCachedBookIds().first())
      if (orphans.isEmpty()) return

      var freed = 0L
      orphans.forEach { name ->
        val folder = File(root, name)
        val size = folder.folderSize()
        if (folder.deleteRecursively()) freed += size
      }
      Timber.i("Removed ${orphans.size} interrupted download(s), ${freed / 1024} KB freed")
    }

    private companion object {
      const val START_DELAY_MS = 15_000L
    }
  }

@Module
@InstallIn(SingletonComponent::class)
interface OrphanDownloadsCleanerModule {
  @Binds
  @IntoSet
  fun bindOrphanDownloadsCleaner(cleaner: OrphanDownloadsCleaner): RunningComponent
}
