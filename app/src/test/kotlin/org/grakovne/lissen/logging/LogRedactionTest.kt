package org.grakovne.lissen.logging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LogRedactionTest {
  @Test
  fun `the host of a URL is masked, the path is kept`() {
    assertEquals(
      "Resolved Uri: https://<server>/api/items/b1/file/f1",
      redactUrls("Resolved Uri: https://abs.example.org:13378/api/items/b1/file/f1"),
    )
  }

  @Test
  fun `http, an IP address and a query are handled`() {
    assertEquals(
      "GET http://<server>/status?x=1",
      redactUrls("GET http://192.168.1.20:13378/status?x=1"),
    )
  }

  @Test
  fun `an IPv6 address is masked whole`() {
    assertEquals("to http://<server>/api", redactUrls("to http://[fd12:3456::1]:13378/api"))
  }

  @Test
  fun `credentials written in the URL go with the host`() {
    assertEquals("https://<server>/x", redactUrls("https://admin:hunter2@abs.example.org/x"))
  }

  @Test
  fun `every URL of a line is masked, including inside an OkHttp Response`() {
    assertEquals(
      "Response{protocol=h2, code=500, message=, url=https://<server>/api/me} after https://<server>",
      redactUrls(
        "Response{protocol=h2, code=500, message=, url=https://abs.example.org/api/me} after https://abs.example.org",
      ),
    )
  }

  @Test
  fun `a line without a URL is left unchanged`() {
    val line = "2026-10-18 10:00:00.000 D/Sync: Sending 2 pending playback position(s) to the server"
    assertEquals(line, redactUrls(line))
  }
}
