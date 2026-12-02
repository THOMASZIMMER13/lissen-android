package org.grakovne.lissen.channel.common

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import org.grakovne.lissen.common.withSslBypass
import org.grakovne.lissen.common.withTrustedCertificates
import org.grakovne.lissen.domain.connection.ServerRequestHeader
import org.grakovne.lissen.persistence.preferences.ConnectionPreferences
import org.grakovne.lissen.persistence.preferences.SessionPreferences
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * [targetHost] is the server being signed in to, when it may not be saved yet: with the SSL
 * bypass on, it joins the hosts the bypass applies to (see [sslBypassHosts]).
 */
fun createOkHttpClient(
  requestHeaders: List<ServerRequestHeader>?,
  session: SessionPreferences,
  connection: ConnectionPreferences,
  context: Context,
  interceptors: List<Interceptor> = emptyList(),
  targetHost: String? = null,
): OkHttpClient {
  val clientCertAlias = connection.getClientCertAlias()

  var builder = OkHttpClient.Builder()

  builder =
    when (connection.getSslBypass()) {
      true -> {
        val trustedHosts =
          sslBypassHosts(
            sessionHost = session.getHost(),
            localRoutes = connection.getLocalUrls().map { it.route },
            targetHost = targetHost,
          )
        builder.withSslBypass(context, clientCertAlias, trustedHosts)
      }

      false -> {
        builder.withTrustedCertificates(context, clientCertAlias)
      }
    }

  return builder
    .apply { interceptors.forEach { addInterceptor(it) } }
    .addInterceptor(loggingInterceptor())
    .addInterceptor { chain -> authInterceptor(chain, session, requestHeaders) }
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .writeTimeout(120, TimeUnit.SECONDS)
    .build()
}

/**
 * The hosts the SSL bypass may apply to: the saved server, its local (Wi-Fi) addresses and the
 * server being signed in to, lowercased, as OkHttp reports them. Anything unparsable is left
 * out, so it keeps the normal validation.
 */
internal fun sslBypassHosts(
  sessionHost: String?,
  localRoutes: List<String>,
  targetHost: String?,
): Set<String> =
  (listOfNotNull(sessionHost, targetHost) + localRoutes)
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    // an address typed without a scheme is still the user's server
    .mapNotNull { (it.toHttpUrlOrNull() ?: "https://$it".toHttpUrlOrNull())?.host?.lowercase() }
    .toSet()

private fun loggingInterceptor() =
  HttpLoggingInterceptor().apply {
    level = HttpLoggingInterceptor.Level.NONE
  }

private fun authInterceptor(
  chain: Interceptor.Chain,
  session: SessionPreferences,
  requestHeaders: List<ServerRequestHeader>?,
): Response {
  val original: Request = chain.request()
  val requestBuilder: Request.Builder = original.newBuilder()

  val bearer = session.getAccessToken() ?: session.getToken()
  try {
    bearer?.let { requestBuilder.header("Authorization", "Bearer $it") }
  } catch (e: IllegalArgumentException) {
    Timber.w("Skipping invalid Authorization header: ${e.message}")
  }

  requestHeaders
    ?.filter { it.name.isNotEmpty() }
    ?.filter { it.value.isNotEmpty() }
    ?.forEach { header ->
      try {
        requestBuilder.header(header.name, header.value)
      } catch (e: IllegalArgumentException) {
        Timber.w("Skipping invalid header '${header.name}': ${e.message}")
      }
    }

  return chain.proceed(requestBuilder.build())
}
