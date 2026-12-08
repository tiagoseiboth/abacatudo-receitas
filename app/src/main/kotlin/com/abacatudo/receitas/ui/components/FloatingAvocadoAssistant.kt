package com.abacatudo.receitas.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.R
import com.abacatudo.receitas.data.remote.HealthyTipsResult
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Estado de interface do assistente nutricional flutuante do Abacatudo. */
data class AvocadoAssistantUiState(
    val isExpanded: Boolean = false,
    val isLoading: Boolean = false,
    val tips: HealthyTipsResult? = null,
    val cachedUpdatedAt: Long? = null,
    val errorMessage: String? = null,
    val errorKind: RemoteErrorKind? = null,
)

/** Botão flutuante com o mascote Abacate e balão de fala expansível para dicas com Gemini. */
@Composable
fun FloatingAvocadoAssistant(
    state: AvocadoAssistantUiState,
    isOnline: Boolean,
    onToggleBubble: () -> Unit,
    onGenerateOrRefreshTips: () -> Unit,
    onDismissBubble: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "AvocadoFloatTransition")
    val verticalOffsetDp by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "AvocadoFloatOffset",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
    ) {
        AnimatedVisibility(
            visible = state.isExpanded,
            enter = fadeIn(tween(200)) + expandVertically(
                animationSpec = tween(220),
                expandFrom = Alignment.Bottom,
            ),
            exit = fadeOut(tween(160)) + shrinkVertically(
                animationSpec = tween(180),
                shrinkTowards = Alignment.Bottom,
            ),
        ) {
            Column(horizontalAlignment = Alignment.End) {
                SpeechBubbleCard(
                    state = state,
                    isOnline = isOnline,
                    onGenerateOrRefreshTips = onGenerateOrRefreshTips,
                    onDismissBubble = onDismissBubble,
                )
                SpeechBubblePointer(
                    modifier = Modifier.padding(end = 22.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .offset(y = verticalOffsetDp.dp)
                .size(66.dp),
        ) {
            val buttonDescription = if (state.isExpanded) {
                "Recolher dicas do Abacatudo"
            } else {
                "Abrir dicas do Abacatudo"
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = buttonDescription }
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleBubble),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.mascote_abacate),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .clip(CircleShape),
                )
            }

            // Badge discreto indicando dicas em cache ou disponibilidade online
            val badgeColor = when {
                state.tips != null -> MaterialTheme.colorScheme.primary
                isOnline -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (state.tips != null) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = "Dicas disponíveis offline",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeechBubbleCard(
    state: AvocadoAssistantUiState,
    isOnline: Boolean,
    onGenerateOrRefreshTips: () -> Unit,
    onDismissBubble: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, borderColor),
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(min = 260.dp, max = 336.dp)
            .fillMaxWidth(0.92f),
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Dicas do Abacatudo",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(
                    onClick = onDismissBubble,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Fechar balão de dicas",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(
                color = macroColors.cardBorderColor,
                modifier = Modifier.padding(end = 6.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    state.isLoading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "Analisando sua receita...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    state.tips != null -> {
                        if (state.errorMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = state.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }

                        TipsContent(
                            tips = state.tips,
                            cachedUpdatedAt = state.cachedUpdatedAt,
                            isOnline = isOnline,
                            onRefresh = onGenerateOrRefreshTips,
                        )
                    }

                    !isOnline || state.errorMessage != null -> {
                        OfflineOrErrorState(
                            isOnline = isOnline,
                            errorMessage = state.errorMessage,
                            errorKind = state.errorKind,
                            onRetry = onGenerateOrRefreshTips,
                        )
                    }

                    else -> {
                        Text(
                            text = "Oi! Posso analisar os ingredientes desta receita e sugerir trocas mais leves e combinações equilibradas para a sua meta.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Button(
                            onClick = onGenerateOrRefreshTips,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Gerar Dicas com Gemini")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TipsContent(
    tips: HealthyTipsResult,
    cachedUpdatedAt: Long?,
    isOnline: Boolean,
    onRefresh: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = tips.resumoEquilibrio,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(10.dp),
        )
    }

    if (tips.sugestoesMaisSaudavel.isNotEmpty()) {
        Text(
            text = "Trocas mais saudáveis",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tips.sugestoesMaisSaudavel.forEach { swap ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = swap.suggestion,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (swap.calorieImpact.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = macroColors.proteinColor.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = swap.calorieImpact,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = macroColors.proteinColor,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (tips.combinacoesSaudaveis.isNotEmpty()) {
        Text(
            text = "Combinações saudáveis",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            tips.combinacoesSaudaveis.forEach { pairing ->
                Text(
                    text = "• $pairing",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    HorizontalDivider(color = macroColors.cardBorderColor)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val dateText = cachedUpdatedAt?.let { formatBrazilianDateTime(it) } ?: "Em cache"
        Text(
            text = if (isOnline) {
                "Atualizado em $dateText"
            } else {
                "Atualizado em $dateText (offline)"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        TextButton(
            onClick = onRefresh,
            enabled = isOnline,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Atualizar")
        }
    }
}

@Composable
private fun OfflineOrErrorState(
    isOnline: Boolean,
    errorMessage: String?,
    errorKind: RemoteErrorKind?,
    onRetry: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!isOnline || errorKind == RemoteErrorKind.OFFLINE) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = errorMessage ?: "Você está sem conexão no momento. As dicas do Gemini serão geradas assim que houver internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val alreadyMentionsProfile = errorMessage?.contains("Perfil", ignoreCase = true) == true
            if (!alreadyMentionsProfile) {
                Text(
                    text = "Se precisar configurar sua chave gratuita da API do Gemini, acesse a aba Perfil.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val canRetry = isOnline &&
        errorKind != RemoteErrorKind.MISSING_API_KEY &&
        errorKind != RemoteErrorKind.INVALID_API_KEY &&
        errorKind != RemoteErrorKind.OFFLINE

    if (canRetry) {
        OutlinedButton(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Tentar novamente")
        }
    }
}

@Composable
private fun SpeechBubblePointer(
    modifier: Modifier = Modifier,
) {
    val fillColor = MaterialTheme.colorScheme.surface
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)

    Canvas(
        modifier = modifier.size(width = 20.dp, height = 10.dp),
    ) {
        val fillPath = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width / 2f, size.height)
            close()
        }
        drawPath(path = fillPath, color = fillColor)

        val borderPath = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width / 2f, size.height)
            lineTo(size.width, 0f)
        }
        drawPath(
            path = borderPath,
            color = borderColor,
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}

private val BRAZIL_LOCALE = Locale.forLanguageTag("pt-BR")
private val BRAZIL_DATE_TIME_FORMATTER =
    DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm", BRAZIL_LOCALE)

private fun formatBrazilianDateTime(epochMillis: Long): String {
    return Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(BRAZIL_DATE_TIME_FORMATTER)
}
