package org.grakovne.lissen.logging

/**
 * Replaces the host part of every http(s) URL in [line] by "<server>", keeping the scheme and
 * the path: the activity log can be shared, and must not give away the address of a private
 * server. Credentials written in the URL (user:password@) go with the host. A bare host name
 * or IP address, with no scheme in front, is not recognised: log messages themselves avoid
 * those.
 */
fun redactUrls(line: String): String = URL_AUTHORITY.replace(line) { "${it.groupValues[1]}://$REDACTED_HOST" }

private const val REDACTED_HOST = "<server>"

// scheme, then the authority: a bracketed IPv6 address with its optional port, or anything up
// to the path, query, fragment, whitespace or a closing delimiter
private val URL_AUTHORITY = Regex("""(?i)\b(https?)://(?:\[[^\]\s]*](?::\d+)?|[^/\s?#"'<>(){},]+)""")
