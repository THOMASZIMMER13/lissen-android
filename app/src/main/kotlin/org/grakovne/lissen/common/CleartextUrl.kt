package org.grakovne.lissen.common

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Whether [url] sends traffic unencrypted over the internet: http:// to a host that is not on a
 * local or private network. Only the address is looked at (no DNS lookup), so a public name
 * that happens to resolve to a private address still counts as remote: the warning stays on the
 * cautious side.
 */
fun isCleartextRemoteUrl(url: String): Boolean {
  val parsed = url.trim().toHttpUrlOrNull() ?: return false
  if (parsed.scheme != "http") return false

  return isLocalHost(parsed.host).not()
}

/**
 * Hosts whose traffic stays on a local or private network: localhost, private, link-local and
 * Tailscale (CGNAT, already tunnelled) IPv4 ranges, IPv6 loopback, unique-local and link-local,
 * the usual local name suffixes, and single-label names (such as "nas").
 */
internal fun isLocalHost(host: String): Boolean {
  val name = host.lowercase().trimEnd('.')

  return when {
    name == "localhost" || name.endsWith(".localhost") -> true
    LOCAL_SUFFIXES.any { name.endsWith(it) } -> true
    ':' in name -> isLocalIpv6(name)
    else -> ipv4Octets(name)?.let(::isPrivateIpv4) ?: ('.' !in name)
  }
}

private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home.arpa", ".internal")

private fun ipv4Octets(name: String): List<Int>? =
  name
    .split('.')
    .takeIf { it.size == 4 }
    ?.map { part -> part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null }

private fun isPrivateIpv4(octets: List<Int>): Boolean {
  val (first, second) = octets

  return first == 127 ||
    first == 10 ||
    (first == 172 && second in 16..31) ||
    (first == 192 && second == 168) ||
    (first == 169 && second == 254) ||
    (first == 100 && second in 64..127)
}

private fun isLocalIpv6(name: String): Boolean {
  val firstGroup = name.substringBefore(':')

  return name == "::1" ||
    firstGroup.startsWith("fc") ||
    firstGroup.startsWith("fd") ||
    listOf("fe8", "fe9", "fea", "feb").any { firstGroup.startsWith(it) }
}
