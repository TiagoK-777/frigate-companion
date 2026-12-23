package io.github.frigatecompanion.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.R

/** Linha de chips que quebra em vez de rolar para o lado. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterChipRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { content() }
}

/** Botão que abre um filtro. O que está escolhido aparece em [ActiveFilterChips]. */
@Composable
fun FilterMenuChip(text: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) },
    )
}

/** Um filtro ligado e o que fazer para tirá-lo. */
class ActiveFilter(val text: String, val onRemove: () -> Unit)

/** O que está filtrando agora, um chip por filtro. Tocar no chip remove aquele filtro. */
@Composable
fun ActiveFilterChips(filters: List<ActiveFilter>, onClearAll: () -> Unit) {
    if (filters.isEmpty()) return
    FilterChipRow {
        filters.forEach { filter ->
            InputChip(
                selected = true,
                onClick = filter.onRemove,
                label = { Text(filter.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp)) },
                trailingIcon = {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.remove_filter),
                        modifier = Modifier.size(InputChipDefaults.IconSize),
                    )
                },
            )
        }
        if (filters.size > 1) {
            TextButton(onClick = onClearAll) { Text(stringResource(R.string.clear)) }
        }
    }
}

/** Nomes do que está escolhido, separados por vírgula; null = nada escolhido. */
fun selectedNames(options: List<SelectOption>, selected: Set<String>): String? =
    selected.takeIf { it.isNotEmpty() }
        ?.map { value -> options.firstOrNull { it.value == value }?.label ?: value }
        ?.sorted()
        ?.joinToString(", ")
