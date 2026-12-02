package org.grakovne.lissen.common.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.grakovne.lissen.R
import org.grakovne.lissen.common.announcement.AnnouncementBus
import java.io.File
import javax.inject.Inject

/** Where the in-app update stands, as shown and said in Settings. */
sealed interface UpdateState {
  data object Idle : UpdateState

  data object Checking : UpdateState

  data object UpToDate : UpdateState

  data class Available(
    val update: AvailableUpdate,
  ) : UpdateState

  /** [percent] moves by quarters, so it is not said at every block. */
  data class Downloading(
    val percent: Int,
  ) : UpdateState

  data class Ready(
    val apk: File,
  ) : UpdateState

  data object Failed : UpdateState
}

@HiltViewModel
class UpdateViewModel
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val updater: AppUpdater,
    private val announcements: AnnouncementBus,
  ) : ViewModel() {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** The installed build's commit, shortened. */
    val installedCommit: String = updater.installedCommit().take(SHORT_COMMIT)

    fun check() {
      if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
      _state.value = UpdateState.Checking

      viewModelScope.launch {
        _state.value =
          when (val result = updater.check()) {
            UpdateCheck.UpToDate -> {
              announcements.announce(R.string.announcement_update_up_to_date)
              UpdateState.UpToDate
            }

            is UpdateCheck.Available -> {
              announcements.announce(R.string.announcement_update_available)
              UpdateState.Available(result.update)
            }

            UpdateCheck.Failed -> {
              announcements.announce(R.string.announcement_update_failed)
              UpdateState.Failed
            }
          }
      }
    }

    /** Downloads the new version, then hands it to the installer (or asks for the permission first). */
    fun downloadAndInstall() {
      val update = (_state.value as? UpdateState.Available)?.update ?: return
      _state.value = UpdateState.Downloading(0)

      viewModelScope.launch {
        var said = 0
        val apk =
          updater.download(update) { percent ->
            val quarter = (percent / QUARTER) * QUARTER
            if (quarter > said && quarter < 100) {
              said = quarter
              announcements.announce(R.string.announcement_update_downloading, quarter)
            }
            _state.value = UpdateState.Downloading(quarter)
          }

        when (apk) {
          null -> {
            announcements.announce(R.string.announcement_update_failed)
            _state.value = UpdateState.Available(update)
          }

          else -> {
            _state.value = UpdateState.Ready(apk)
            install()
          }
        }
      }
    }

    /** Hands the downloaded APK to Android's installer; without the permission, its settings page. */
    fun install() {
      val apk = (_state.value as? UpdateState.Ready)?.apk ?: return

      when (updater.canInstall()) {
        true -> {
          announcements.announce(R.string.announcement_update_installing)
          context.startActivity(updater.installIntent(apk))
        }

        false -> {
          announcements.announce(R.string.announcement_update_permission_needed)
          context.startActivity(updater.installPermissionIntent())
        }
      }
    }

    private companion object {
      const val SHORT_COMMIT = 7
      const val QUARTER = 25
    }
  }
