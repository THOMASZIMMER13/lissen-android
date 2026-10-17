package org.grakovne.lissen.channel.common

import org.grakovne.lissen.common.bypassCertificateCheck
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class SslBypassScopeTest {
  @Nested
  inner class TrustedHosts {
    @Test
    fun `the saved server, its local addresses and the server being signed in to`() {
      val hosts =
        sslBypassHosts(
          sessionHost = "https://abs.example.org:13378",
          localRoutes = listOf("http://192.168.1.20:13378", "https://nas.local"),
          targetHost = "https://new-server.example.net",
        )

      assertEquals(setOf("abs.example.org", "192.168.1.20", "nas.local", "new-server.example.net"), hosts)
    }

    @Test
    fun `hosts are lowercased and an address without a scheme still counts`() {
      assertEquals(setOf("abs.example.org"), sslBypassHosts("ABS.Example.org", emptyList(), null))
    }

    @Test
    fun `nothing configured means no host at all`() {
      assertEquals(emptySet<String>(), sslBypassHosts(null, emptyList(), null))
      assertEquals(emptySet<String>(), sslBypassHosts("  ", listOf(""), null))
    }
  }

  @Nested
  inner class Decision {
    private val trusted = setOf("abs.example.org", "192.168.1.20")

    @Test
    fun `the user's own server skips the checks`() {
      assertTrue(bypassCertificateCheck("abs.example.org", trusted))
      assertTrue(bypassCertificateCheck("ABS.example.org.", trusted))
      assertTrue(bypassCertificateCheck("192.168.1.20", trusted))
    }

    @Test
    fun `any other host keeps the normal validation`() {
      assertFalse(bypassCertificateCheck("login.identity-provider.com", trusted))
      assertFalse(bypassCertificateCheck("abs.example.org.evil.com", trusted))
    }

    @Test
    fun `an unknown host is never trusted`() {
      assertFalse(bypassCertificateCheck(null, trusted))
    }
  }
}
