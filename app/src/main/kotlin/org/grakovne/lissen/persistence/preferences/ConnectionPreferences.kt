package org.grakovne.lissen.persistence.preferences

import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import org.grakovne.lissen.channel.common.DEFAULT_USER_AGENT
import org.grakovne.lissen.common.moshi
import org.grakovne.lissen.domain.connection.LocalUrl
import org.grakovne.lissen.domain.connection.ServerRequestHeader
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConnectionPreferences
  @Inject
  constructor(
    private val store: SecurePreferenceStore,
  ) {
    val clientCertAliasFlow: Flow<String?> = store.asFlow(KEY_CLIENT_CERT_ALIAS, ::getClientCertAlias)

    fun getSslBypass(): Boolean = store.getBoolean(KEY_BYPASS_SSL, false)

    fun saveSslBypass(enabled: Boolean) = store.putBoolean(KEY_BYPASS_SSL, enabled)

    fun getClientCertAlias(): String? = store.getString(KEY_CLIENT_CERT_ALIAS)

    fun saveClientCertAlias(alias: String?) {
      when (alias) {
        null -> store.remove(KEY_CLIENT_CERT_ALIAS)
        else -> store.putString(KEY_CLIENT_CERT_ALIAS, alias)
      }
    }

    fun clearClientCertAlias() = store.remove(KEY_CLIENT_CERT_ALIAS)

    // Custom headers often carry credentials (a proxy token, a basic-auth secret): they are
    // stored encrypted, like the session tokens, and kept in memory once read since every
    // request needs them.
    private val customHeadersCache = CachedValue { loadCustomHeaders() }

    fun saveCustomHeaders(headers: List<ServerRequestHeader>) {
      store.writeSecret(KEY_CUSTOM_HEADERS_SECRET, customHeadersAdapter.toJson(headers))
      store.remove(KEY_CUSTOM_HEADERS)
      customHeadersCache.set(headers)
    }

    fun getCustomHeaders(): List<ServerRequestHeader> = customHeadersCache.get()

    /**
     * Reads the encrypted headers. Headers saved by an earlier version are in plain text: they
     * are encrypted on this first read, the encrypted copy written before the plain one is
     * removed, so an interruption at any point leaves one readable copy. If encryption fails,
     * the plain copy is kept and used as before.
     */
    private fun loadCustomHeaders(): List<ServerRequestHeader> {
      runCatching { store.readSecret(KEY_CUSTOM_HEADERS_SECRET) }
        .getOrNull()
        ?.let { return parseCustomHeaders(it) }

      val legacy = store.getString(KEY_CUSTOM_HEADERS) ?: return emptyList()

      runCatching {
        store.writeSecret(KEY_CUSTOM_HEADERS_SECRET, legacy)
        store.remove(KEY_CUSTOM_HEADERS)
      }.onFailure { Timber.w(it, "Custom headers left unencrypted: encryption failed") }

      return parseCustomHeaders(legacy)
    }

    private fun parseCustomHeaders(json: String): List<ServerRequestHeader> =
      runCatching { customHeadersAdapter.fromJson(json) }.getOrNull() ?: emptyList()

    fun saveLocalUrls(urls: List<LocalUrl>) {
      val type = Types.newParameterizedType(List::class.java, LocalUrl::class.java)
      val adapter = moshi.adapter<List<LocalUrl>>(type)
      store.putString(KEY_LOCAL_URLS, adapter.toJson(urls))
    }

    fun getLocalUrls(): List<LocalUrl> {
      val json = store.getString(KEY_LOCAL_URLS) ?: return emptyList()
      val type = Types.newParameterizedType(List::class.java, LocalUrl::class.java)
      val adapter = moshi.adapter<List<LocalUrl>>(type)
      return adapter.fromJson(json) ?: emptyList()
    }

    fun getUserAgent(): String = store.getString(KEY_USER_AGENT) ?: DEFAULT_USER_AGENT

    fun saveUserAgent(value: String) = store.putString(KEY_USER_AGENT, value)

    fun clearUserAgent() = store.remove(KEY_USER_AGENT)

    fun clear() {
      store.remove(
        listOf(
          KEY_CUSTOM_HEADERS,
          KEY_CUSTOM_HEADERS_SECRET,
          KEY_BYPASS_SSL,
          KEY_LOCAL_URLS,
          KEY_CLIENT_CERT_ALIAS,
          KEY_USER_AGENT,
        ),
      )
      customHeadersCache.invalidate()
    }

    companion object {
      private val customHeadersType =
        Types.newParameterizedType(List::class.java, ServerRequestHeader::class.java)

      private val customHeadersAdapter = moshi.adapter<List<ServerRequestHeader>>(customHeadersType)

      // plain-text key of earlier versions, only read to migrate it
      private const val KEY_CUSTOM_HEADERS = "custom_headers"
      private const val KEY_CUSTOM_HEADERS_SECRET = "custom_headers_secret"
      private const val KEY_BYPASS_SSL = "bypass_ssl"
      private const val KEY_LOCAL_URLS = "local_urls"
      private const val KEY_CLIENT_CERT_ALIAS = "client_cert_alias"
      private const val KEY_USER_AGENT = "user_agent"
    }
  }
