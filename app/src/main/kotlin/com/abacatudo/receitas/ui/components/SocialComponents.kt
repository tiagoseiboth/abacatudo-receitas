package com.abacatudo.receitas.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.FreeBreakfast
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.data.remote.RealtimeConnectionState
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SharedMealItem
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Avatar circular com carregamento assíncrono autenticado e fallback em iniciais do participante. */
@Composable
fun SocialAvatar(
    displayName: String,
    avatarPath: String?,
    avatarRevision: Int = 0,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
    isRoundedSquare: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    var bitmap by remember(avatarPath, avatarRevision) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(avatarPath, avatarRevision) {
        bitmap = null
        val path = avatarPath?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val bytes = loadAvatarBytes(path) ?: return@withContext null
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                val maxDim = max(opts.outWidth, opts.outHeight)
                val sample = if (maxDim > 512) (maxDim / 256).coerceAtLeast(1) else 1
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )?.asImageBitmap()
            }.getOrNull()
        }
        bitmap = loaded
    }

    val initials = remember(displayName) {
        displayName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifBlank { "A" }
    }

    val shape = if (isRoundedSquare) RoundedCornerShape(14.dp) else CircleShape
    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Surface(
        modifier = modifier
            .size(size)
            .clip(shape)
            .then(clickModifier),
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
    ) {
        Box(contentAlignment = Alignment.Center) {
            val img = bitmap
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            } else {
                Text(
                    text = initials,
                    style = if (size >= 56.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

/** Ícone ou foto de grupo privado. */
@Composable
fun GroupIconBadge(
    iconKey: String,
    imagePath: String?,
    avatarRevision: Int = 0,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier,
) {
    if (!imagePath.isNullOrBlank()) {
        SocialAvatar(
            displayName = iconKey,
            avatarPath = imagePath,
            avatarRevision = avatarRevision,
            loadAvatarBytes = loadAvatarBytes,
            size = size,
            isRoundedSquare = true,
            modifier = modifier,
        )
    } else {
        Surface(
            modifier = modifier.size(size),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = groupIconVector(iconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(size * 0.52f),
                )
            }
        }
    }
}

fun groupIconVector(iconKey: String): ImageVector = when (iconKey.lowercase()) {
    "fitness" -> Icons.Outlined.FitnessCenter
    "water" -> Icons.Outlined.WaterDrop
    "fire" -> Icons.Outlined.LocalFireDepartment
    "trophy" -> Icons.Outlined.EmojiEvents
    "salad" -> Icons.Outlined.Restaurant
    "run" -> Icons.AutoMirrored.Outlined.DirectionsRun
    "heart" -> Icons.Outlined.FavoriteBorder
    else -> Icons.Outlined.Spa
}

/** Indicador discreto de sincronização em tempo real e pendências offline. */
@Composable
fun RealtimeStatusChip(
    state: RealtimeConnectionState,
    isSyncing: Boolean,
    pendingCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when {
        isSyncing -> "Sincronizando..."
        pendingCount > 0 -> "$pendingCount pendente(s)"
        state == RealtimeConnectionState.CONNECTED -> "Ao vivo"
        state == RealtimeConnectionState.CONNECTING || state == RealtimeConnectionState.RECONNECTING -> "Conectando..."
        else -> "Offline / Cache"
    }
    val icon = when {
        isSyncing -> Icons.Outlined.Sync
        state == RealtimeConnectionState.CONNECTED && pendingCount == 0 -> Icons.Outlined.CloudDone
        else -> Icons.Outlined.CloudOff
    }
    val container = when {
        state == RealtimeConnectionState.CONNECTED && pendingCount == 0 ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        pendingCount > 0 -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Gráfico nativo em Compose Canvas comparando os participantes ativos no grupo com base em dados reais. */
@Composable
fun GroupComparisonBarChart(
    rows: List<MemberRankingRow>,
    criterion: RankingCriterion,
    modifier: Modifier = Modifier,
) {
    val activeRows = remember(rows) { rows.filter { it.hasRealData }.take(8) }
    if (activeRows.isEmpty()) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        ) {
            Text(
                text = "Nenhum participante possui registros reais neste período ainda.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
            )
        }
        return
    }

    val barColor = MaterialTheme.colorScheme.primary
    val topBarColor = LocalAbacatudoColors.current.pitAccentColor
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

    val maxVal = remember(activeRows, criterion) {
        val rawMax = activeRows.maxOfOrNull { rowValueForCriterion(it, criterion) } ?: 1.0
        max(1.0, rawMax)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        activeRows.forEachIndexed { index, row ->
            val value = rowValueForCriterion(row, criterion).coerceAtLeast(0.0)
            val fraction = (value / maxVal).toFloat().coerceIn(0.04f, 1f)
            val valueLabel = formatCriterionValue(row, criterion)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${row.rank ?: "-"}º ${row.member.profile.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = valueLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp),
                ) {
                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(color = trackColor, cornerRadius = radius)
                    drawRoundRect(
                        color = if (index == 0) topBarColor else barColor,
                        size = Size(width = size.width * fraction, height = size.height),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}

/** Gráfico nativo em Compose Canvas mostrando evolução diária real da aderência (%) de um participante. */
@Composable
fun MemberEvolutionLineChart(
    results: List<SharedDailyResult>,
    modifier: Modifier = Modifier,
) {
    val points = remember(results) {
        results.filter { it.adherencePercent != null }
            .sortedBy { it.resultDate }
            .takeLast(14)
    }
    if (points.isEmpty()) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ) {
            Text(
                text = "Sem registros de aderência avaliados para gráfico.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }
        return
    }

    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val pointFill = MaterialTheme.colorScheme.surface

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Aderência às metas (%)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Média ${points.mapNotNull { it.adherencePercent }.average().roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            val w = size.width
            val h = size.height
            drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1.dp.toPx())

            val coords = points.mapIndexed { idx, item ->
                val x = if (points.size == 1) w / 2f else (idx.toFloat() / (points.size - 1)) * w
                val pct = ((item.adherencePercent ?: 0.0).coerceIn(0.0, 100.0) / 100.0).toFloat()
                val y = h - (pct * h)
                Offset(x, y)
            }

            if (coords.size >= 2) {
                val path = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 1 until coords.size) {
                        lineTo(coords[i].x, coords[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = lineColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            coords.forEach { pt ->
                drawCircle(color = lineColor, radius = 5.dp.toPx(), center = pt)
                drawCircle(color = pointFill, radius = 2.5.dp.toPx(), center = pt)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatShortDateBr(points.first().resultDate),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatShortDateBr(points.last().resultDate),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun rowValueForCriterion(row: MemberRankingRow, criterion: RankingCriterion): Double = when (criterion) {
    RankingCriterion.BEST_RESULT -> row.bestDayAdherencePercent ?: 0.0
    RankingCriterion.ACCUMULATED -> row.totalGoalsMet.toDouble()
    RankingCriterion.EVOLUTION -> (row.evolutionDeltaPercent ?: 0.0).coerceAtLeast(0.0)
    RankingCriterion.RECORD_COUNT -> row.loggedDaysCount.toDouble()
}

fun formatCriterionValue(row: MemberRankingRow, criterion: RankingCriterion): String = when (criterion) {
    RankingCriterion.BEST_RESULT -> buildString {
        append("${row.bestStreakDays}d seq.")
        row.bestDayAdherencePercent?.let { append(" • melhor ${it.roundToInt()}%") }
    }
    RankingCriterion.ACCUMULATED -> buildString {
        append("${row.totalGoalsMet} meta(s)")
        row.averageAdherencePercent?.let { append(" • ${it.roundToInt()}% méd.") }
    }
    RankingCriterion.EVOLUTION -> {
        val delta = row.evolutionDeltaPercent
        if (delta == null) {
            row.averageAdherencePercent?.let { "${it.roundToInt()}% méd." } ?: "Sem base anterior"
        } else {
            val sign = if (delta >= 0) "+" else ""
            String.format(Locale.forLanguageTag("pt-BR"), "%s%.0f p.p.", sign, delta)
        }
    }
    RankingCriterion.RECORD_COUNT -> "${row.loggedDaysCount} dia(s) (${row.totalMealEntries} ref.)"
}

fun formatShortDateBr(isoDate: String): String = runCatching {
    LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("dd/MM"))
}.getOrDefault(isoDate)

fun formatRelativeEpochPtBr(epochMs: Long): String {
    if (epochMs <= 0L) return "Recente"
    val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "Agora mesmo"
        diffSec < 3600 -> "Há ${diffSec / 60} min"
        diffSec < 86_400 -> "Há ${diffSec / 3600} h"
        else -> runCatching {
            Instant.ofEpochMilli(epochMs)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        }.getOrDefault("Recente")
    }
}

fun socialMealIcon(mealType: MealType): ImageVector = when (mealType) {
    MealType.BREAKFAST -> Icons.Outlined.FreeBreakfast
    MealType.LUNCH -> Icons.Outlined.LunchDining
    MealType.DINNER -> Icons.Outlined.DinnerDining
    MealType.SNACKS -> Icons.Outlined.Restaurant
}

/** Formata resumo compacto dos totais não nulos compartilhados em um dia. */
fun formatSharedDailyTotalsLine(result: SharedDailyResult): String = buildList {
    result.kcalConsumed?.let { add("$it kcal") }
    result.proteinConsumedG?.let { add("${it.roundToInt()}g prot") }
    result.waterConsumedMl?.let { add("${it} ml água") }
}.joinToString(" • ")

/** Lista agrupada das refeições reais registradas (café da manhã, almoço, jantar e lanches). */
@Composable
fun DailyMealsBreakdownSection(
    meals: List<SharedMealItem>,
    filterMealType: MealType? = null,
    modifier: Modifier = Modifier,
) {
    val grouped = remember(meals, filterMealType) {
        val visible = if (filterMealType == null) meals else meals.filter { it.mealType == filterMealType }
        val byType = visible.groupBy { it.mealType }
        MealType.entries.mapNotNull { type ->
            val items = byType[type].orEmpty()
            if (items.isEmpty()) null else type to items
        }
    }
    if (grouped.isEmpty()) return

    val dividerColor = LocalAbacatudoColors.current.cardBorderColor.copy(alpha = 0.5f)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        grouped.forEach { (mealType, items) ->
            val groupKcal = if (items.any { it.kcal != null }) {
                items.sumOf { it.kcal ?: 0 }
            } else {
                null
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = socialMealIcon(mealType),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = mealType.labelPtBr,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (groupKcal != null) {
                        Text(
                            text = "$groupKcal kcal",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        items.forEachIndexed { idx, item ->
                            val subtitle = buildList {
                                if (item.quantityLabel.isNotBlank()) add(item.quantityLabel)
                                item.proteinG?.let { add("P ${it.roundToInt()}g") }
                                item.carbsG?.let { add("C ${it.roundToInt()}g") }
                                item.fatG?.let { add("G ${it.roundToInt()}g") }
                            }.joinToString(" • ")

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (item.kcal != null) {
                                    Text(
                                        text = "${item.kcal} kcal",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (idx < items.lastIndex) {
                                HorizontalDivider(color = dividerColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Modal completo com histórico de refeições reais compartilhadas por um amigo/participante. */
@Composable
fun UserSharedMealsDialog(
    displayName: String,
    avatarPath: String?,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    sharesResultsEnabled: Boolean,
    sharesMealsEnabled: Boolean,
    recentResults: List<SharedDailyResult>,
    initialDate: String? = null,
    onDismiss: () -> Unit,
) {
    val resultsDesc = remember(recentResults) {
        recentResults.sortedByDescending { it.resultDate }
    }
    val resultsWithMeals = remember(resultsDesc) {
        resultsDesc.filter { it.meals.isNotEmpty() }
    }
    val defaultDate = remember(resultsWithMeals, initialDate) {
        initialDate?.takeIf { d -> resultsWithMeals.any { it.resultDate == d } }
            ?: resultsWithMeals.firstOrNull()?.resultDate
            ?: ""
    }
    var selectedDate by remember(displayName, defaultDate) { mutableStateOf(defaultDate) }
    var selectedMealType by remember(displayName, defaultDate) { mutableStateOf<MealType?>(null) }

    val selectedDayResult = remember(resultsWithMeals, selectedDate) {
        resultsWithMeals.firstOrNull { it.resultDate == selectedDate } ?: resultsWithMeals.firstOrNull()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SocialAvatar(
                    displayName = displayName,
                    avatarPath = avatarPath,
                    avatarRevision = avatarRevision,
                    loadAvatarBytes = loadAvatarBytes,
                    size = 38.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Refeições de $displayName",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Cardápio diário compartilhado",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    !sharesResultsEnabled || !sharesMealsEnabled -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "$displayName optou por não compartilhar os detalhes das refeições ingeridas.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    resultsWithMeals.isEmpty() -> {
                        val hasNumericResults = resultsDesc.any { it.mealEntryCount > 0 || it.kcalConsumed != null }
                        Text(
                            text = if (hasNumericResults) {
                                "$displayName já compartilhou os totais nutricionais, mas os itens detalhados aparecerão após a próxima sincronização na versão atualizada."
                            } else {
                                "Nenhuma refeição detalhada registrada por $displayName recentemente."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    else -> {
                        if (resultsWithMeals.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(resultsWithMeals, key = { it.resultDate }) { day ->
                                    FilterChip(
                                        selected = selectedDayResult?.resultDate == day.resultDate,
                                        onClick = {
                                            selectedDate = day.resultDate
                                            selectedMealType = null
                                        },
                                        label = { Text(formatShortDateBr(day.resultDate)) },
                                    )
                                }
                            }
                        }

                        selectedDayResult?.let { day ->
                            val presentTypes = remember(day) {
                                val presentSet = day.meals.map { it.mealType }.toSet()
                                MealType.entries.filter { it in presentSet }
                            }
                            if (presentTypes.size > 1) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item {
                                        FilterChip(
                                            selected = selectedMealType == null,
                                            onClick = { selectedMealType = null },
                                            label = { Text("Todas (${day.meals.size})") },
                                        )
                                    }
                                    items(presentTypes, key = { it.name }) { mealType ->
                                        FilterChip(
                                            selected = selectedMealType == mealType,
                                            onClick = { selectedMealType = mealType },
                                            label = { Text(mealType.labelPtBr) },
                                        )
                                    }
                                }
                            }

                            val totalsLine = formatSharedDailyTotalsLine(day)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Dia ${formatShortDateBr(day.resultDate)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (totalsLine.isNotBlank()) {
                                    Text(
                                        text = totalsLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            DailyMealsBreakdownSection(
                                meals = day.meals,
                                filterMealType = selectedMealType,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}
