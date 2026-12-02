package org.grakovne.lissen.ui.screens.library.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.grakovne.lissen.R

/**
 * The drop-down arrow next to the library title. With [onclick] it is its own "Switch library"
 * button; without, it is decorative because the whole title row is the button (one TalkBack
 * stop for one action instead of two).
 */
@Composable
fun LibrarySwitchComposable(onclick: (() -> Unit)? = null) {
  Spacer(modifier = Modifier.width(4.dp))

  when (onclick) {
    null -> {
      Icon(
        modifier = Modifier.minimumInteractiveComponentSize(),
        imageVector = Icons.Outlined.ArrowDropDown,
        contentDescription = null,
      )
    }

    else -> {
      Icon(
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { onclick() },
        imageVector = Icons.Outlined.ArrowDropDown,
        contentDescription = stringResource(R.string.a11y_switch_library),
      )
    }
  }
}
