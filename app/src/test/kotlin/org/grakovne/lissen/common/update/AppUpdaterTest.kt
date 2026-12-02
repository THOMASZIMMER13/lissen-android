package org.grakovne.lissen.common.update

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AppUpdaterTest {
  private val apk = GithubAsset(name = "Lisio.apk", downloadUrl = "https://example.org/Lisio.apk", size = 1000)

  @Test
  fun `the release of the installed commit is up to date`() {
    val release = GithubRelease(targetCommitish = "abc123", assets = listOf(apk))

    assertEquals(UpdateCheck.UpToDate, updateFrom(release, installedCommit = "ABC123"))
  }

  @Test
  fun `another commit is an update, with its apk and size`() {
    val release = GithubRelease(targetCommitish = "def456", assets = listOf(GithubAsset("notes.txt", "x"), apk))

    assertEquals(
      UpdateCheck.Available(AvailableUpdate(commit = "def456", downloadUrl = apk.downloadUrl, sizeBytes = 1000)),
      updateFrom(release, installedCommit = "abc123"),
    )
  }

  @Test
  fun `a local build is never up to date`() {
    val release = GithubRelease(targetCommitish = "def456", assets = listOf(apk))

    assertEquals(true, updateFrom(release, installedCommit = "dev") is UpdateCheck.Available)
  }

  @Test
  fun `a release without an apk or a commit is a failure, not an update`() {
    assertEquals(UpdateCheck.Failed, updateFrom(GithubRelease(targetCommitish = "def456", assets = emptyList()), "abc"))
    assertEquals(UpdateCheck.Failed, updateFrom(GithubRelease(targetCommitish = null, assets = listOf(apk)), "abc"))
  }
}
