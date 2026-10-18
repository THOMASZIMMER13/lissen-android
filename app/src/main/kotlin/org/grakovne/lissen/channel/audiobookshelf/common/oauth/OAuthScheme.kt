package org.grakovne.lissen.channel.audiobookshelf.common.oauth

// The fork's own redirect scheme: with the upstream app installed alongside, a shared
// "lissen://oauth" made Android ask which app should receive the sign-in, or hand it to the
// wrong one. Must match the intent filter in AndroidManifest.xml, and be listed in the
// server's "Allowed Mobile Redirect URIs" for OpenID sign-in.
const val AuthScheme = "lissenaccess"
const val AuthHost = "oauth"
const val AuthClient = "lissen_app"
