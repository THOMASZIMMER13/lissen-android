package org.grakovne.lissen.persistence.preferences

import com.squareup.moshi.Types
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.grakovne.lissen.common.moshi
import org.grakovne.lissen.domain.connection.ServerRequestHeader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ConnectionPreferencesTest {
  private val store = mockk<SecurePreferenceStore>(relaxed = true)
  private lateinit var preferences: ConnectionPreferences

  private val headers = listOf(ServerRequestHeader(name = "X-Proxy-Token", value = "s3cret"))

  // serialized like the app does, so the header ids round-trip and lists compare equal
  private val json =
    moshi
      .adapter<List<ServerRequestHeader>>(Types.newParameterizedType(List::class.java, ServerRequestHeader::class.java))
      .toJson(headers)

  @BeforeEach
  fun setup() {
    every { store.readSecret(any()) } returns null
    every { store.getString(any()) } returns null
    preferences = ConnectionPreferences(store)
  }

  @Test
  fun `encrypted headers are read as they are`() {
    every { store.readSecret("custom_headers_secret") } returns json

    assertEquals(headers, preferences.getCustomHeaders())
    verify(exactly = 0) { store.getString("custom_headers") }
  }

  @Test
  fun `plain headers of an earlier version are encrypted before the plain copy is removed`() {
    every { store.getString("custom_headers") } returns json

    assertEquals(headers, preferences.getCustomHeaders())

    verifyOrder {
      store.writeSecret("custom_headers_secret", json)
      store.remove("custom_headers")
    }
  }

  @Test
  fun `if encryption fails the plain headers are kept and still used`() {
    every { store.getString("custom_headers") } returns json
    every { store.writeSecret(any(), any()) } throws IllegalStateException("keystore unavailable")

    assertEquals(headers, preferences.getCustomHeaders())
    verify(exactly = 0) { store.remove("custom_headers") }
  }

  @Test
  fun `headers are read once and then served from memory`() {
    every { store.readSecret("custom_headers_secret") } returns json

    preferences.getCustomHeaders()
    preferences.getCustomHeaders()

    verify(exactly = 1) { store.readSecret("custom_headers_secret") }
  }

  @Test
  fun `saving writes the encrypted copy and drops any plain one`() {
    preferences.saveCustomHeaders(headers)

    verify { store.writeSecret("custom_headers_secret", json) }
    verify { store.remove("custom_headers") }
    assertEquals(headers, preferences.getCustomHeaders())
  }

  @Test
  fun `no headers at all is an empty list`() {
    assertEquals(emptyList<ServerRequestHeader>(), preferences.getCustomHeaders())
  }
}
