package com.abacatudo.receitas.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/** Seção de evolução de peso (kg) e taxa opcional de gordura corporal (%). */
@Composable
fun BodyMetricsSection(
    periodLabel: String,
    latestMetric: BodyMetricEntity?,
    chartMetrics: List<BodyMetricEntity>,
    listMetrics: List<BodyMetricEntity>,
    weightDeltaKg: Double?,
    bodyFatDeltaPercent: Double?,
    defaultDate: String,
    onRecordMetric: (date: String, weightKg: Double, bodyFatPercent: Double?) -> Unit,
    onDeleteMetric: (date: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    var dialogInitialMetric by remember { mutableStateOf<BodyMetricEntity?>(null) }
    var showRecordDialog by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MonitorWeight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Peso e composição",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Janela de $periodLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                FilledTonalButton(
                    onClick = {
                        dialogInitialMetric = null
                        showRecordDialog = true
                    },
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Registrar")
                }
            }

            if (latestMetric != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricSummaryPill(
                        label = "Último peso",
                        value = "${formatPtBrDecimal(latestMetric.weightKg)} kg",
                        deltaText = weightDeltaKg?.let { formatSignedDelta(it, "kg") },
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    MetricSummaryPill(
                        label = "% Gordura",
                        value = latestMetric.bodyFatPercent?.let { "${formatPtBrDecimal(it)}%" } ?: "—",
                        deltaText = bodyFatDeltaPercent?.let { formatSignedDelta(it, "%") },
                        accentColor = macroColors.pitAccentColor,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Text(
                    text = "Nenhuma medição registrada ainda. Registre seu peso para acompanhar a evolução.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (chartMetrics.isNotEmpty()) {
                BodyMetricsTrendChart(metrics = chartMetrics)
            }

            if (listMetrics.isNotEmpty()) {
                HorizontalDivider(color = macroColors.cardBorderColor.copy(alpha = 0.65f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Medições no período",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    listMetrics.take(10).forEach { metric ->
                        BodyMetricRow(
                            metric = metric,
                            onEdit = {
                                dialogInitialMetric = metric
                                showRecordDialog = true
                            },
                            onDelete = { onDeleteMetric(metric.date) },
                        )
                    }
                }
            }
        }
    }

    if (showRecordDialog) {
        RecordBodyMetricDialog(
            initialMetric = dialogInitialMetric,
            defaultDate = defaultDate,
            onDismiss = { showRecordDialog = false },
            onConfirm = { date, weight, fat ->
                onRecordMetric(date, weight, fat)
                showRecordDialog = false
            },
        )
    }
}

