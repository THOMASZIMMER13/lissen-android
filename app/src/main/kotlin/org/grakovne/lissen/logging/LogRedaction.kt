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

/**
 * Masks the secrets a message may carry: an access or refresh token in a query string or a
 * JSON field, a "Bearer" header, or a bare JWT. The log can be read on screen and shared.
 */
fun redactSecrets(line: String): String =
  line
    .replace(QUERY_SECRET) { "${it.groupValues[1]}=$REDACTED_SECRET" }
    .replace(JSON_SECRET) { "\"${it.groupValues[1]}\":\"$REDACTED_SECRET\"" }
    .replace(BEARER) { "Bearer $REDACTED_SECRET" }
    .replace(JWT, REDACTED_SECRET)

private const val REDACTED_SECRET = "***"

private val QUERY_SECRET = Regex("""(?i)\b(token|access_token|refresh_token|api_key|apikey|password)=[^&\s"']+""")
private val JSON_SECRET = Regex("""(?i)"(token|accessToken|refreshToken|access_token|refresh_token|password)"\s*:\s*"[^"]*"""")
private val BEARER = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
private val JWT = Regex("""\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
