package org.grakovne.lissen.channel.audiobookshelf

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.Keep
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.grakovne.lissen.common.NetworkService
import org.grakovne.lissen.common.moshi
import org.grakovne.lissen.domain.NetworkType
import org.grakovne.lissen.persistence.preferences.ConnectionPreferences
import org.grakovne.lissen.persistence.preferences.SessionPreferences
import org.grakovne.lissen.ui.screens.common.hasLocalNetworkPermission
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which address of the server requests go to. Usually the main address, or a local address
 * saved for the current Wi-Fi. When the address in use does not answer (no Internet, a dynamic
 * DNS or a proxy down, a local address away from home), the other known addresses are tried, the
 * first that is the same server is used until the network changes: a backup address.
 */
@Singleton
class AudiobookshelfHostProvider
  @Inject
  constructor(
    @ApplicationContext private val context: Context,
    private val session: SessionPreferences,
    private val connection: ConnectionPreferences,
    private val networkService: NetworkService,
  ) {
    // The address that answered when the usual one did not, for the network it was found on.
    private data class Failover(
      val host: Host,
      val network: String?,
    )

    @Volatile
    private var failover: Failover? = null

    // what the main address said of itself (/status), to recognize the same server elsewhere
    @Volatile
    private var referenceStatus: ServerStatus? = null

    private val failoverLock = Mutex()

    private val _failoverAddress = MutableStateFlow<String?>(null)

    /** The backup address in use (null: the usual one), shown in the connection settings. */
    val failoverAddress: StateFlow<String?> = _failoverAddress.asStateFlow()

    private val probeClient =
      OkHttpClient
        .Builder()
        .connectTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val statusAdapter = moshi.adapter(ServerStatus::class.java)

    /** The address requests go to: the backup one while it is in use on this network, else the usual one. */
    fun provideHost(): Host? {
      failover?.let { current ->
        if (current.network == currentNetworkId()) return current.host
        clearFailover("the network changed")
      }
      return usualHost()
    }

    /**
     * The address in use does not answer: tries the main address and the saved local addresses
     * (whatever the Wi-Fi), keeps the first that is the same server, and returns it; null when
     * none answers, or when the address in use answers after all (the failure was elsewhere).
     * No request carrying the token goes to an address before it is recognized.
     */
    suspend fun failover(): Host? =
      failoverLock.withLock {
        withContext(Dispatchers.IO) {
          val external = session.getHost() ?: return@withContext null
          val current = provideHost()?.url

          if (current != null && status(current) != null) {
            rememberReference(current)
            return@withContext null
          }

          val locals = connection.getLocalUrls().map { it.route }
          for (url in failoverCandidates(current, external, locals)) {
            val candidate = status(url)
            if (sameServer(candidate, referenceStatus).not()) {
              if (candidate != null) Timber.w("Server address $url is not the same server, not used")
              continue
            }

            val host = if (url == normalizeAddress(external)) Host.external(url) else Host.internal(url)
            failover = Failover(host, currentNetworkId())
            _failoverAddress.value = url
            Timber.i("Server address: switched to ${if (host.type == HostType.INTERNAL) "a local" else "the main"} address")
            return@withContext host
          }

          Timber.w("Server address: no address answers")
          null
        }
      }

    /** At launch and on a network change: the address in use is checked, a backup one taken if needed. */
    suspend fun checkReachable() {
      if (session.getHost() == null) return
      val current = provideHost()?.url ?: return
      when (withContext(Dispatchers.IO) { status(current) }) {
        null -> failover()
        else -> withContext(Dispatchers.IO) { rememberReference(current) }
      }
    }

    private fun usualHost(): Host? {
      val externalHost =
        session
          .getHost()
          ?.let(Host.Companion::external)
          ?: return null

      if (connection.getLocalUrls().isEmpty()) {
        Timber.d("Using external host, no local routes")
        return externalHost
      }

      if (networkService.getCurrentNetworkType() == NetworkType.CELLULAR) {
        Timber.d("Using external host, no WiFi connection")
        return externalHost
      }

      val currentNetwork =
        networkService
          .getCurrentWifiSSID()
          ?: return externalHost.also { Timber.d("Using external host, can't detect WiFi network") }

      return connection
        .getLocalUrls()
        .find { it.ssid.equals(currentNetwork, ignoreCase = true) }
        ?.route
        ?.takeIf { localAccessGranted(context, it) }
        ?.let(Host.Companion::internal)
        ?.also { Timber.d("Using internal host") }
        ?: externalHost.also { Timber.d("Using external host, no internal matches") }
    }

    private fun rememberReference(url: String) {
      // only the main address defines the server; a local one is checked against it
      if (normalizeAddress(url) != session.getHost()?.let(::normalizeAddress)) return
      status(url)?.let { referenceStatus = it }
    }

    private fun clearFailover(reason: String) {
      failover = null
      _failoverAddress.value = null
      Timber.i("Server address: back to the usual address ($reason)")
    }

    private fun status(url: String): ServerStatus? =
      runCatching {
        probeClient
          .newCall(Request.Builder().url("${normalizeAddress(url)}/status").build())
          .execute()
          .use { response ->
            if (response.isSuccessful.not()) return@use null
            statusAdapter.fromJson(response.body.string())
          }
      }.getOrNull()

    private fun currentNetworkId(): String? =
      runCatching {
        context
          .getSystemService(ConnectivityManager::class.java)
          ?.activeNetwork
          ?.toString()
      }.getOrNull()

    companion object {
      private const val PROBE_TIMEOUT_SECONDS = 3L

      private fun localAccessGranted(
        context: Context,
        url: String,
      ): Boolean = hasLocalNetworkPermission(context)
    }
  }

@Keep
enum class HostType {
  INTERNAL,
  EXTERNAL,
}

data class Host(
  val url: String,
  val type: HostType,
) {
  companion object {
    fun external(url: String) = Host(url, HostType.EXTERNAL)

    fun internal(url: String) = Host(url, HostType.INTERNAL)
  }
}
