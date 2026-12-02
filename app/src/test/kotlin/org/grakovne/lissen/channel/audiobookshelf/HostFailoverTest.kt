package org.grakovne.lissen.channel.audiobookshelf

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HostFailoverTest {
  private val main = "https://books.example.org:8443"
  private val local = "http://192.168.1.10:13378"

  @Test
  fun `the main address fails, the local ones are tried`() {
    assertEquals(listOf(local), failoverCandidates(current = main, external = main, locals = listOf(local)))
  }

  @Test
  fun `a local address fails, the main one is tried first`() {
    val other = "http://nas.local:13378"

    assertEquals(listOf(main, other), failoverCandidates(current = local, external = main, locals = listOf(local, other)))
  }

  @Test
  fun `addresses are compared without a trailing slash, each tried once`() {
    assertEquals(listOf(local), failoverCandidates(current = "$main/", external = main, locals = listOf("$local/", local, " ")))
  }

  @Test
  fun `the same server is an Audiobookshelf of the main address' version`() {
    val reference = ServerStatus(app = "audiobookshelf", serverVersion = "2.37.1")

    assertTrue(sameServer(ServerStatus("audiobookshelf", "2.37.1"), reference))
    assertFalse(sameServer(ServerStatus("audiobookshelf", "2.20.0"), reference))
    assertFalse(sameServer(ServerStatus("jellyfin", "2.37.1"), reference))
    assertFalse(sameServer(null, reference))
    // the main address never answered yet: any Audiobookshelf the user saved
    assertTrue(sameServer(ServerStatus("audiobookshelf", "2.37.1"), null))
  }
}
