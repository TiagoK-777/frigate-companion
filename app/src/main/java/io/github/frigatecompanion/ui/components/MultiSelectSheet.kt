package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class SelectOption(
    val value: String,
    val label: String,
    val icon: ImageVector? = null,
    val iconTint: Color? = null,
)

/**
 * Botão de filtro compacto: mostra "Todas" / o item escolhido / "N selecionadas".
 * [allLabel] aparece quando nada está selecionado (= sem filtro).
 */
@Composable
fun FilterButton(
    title: String,
    allLabel: String,
    options: List<SelectOption>,
    selected: Set<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = when (selected.size) {
        0 -> allLabel
        1 -> options.firstOrNull { it.value in selected }?.label ?: selected.first()
        else -> pluralStringResource(R.plurals.selected_count, selected.size, selected.size)
    }
    FilterChip(
        selected = selected.isNotEmpty(),
        onClick = onClick,
        label = {
            Text(
                stringResource(R.string.label_value, title, summary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        modifier = modifier,
    )
}

/**
 * Folha inferior com lista de seleção múltipla, busca (quando há muitas opções)
 * e botões "Todos" / "Limpar". Seleção vazia = sem filtro.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiSelectSheet(
    title: String,
    options: List<SelectOption>,
    selected: Set<String>,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit,
) {
    var draft by remember { mutableStateOf(selected) }
    var query by remember { mutableStateOf("") }
    val filtered = if (query.isBlank()) options else options.filter { it.label.contains(query, ignoreCase = true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { draft = emptySet() }) { Text(stringResource(R.string.clear)) }
            }

            if (options.size > 8) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(filtered, key = { it.value }) { option ->
                    val checked = option.value in draft
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            // toggleable + Role.Checkbox: o leitor de tela anuncia a linha toda como caixa de seleção.
                            .toggleable(value = checked, role = Role.Checkbox) {
                                draft = if (checked) draft - option.value else draft + option.value
                            }
                            .padding(horizontal = 8.dp),
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        option.icon?.let {
                            Icon(
                                it,
                                contentDescription = null,
                                tint = option.iconTint ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.nothing_found),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Text(
                    if (draft.isEmpty()) stringResource(R.string.no_filter_all) else pluralStringResource(R.plurals.selected_count, draft.size, draft.size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                )
                Button(onClick = { onApply(draft) }) { Text(stringResource(R.string.apply)) }
            }
        }
    }
}
