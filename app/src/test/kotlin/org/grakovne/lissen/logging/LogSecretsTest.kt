package org.grakovne.lissen.logging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class LogSecretsTest {
  @Test
  fun `a token in a query string is masked, the rest kept`() {
    assertEquals("GET /api/items/b1/file?token=***&x=1", redactSecrets("GET /api/items/b1/file?token=abc.def-123&x=1"))
  }

  @Test
  fun `a bearer header and a json token are masked`() {
    assertEquals("Authorization: Bearer ***", redactSecrets("Authorization: Bearer abc.DEF_123-xyz"))
    assertEquals("""{"accessToken":"***","id":"u1"}""", redactSecrets("""{"accessToken":"secret","id":"u1"}"""))
  }

  @Test
  fun `a bare JWT is masked`() {
    val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiJ1MSJ9.c2lnbmF0dXJl"

    assertFalse(redactSecrets("refresh failed for $jwt").contains(jwt))
  }

  @Test
  fun `an ordinary line is untouched`() {
    val line = "Server address: switched to a local address"

    assertEquals(line, redactSecrets(line))
  }
}
