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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.SharedDailyResult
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
