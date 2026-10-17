package org.grakovne.lissen.playback.service

import androidx.media3.common.Player
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShouldExpireAtChapterEndTest {
  @Test
  fun `the player stopping at the end of the chapter expires a chapter-end timer`() {
    assertTrue(
      shouldExpireAtChapterEnd(
        waitingForChapterEnd = true,
        playWhenReady = false,
        reason = Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM,
      ),
    )
  }

  @Test
  fun `a pause by the listener does not expire it`() {
    assertFalse(
      shouldExpireAtChapterEnd(
        waitingForChapterEnd = true,
        playWhenReady = false,
        reason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
      ),
    )
  }

  @Test
  fun `resuming never expires it`() {
    assertFalse(
      shouldExpireAtChapterEnd(
        waitingForChapterEnd = true,
        playWhenReady = true,
        reason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
      ),
    )
  }

  @Test
  fun `without a chapter-end timer the end of an item means nothing`() {
    assertFalse(
      shouldExpireAtChapterEnd(
        waitingForChapterEnd = false,
        playWhenReady = false,
        reason = Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM,
      ),
    )
  }
}
