package org.grakovne.lissen.ui.screens.settings.composable

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/**
 * A settings row that does something when activated: one TalkBack target with the button role
 * and an action label, so it is read "…, button, double-tap to change" rather than as plain
 * text. [onClickLabel] says what activating does (change, open, or the action itself); null
 * keeps TalkBack's generic wording, for a row whose text already names the action.
 * [enabled] = false keeps the row in TalkBack's order, read as unavailable.
 */
fun Modifier.settingsItem(
  onClickLabel: String?,
  enabled: Boolean = true,
  onClick: () -> Unit,
): Modifier =
  clickable(
    enabled = enabled,
    role = Role.Button,
    onClickLabel = onClickLabel,
    onClick = onClick,
  )