@Composable
private fun MetricSummaryPill(
    label: String,
    value: String,
    deltaText: String?,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            if (deltaText != null) {
                Text(
                    text = "Variação: $deltaText",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun BodyMetricsTrendChart(metrics: List<BodyMetricEntity>) {
    val macroColors = LocalAbacatudoColors.current
    val weightColor = MaterialTheme.colorScheme.primary
    val fatColor = macroColors.pitAccentColor
    val gridColor = macroColors.cardBorderColor.copy(alpha = 0.65f)

    val weights = metrics.map { it.weightKg }
    val minWeight = weights.minOrNull() ?: 0.0
    val maxWeight = weights.maxOrNull() ?: 0.0
    val fatPoints = metrics.mapIndexedNotNull { index, item ->
        item.bodyFatPercent?.let { index to it }
    }
    val hasFatSeries = fatPoints.isNotEmpty()
    val minFat = fatPoints.minOfOrNull { it.second } ?: 0.0
    val maxFat = fatPoints.maxOfOrNull { it.second } ?: 0.0

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Máx: ${formatPtBrDecimal(maxWeight)} kg",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Mín: ${formatPtBrDecimal(minWeight)} kg",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
        ) {
            val leftPad = 10.dp.toPx()
            val rightPad = 10.dp.toPx()
            val topPad = 12.dp.toPx()
            val bottomPad = 12.dp.toPx()
            val usableWidth = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            listOf(0f, 0.5f, 1f).forEach { fraction ->
                val y = topPad + usableHeight * fraction
                drawLine(
                    color = gridColor,
                    start = Offset(leftPad, y),
                    end = Offset(size.width - rightPad, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            fun xForIndex(index: Int): Float = if (metrics.size <= 1) {
                leftPad + usableWidth / 2f
            } else {
                leftPad + (usableWidth * index.toFloat() / (metrics.size - 1).toFloat())
            }

            val weightSpan = (maxWeight - minWeight).takeIf { it > 0.05 } ?: 1.0
            val weightOffsets = metrics.mapIndexed { idx, item ->
                val normY = if (maxWeight - minWeight <= 0.05) {
                    0.5f
                } else {
                    ((item.weightKg - minWeight) / weightSpan).toFloat().coerceIn(0f, 1f)
                }
                val y = topPad + usableHeight * (1f - normY)
                Offset(xForIndex(idx), y)
            }

            if (weightOffsets.size > 1) {
                val linePath = Path().apply {
                    moveTo(weightOffsets.first().x, weightOffsets.first().y)
                    for (i in 1 until weightOffsets.size) {
                        lineTo(weightOffsets[i].x, weightOffsets[i].y)
                    }
                }
                val areaPath = Path().apply {
                    addPath(linePath)
                    lineTo(weightOffsets.last().x, topPad + usableHeight)
                    lineTo(weightOffsets.first().x, topPad + usableHeight)
                    close()
                }
                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            weightColor.copy(alpha = 0.22f),
                            weightColor.copy(alpha = 0.02f),
                        ),
                    ),
                )
                drawPath(
                    path = linePath,
                    color = weightColor,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            weightOffsets.forEach { pt ->
                drawCircle(
                    color = Color.White,
                    radius = 5.dp.toPx(),
                    center = pt,
                )
                drawCircle(
                    color = weightColor,
                    radius = 3.5.dp.toPx(),
                    center = pt,
                )
            }

            if (hasFatSeries) {
                val fatSpan = (maxFat - minFat).takeIf { it > 0.05 } ?: 1.0
                val fatOffsets = fatPoints.map { (idx, fatVal) ->
                    val normY = if (maxFat - minFat <= 0.05) {
                        0.5f
                    } else {
                        ((fatVal - minFat) / fatSpan).toFloat().coerceIn(0f, 1f)
                    }
                    val y = topPad + usableHeight * (1f - normY)
                    Offset(xForIndex(idx), y)
                }
                if (fatOffsets.size > 1) {
                    val fatPath = Path().apply {
                        moveTo(fatOffsets.first().x, fatOffsets.first().y)
                        for (i in 1 until fatOffsets.size) {
                            lineTo(fatOffsets[i].x, fatOffsets[i].y)
                        }
                    }
                    drawPath(
                        path = fatPath,
                        color = fatColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                        ),
                    )
                }
                fatOffsets.forEach { pt ->
                    drawCircle(
                        color = fatColor,
                        radius = 3.2.dp.toPx(),
                        center = pt,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatShortDatePtBr(metrics.first().date),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (metrics.size > 1) {
                Text(
                    text = formatShortDatePtBr(metrics.last().date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrendLegendDot(color = weightColor, label = "Peso (kg)")
            if (hasFatSeries) {
                TrendLegendDot(color = fatColor, label = "% Gordura")
            }
        }
    }
}

@Composable
private fun TrendLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BodyMetricRow(
    metric: BodyMetricEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = formatShortDatePtBr(metric.date),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${formatPtBrDecimal(metric.weightKg)} kg",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                metric.bodyFatPercent?.let { fat ->
                    Text(
                        text = "• ${formatPtBrDecimal(fat)}% gord.",
                        style = MaterialTheme.typography.bodySmall,
                        color = macroColors.pitAccentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Editar medição",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remover medição",
                        tint = macroColors.fatColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordBodyMetricDialog(
    initialMetric: BodyMetricEntity?,
    defaultDate: String,
    onDismiss: () -> Unit,
    onConfirm: (date: String, weightKg: Double, bodyFatPercent: Double?) -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    var selectedDate by remember(initialMetric, defaultDate) {
        mutableStateOf(
            runCatching { LocalDate.parse(initialMetric?.date ?: defaultDate) }
                .getOrElse { LocalDate.now() },
        )
    }
    var weightText by remember(initialMetric) {
        mutableStateOf(initialMetric?.weightKg?.let { formatPtBrDecimal(it) }.orEmpty())
    }
    var fatText by remember(initialMetric) {
        mutableStateOf(initialMetric?.bodyFatPercent?.let { formatPtBrDecimal(it) }.orEmpty())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialMetric == null) "Registrar peso" else "Editar medição")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(onClick = { selectedDate = selectedDate.minusDays(1) }) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Dia anterior")
                        }
                        Text(
                            text = formatFullDatePtBr(selectedDate),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(onClick = { selectedDate = selectedDate.plusDays(1) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Próximo dia")
                        }
                    }
                }

                OutlinedTextField(
                    value = weightText,
                    onValueChange = {
                        weightText = it
                        errorMessage = null
                    },
                    label = { Text("Peso (kg)") },
                    placeholder = { Text("Ex: 72,5") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = fatText,
                    onValueChange = {
                        fatText = it
                        errorMessage = null
                    },
                    label = { Text("% de gordura corporal (opcional)") },
                    placeholder = { Text("Ex: 21,0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val weight = weightText.trim().replace(',', '.').toDoubleOrNull()
                    if (weight == null || !weight.isFinite() || weight !in 20.0..400.0) {
                        errorMessage = "Informe um peso válido entre 20 e 400 kg."
                        return@Button
                    }
                    val trimmedFat = fatText.trim()
                    val fat = if (trimmedFat.isEmpty()) {
                        null
                    } else {
                        val parsedFat = trimmedFat.replace(',', '.').toDoubleOrNull()
                        if (parsedFat == null || !parsedFat.isFinite() || parsedFat !in 1.0..75.0) {
                            errorMessage = "Informe uma taxa de gordura válida entre 1% e 75%."
                            return@Button
                        }
                        parsedFat
                    }
                    onConfirm(selectedDate.toString(), weight, fat)
                },
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

private fun formatPtBrDecimal(value: Double): String =
    String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)

private fun formatSignedDelta(delta: Double, unit: String): String {
    if (abs(delta) < 0.05) return "0,0 $unit"
    val sign = if (delta > 0) "+" else "-"
    return "$sign${formatPtBrDecimal(abs(delta))} $unit"
}

private fun formatShortDatePtBr(dateStr: String): String =
    runCatching {
        val d = LocalDate.parse(dateStr)
        "%02d/%02d".format(d.dayOfMonth, d.monthValue)
    }.getOrDefault(dateStr)

private fun formatFullDatePtBr(date: LocalDate): String =
    "%02d/%02d/%04d".format(date.dayOfMonth, date.monthValue, date.year)
