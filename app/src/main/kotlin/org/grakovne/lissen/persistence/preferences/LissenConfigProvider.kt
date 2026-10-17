package org.grakovne.lissen.persistence.preferences

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.grakovne.lissen.R
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.common.moshi
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LissenConfigProvider
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val backupManager: SettingsBackupManager,
    private val announcements: AnnouncementBus,
  ) {
    private val adapter = moshi.adapter(SettingsBackup::class.java)

    fun exportConfigFile(includeCustomHeaders: Boolean = false): File? =
      runCatching {
        File(context.cacheDir, FILE_CONFIG_NAME)
          .apply { writeText(adapter.toJson(backupManager.exportSettings(includeCustomHeaders))) }
      }.getOrNull()

    fun importConfig(json: String): Boolean {
      val backup = runCatching { adapter.fromJson(json) }.getOrNull() ?: return false
      val report = backupManager.importSettings(backup)

      if (report.sslBypassSkipped) {
        announcements.announce(R.string.announcement_ssl_bypass_not_imported)
      }

      return true
    }

    companion object {
      private const val FILE_CONFIG_NAME = "lissen-settings.json"
    }
  }
