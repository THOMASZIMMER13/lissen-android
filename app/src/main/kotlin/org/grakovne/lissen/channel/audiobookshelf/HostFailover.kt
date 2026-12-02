package org.grakovne.lissen.channel.audiobookshelf

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

/** Audiobookshelf's public /status (no token): enough to know it is an Audiobookshelf, and which version. */
@Keep
@JsonClass(generateAdapter = true)
data class ServerStatus(
  val app: String? = null,
  val serverVersion: String? = null,
)

internal fun normalizeAddress(url: String): String = url.trim().trimEnd('/')

/**
 * The addresses to try once [current] does not answer, in order: the main address, then the
 * local addresses the user saved (whatever the Wi-Fi), each once, the failing one left out.
 */
internal fun failoverCandidates(
  current: String?,
  external: String,
  locals: List<String>,
): List<String> {
  val failing = current?.let(::normalizeAddress)
  return (listOf(external) + locals)
    .map(::normalizeAddress)
    .filter { it.isNotBlank() }
    .distinct()
    .filterNot { it == failing }
}

/**
 * Whether [candidate] is the user's server: an Audiobookshelf, of the same version as the main
 * address when that is known. Checked before any request carrying the token goes there.
 */
internal fun sameServer(
  candidate: ServerStatus?,
  reference: ServerStatus?,
): Boolean {
  if (candidate == null || candidate.app.equals(AUDIOBOOKSHELF, ignoreCase = true).not()) return false
  val expected = reference?.serverVersion ?: return true
  return candidate.serverVersion == expected
}

private const val AUDIOBOOKSHELF = "audiobookshelf"
