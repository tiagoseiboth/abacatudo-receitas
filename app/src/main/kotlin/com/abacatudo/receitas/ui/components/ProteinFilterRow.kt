package com.abacatudo.receitas.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors

/** Linha horizontal de filtros rápidos por tipo de proteína. */
@Composable
fun ProteinFilterRow(
    selected: ProteinType?,
    onSelect: (ProteinType?) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp),
) {
    val macroColors = LocalAbacatudoColors.current

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "ALL") {
            val isSelected = selected == null
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(null) },
                label = { Text("Todas") },
                border = if (isSelected) {
                    null
                } else {
                    BorderStroke(1.dp, macroColors.cardBorderColor)
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }

        items(
            items = ProteinType.entries,
            key = { it.name },
        ) { proteinType ->
            val isSelected = selected == proteinType
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(if (isSelected) null else proteinType) },
                label = { Text(proteinType.labelPtBr) },
                border = if (isSelected) {
                    null
                } else {
                    BorderStroke(1.dp, macroColors.cardBorderColor)
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}
