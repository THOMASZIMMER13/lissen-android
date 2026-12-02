package org.grakovne.lissen.content

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.grakovne.lissen.common.NetworkService
import org.grakovne.lissen.common.RunningComponent
import org.grakovne.lissen.content.cache.persistent.LocalCacheRepository
import org.grakovne.lissen.persistence.preferences.SessionPreferences
import org.grakovne.lissen.playback.service.MimeTypeProvider
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends to the server every playback position still pending locally (listened offline, or while
 * the server could not be reached), so another device resumes from the right place without this
 * one having to play again. Runs when the app starts and whenever a network becomes available,
 * whatever the force-cache preference: that option keeps the content local, while the progress
 * follows the network as soon as there is one.
 */
@Singleton
class PendingProgressSyncer
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val localCacheRepository: LocalCacheRepository,
    private val mediaProvider: LissenMediaProvider,
    private val networkService: NetworkService,
    private val sessionPreferences: SessionPreferences,
  ) : RunningComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flushLock = Mutex()

    override fun onCreate() {
      scope.launch { flush() }

      context
        .getSystemService(ConnectivityManager::class.java)
        ?.registerDefaultNetworkCallback(
          object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              scope.launch { flush() }
            }
          },
        )
    }

    /** One pass over the pending positions; concurrent triggers wait and then find less to do. */
    suspend fun flush() {
      flushLock.withLock {
        if (sessionPreferences.hasCredentials().not() || networkService.isNetworkAvailable().not()) {
          return
        }

        val pending = localCacheRepository.fetchPendingProgress()
        if (pending.isEmpty()) return

        Timber.d("Sending ${pending.size} pending playback position(s) to the server")

        pending.forEach { (itemId, progress) ->
          val outcome =
            runCatching {
              mediaProvider.pushPendingProgress(
                itemId = itemId,
                local = progress,
                deviceId = sessionPreferences.getDeviceId(),
                supportedMimeTypes = MimeTypeProvider.getSupportedMimeTypes(),
              )
            }.getOrElse { error ->
              Timber.w(error, "Pending progress of $itemId not sent")
              PendingPushOutcome.FAILED
            }

          Timber.d("Pending progress of $itemId: $outcome")
        }
      }
    }
  }
