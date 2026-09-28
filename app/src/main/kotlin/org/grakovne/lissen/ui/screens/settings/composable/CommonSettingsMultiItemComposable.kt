package org.grakovne.lissen.ui.screens.settings.composable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import org.grakovne.lissen.R
import org.grakovne.lissen.ui.components.LissenModalBottomSheet
import org.grakovne.lissen.ui.components.LissenToggle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommonSettingsMultiItemComposable(
  items: List<Pair<CommonSettingsItem, Boolean>>,
  onDismissRequest: () -> Unit,
  onItemChanged: (String, Boolean) -> Unit,
) {
  LissenModalBottomSheet(
    containerColor = colorScheme.background,
    scrollable = false,
    onDismissRequest = onDismissRequest,
    content = {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .padding(horizontal = 16.dp),
      ) {
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
          itemsIndexed(items) { index, item ->
            var isChecked by remember { mutableStateOf(item.second) }
            val onStateLabel = stringResource(R.string.a11y_on)
            val offStateLabel = stringResource(R.string.a11y_off)

            ListItem(
              headlineContent = {
                Row { Text(item.first.name) }
              },
              trailingContent = {
                // Visual only; the row's toggleable modifier drives the state and its semantics.
                LissenToggle(checked = isChecked)
              },
              modifier =
                Modifier
                  .fillMaxWidth()
                  .toggleable(
                    value = isChecked,
                    role = Role.Switch,
                    onValueChange = {
                      isChecked = it
                      onItemChanged(item.first.id, it)
                    },
                  ).semantics(mergeDescendants = true) {
                    stateDescription = if (isChecked) onStateLabel else offStateLabel
                  },
            )
            if (index < items.lastIndex) {
              HorizontalDivider()
            }
          }
        }
      }
    },
  )
}
