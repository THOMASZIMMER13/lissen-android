package org.grakovne.lissen.common

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CleartextUrlTest {
  @Test
  fun `http to a public server is cleartext over the internet`() {
    assertTrue(isCleartextRemoteUrl("http://abs.example.org"))
    assertTrue(isCleartextRemoteUrl("http://abs.example.org:13378/audiobookshelf"))
    assertTrue(isCleartextRemoteUrl("http://203.0.113.10:13378"))
  }

  @Test
  fun `https is never flagged`() {
    assertFalse(isCleartextRemoteUrl("https://abs.example.org"))
  }

  @Test
  fun `private IPv4 ranges stay local`() {
    listOf(
      "http://127.0.0.1:13378",
      "http://10.0.0.5",
      "http://172.16.0.1",
      "http://172.31.255.254",
      "http://192.168.1.20:13378",
      "http://169.254.10.1",
    ).forEach { assertFalse(isCleartextRemoteUrl(it), it) }
  }

  @Test
  fun `addresses just outside the private ranges are remote`() {
    assertTrue(isCleartextRemoteUrl("http://172.32.0.1"))
    assertTrue(isCleartextRemoteUrl("http://192.169.0.1"))
    assertTrue(isCleartextRemoteUrl("http://11.0.0.1"))
  }

  @Test
  fun `a Tailscale address is already tunnelled`() {
    assertFalse(isCleartextRemoteUrl("http://100.101.102.103:13378"))
  }

  @Test
  fun `local names stay local`() {
    listOf(
      "http://localhost:13378",
      "http://nas.local",
      "http://server.lan",
      "http://abs.home.arpa",
      "http://abs.internal",
      "http://nas:13378",
    ).forEach { assertFalse(isCleartextRemoteUrl(it), it) }
  }

  @Test
  fun `IPv6 loopback, unique-local and link-local stay local; a global address does not`() {
    assertFalse(isCleartextRemoteUrl("http://[::1]:13378"))
    assertFalse(isCleartextRemoteUrl("http://[fd12:3456::1]"))
    assertFalse(isCleartextRemoteUrl("http://[fe80::1]"))
    assertTrue(isCleartextRemoteUrl("http://[2001:db8::1]"))
  }

  @Test
  fun `an address that is not a URL yet is not flagged`() {
    assertFalse(isCleartextRemoteUrl(""))
    assertFalse(isCleartextRemoteUrl("http://"))
    assertFalse(isCleartextRemoteUrl("abs.example.org"))
  }
}
