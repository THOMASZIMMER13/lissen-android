package org.grakovne.lissen.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.grakovne.lissen.R
import org.grakovne.lissen.content.search.MatchField
import org.grakovne.lissen.viewmodel.ListeningFilter
import org.grakovne.lissen.viewmodel.SearchFilters

/**
 * The search filters under the field: "Downloaded" (on or off), "State: All" and "Search in:
 * Everywhere" (each opens its choices, the current one checked). A filter that narrows the
 * results is "selected" for TalkBack; "Clear filters" appears once one does.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchFiltersRow(
  filters: SearchFilters,
  // "Search in" needs the app's own search (books library); the server picks its own fields
  offerFields: Boolean,
  onChange: (SearchFilters) -> Unit,
  onClear: () -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
  ) {
    FilterChip(
      selected = filters.downloadedOnly,
      onClick = { onChange(filters.copy(downloadedOnly = filters.downloadedOnly.not())) },
      label = { Text(stringResource(R.string.search_filter_downloaded)) },
    )

    ChoiceChip(
      label = stringResource(R.string.search_filter_listening, listeningLabel(filters.listening)),
      selected = filters.listening != ListeningFilter.ALL,
      options = ListeningFilter.entries.map { it to listeningLabel(it) },
      current = filters.listening,
      onSelect = { onChange(filters.copy(listening = it)) },
    )

    if (offerFields) {
      val fields: List<MatchField?> = listOf(null, MatchField.TITLE, MatchField.AUTHOR, MatchField.SERIES, MatchField.NARRATOR)
      ChoiceChip(
        label = stringResource(R.string.search_filter_field, fieldLabel(filters.field)),
        selected = filters.field != null,
        options = fields.map { it to fieldLabel(it) },
        current = filters.field,
        onSelect = { onChange(filters.copy(field = it)) },
      )
    }

    if (filters.active) {
      TextButton(onClick = onClear) {
        Text(stringResource(R.string.search_filter_clear))
      }
    }
  }
}

/** A filter with several choices: the chip says the current one and opens the list. */
@Composable
private fun <T> ChoiceChip(
  label: String,
  selected: Boolean,
  options: List<Pair<T, String>>,
  current: T,
  onSelect: (T) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }

  Box {
    FilterChip(
      selected = selected,
      onClick = { expanded = true },
      label = { Text(label) },
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      options.forEach { (value, text) ->
        val isCurrent = value == current
        DropdownMenuItem(
          text = { Text(text) },
          onClick = {
            onSelect(value)
            expanded = false
          },
          leadingIcon =
            if (isCurrent) {
              { Icon(imageVector = Icons.Filled.Check, contentDescription = null) }
            } else {
              null
            },
          modifier = Modifier.semantics { this.selected = isCurrent },
        )
      }
    }
  }
}

@Composable
private fun listeningLabel(filter: ListeningFilter): String =
  stringResource(
    when (filter) {
      ListeningFilter.ALL -> R.string.search_listening_all
      ListeningFilter.NOT_STARTED -> R.string.search_listening_not_started
      ListeningFilter.IN_PROGRESS -> R.string.search_listening_in_progress
      ListeningFilter.FINISHED -> R.string.search_listening_finished
    },
  )

@Composable
private fun fieldLabel(field: MatchField?): String =
  stringResource(
    when (field) {
      null -> R.string.search_field_everywhere
      MatchField.TITLE -> R.string.search_field_title
      MatchField.AUTHOR -> R.string.search_field_author
      MatchField.SERIES -> R.string.search_field_series
      MatchField.NARRATOR -> R.string.search_field_narrator
      MatchField.SUBTITLE -> R.string.search_field_title
    },
  )
