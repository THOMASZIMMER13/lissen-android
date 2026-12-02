package org.grakovne.lissen.channel.audiobookshelf

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.grakovne.lissen.common.RunningComponent
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Checks, at launch and whenever a network becomes available, that the server's address in use
 * answers, and takes a backup address of the same server when it does not, before the screens
 * ask: Home and the Library then reach the server instead of going offline.
 */
@Singleton
class HostReachabilityMonitor
  @Inject
  constructor(
    @ApplicationContext private val context: Context,
    private val hostProvider: AudiobookshelfHostProvider,
  ) : RunningComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null

    override fun onCreate() {
      check()

      runCatching {
        context
          .getSystemService(ConnectivityManager::class.java)
          ?.registerNetworkCallback(
            NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
            object : ConnectivityManager.NetworkCallback() {
              override fun onAvailable(network: Network) = check()
            },
          )
      }.onFailure { Timber.w(it, "Network changes not followed for the server address") }
    }

    // a network that comes up settles for a moment; one check per burst of changes
    private fun check() {
      pending?.cancel()
      pending =
        scope.launch {
          delay(SETTLE_MS)
          runCatching { hostProvider.checkReachable() }
            .onFailure { Timber.w(it, "Server address check failed") }
        }
    }

    private companion object {
      const val SETTLE_MS = 1_500L
    }
  }

@Module
@InstallIn(SingletonComponent::class)
interface HostReachabilityMonitorModule {
  @Binds
  @IntoSet
  fun bindHostReachabilityMonitor(monitor: HostReachabilityMonitor): RunningComponent
}
