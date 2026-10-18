package org.grakovne.lissen.ui.screens.settings.composable

import org.grakovne.lissen.R
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EqualizerLabelsTest {
  @Test
  fun `the usual five bands get five different range names`() {
    assertEquals(
      listOf(
        R.string.equalizer_range_bass,
        R.string.equalizer_range_low_mid,
        R.string.equalizer_range_mid,
        R.string.equalizer_range_high_mid,
        R.string.equalizer_range_treble,
      ),
      listOf(60, 230, 910, 3_600, 14_000).map(::equalizerRangeLabel),
    )
  }

  @Test
  fun `range limits`() {
    assertEquals(R.string.equalizer_range_bass, equalizerRangeLabel(149))
    assertEquals(R.string.equalizer_range_low_mid, equalizerRangeLabel(150))
    assertEquals(R.string.equalizer_range_mid, equalizerRangeLabel(500))
    assertEquals(R.string.equalizer_range_high_mid, equalizerRangeLabel(2_000))
    assertEquals(R.string.equalizer_range_treble, equalizerRangeLabel(6_000))
  }

  @Test
  fun `frequencies are shown with their unit`() {
    assertEquals("60 Hz", freqWithUnit(60))
    assertEquals("910 Hz", freqWithUnit(910))
    assertEquals("3.6 kHz", freqWithUnit(3_600))
    assertEquals("14 kHz", freqWithUnit(14_000))
  }
}
