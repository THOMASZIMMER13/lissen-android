package org.grakovne.lissen.content.cache.persistent

import org.grakovne.lissen.domain.CacheStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DownloadAnnouncerTest {
  @Test
  fun `the end of a download is announced`() {
    assertEquals(DownloadOutcome.COMPLETED, downloadOutcome(CacheStatus.Caching, CacheStatus.Completed))
    assertEquals(DownloadOutcome.COMPLETED, downloadOutcome(null, CacheStatus.Completed))
  }

  @Test
  fun `a failed download is announced`() {
    assertEquals(DownloadOutcome.FAILED, downloadOutcome(CacheStatus.Caching, CacheStatus.Error))
    assertEquals(DownloadOutcome.FAILED, downloadOutcome(null, CacheStatus.Error))
  }

  @Test
  fun `progress and cancellation are silent`() {
    assertNull(downloadOutcome(null, CacheStatus.Caching))
    assertNull(downloadOutcome(CacheStatus.Caching, CacheStatus.Caching))
    assertNull(downloadOutcome(CacheStatus.Caching, CacheStatus.Idle))
  }

  @Test
  fun `the same outcome is announced once`() {
    assertNull(downloadOutcome(CacheStatus.Completed, CacheStatus.Completed))
    assertNull(downloadOutcome(CacheStatus.Error, CacheStatus.Error))
  }
}
