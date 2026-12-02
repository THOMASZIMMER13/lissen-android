package org.grakovne.lissen.content.cache.persistent

import android.net.wifi.WifiManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WifiLockModeTest {
  @Test
  @Suppress("DEPRECATION")
  fun `up to Android 13 the high-performance lock is kept`() {
    assertEquals(WifiManager.WIFI_MODE_FULL_HIGH_PERF, wifiLockMode(29))
    assertEquals(WifiManager.WIFI_MODE_FULL_HIGH_PERF, wifiLockMode(33))
  }

  @Test
  fun `from Android 14 the low-latency lock replaces the one that no longer works`() {
    assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, wifiLockMode(34))
    assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, wifiLockMode(37))
  }
}
