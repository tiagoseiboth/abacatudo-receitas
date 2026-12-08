package com.abacatudo.receitas.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.util.Locale

/** Cartão resumo com anel calórico em verde-abacate e pílulas de macronutrientes. */
@Composable
fun CalorieRingCard(
    consumedKcal: Int,
    goalKcal: Int,
    proteinG: Int,
    proteinGoalG: Int,
    carbsG: Int,
    carbsGoalG: Int,
    fatG: Int,
    fatGoalG: Int,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    val safeGoal = goalKcal.coerceAtLeast(1)
    val rawProgress = (consumedKcal.toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 550),
        label = "CalorieRingProgress",
    )

    val ringColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    val exceeded = consumedKcal > goalKcal && goalKcal > 0
    val remaining = (goalKcal - consumedKcal).coerceAtLeast(0)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(176.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(164.dp)) {
                    val strokeWidth = 16.dp.toPx()
                    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke,
                    )
                    if (animatedProgress > 0f) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * animatedProgress,
                            useCenter = false,
                            style = stroke,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$consumedKcal",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "de $goalKcal kcal",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (exceeded) {
                            "${consumedKcal - goalKcal} kcal acima"
                        } else {
                            "Restam $remaining kcal"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (exceeded) macroColors.fatColor else ringColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            MacroPillsRow(
                proteinG = proteinG,
                proteinGoalG = proteinGoalG,
                carbsG = carbsG,
                carbsGoalG = carbsGoalG,
                fatG = fatG,
                fatGoalG = fatGoalG,
            )
        }
    }
}

/** Linha com 3 pílulas coloridas de Proteína, Carboidrato e Gordura. */
@Composable
fun MacroPillsRow(
    proteinG: Int,
    proteinGoalG: Int,
    carbsG: Int,
    carbsGoalG: Int,
    fatG: Int,
    fatGoalG: Int,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MacroPill(
            label = "Prot",
            consumedG = proteinG,
            goalG = proteinGoalG,
            accentColor = macroColors.proteinColor,
            modifier = Modifier.weight(1f),
        )
        MacroPill(
            label = "Carb",
            consumedG = carbsG,
            goalG = carbsGoalG,
            accentColor = macroColors.carbsColor,
            modifier = Modifier.weight(1f),
        )
        MacroPill(
            label = "Gord",
            consumedG = fatG,
            goalG = fatGoalG,
            accentColor = macroColors.fatColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MacroPill(
    label: String,
    consumedG: Int,
    goalG: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val safeGoal = goalG.coerceAtLeast(1)
    val fraction = (consumedG.toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${consumedG}/${goalG}g",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.2f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
        }
    }
}

/** Diálogo para cadastro ou edição de alimento customizado com valores nutricionais por 100g. */
@Composable
fun CustomFoodDialog(
    onDismiss: () -> Unit,
    initialFood: FoodItemEntity? = null,
    initialMeasure: HouseholdMeasure? = null,
    onConfirm: (
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        unitName: String?,
        unitGrams: Double?,
    ) -> Unit,
) {
    fun formatInitialDecimal(value: Double): String {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        val asInt = rounded.toInt()
        return if (kotlin.math.abs(rounded - asInt) < 0.001) {
            asInt.toString()
        } else {
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f", rounded)
        }
    }

    var name by remember(initialFood?.id) { mutableStateOf(initialFood?.name.orEmpty()) }
    var kcalText by remember(initialFood?.id) {
        mutableStateOf(initialFood?.let { formatInitialDecimal(it.kcalPer100g) }.orEmpty())
    }
    var proteinText by remember(initialFood?.id) {
        mutableStateOf(initialFood?.let { formatInitialDecimal(it.proteinPer100g) } ?: "0")
    }
    var carbsText by remember(initialFood?.id) {
        mutableStateOf(initialFood?.let { formatInitialDecimal(it.carbsPer100g) } ?: "0")
    }
    var fatText by remember(initialFood?.id) {
        mutableStateOf(initialFood?.let { formatInitialDecimal(it.fatPer100g) } ?: "0")
    }
    var fiberText by remember(initialFood?.id) {
        mutableStateOf(initialFood?.let { formatInitialDecimal(it.fiberPer100g) } ?: "0")
    }
    var unitName by remember(initialFood?.id) { mutableStateOf(initialMeasure?.name.orEmpty()) }
    var unitGramsText by remember(initialFood?.id) {
        mutableStateOf(initialMeasure?.let { formatInitialDecimal(it.grams) }.orEmpty())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun parseDecimal(raw: String, fallbackZero: Boolean = false): Double? {
        val trimmed = raw.trim().replace(',', '.')
        if (trimmed.isEmpty()) return if (fallbackZero) 0.0 else null
        return trimmed.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialFood == null) "Cadastrar alimento customizado" else "Editar alimento",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Informe a composição nutricional por 100g do alimento.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text("Nome do alimento *") },
                    placeholder = { Text("Ex.: Iogurte natural proteico") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = kcalText,
                    onValueChange = {
                        kcalText = it
                        errorMessage = null
                    },
                    label = { Text("Calorias (kcal / 100g) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = proteinText,
                        onValueChange = {
                            proteinText = it
                            errorMessage = null
                        },
                        label = { Text("Prot (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = carbsText,
                        onValueChange = {
                            carbsText = it
                            errorMessage = null
                        },
                        label = { Text("Carb (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = fatText,
                        onValueChange = {
                            fatText = it
                            errorMessage = null
                        },
                        label = { Text("Gord (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = fiberText,
                        onValueChange = {
                            fiberText = it
                            errorMessage = null
                        },
                        label = { Text("Fibras (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Medida caseira (opcional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = unitName,
                        onValueChange = {
                            unitName = it
                            errorMessage = null
                        },
                        label = { Text("Unidade") },
                        placeholder = { Text("Ex.: colher") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f),
                    )
                    OutlinedTextField(
                        value = unitGramsText,
                        onValueChange = {
                            unitGramsText = it
                            errorMessage = null
                        },
                        label = { Text("Peso (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f),
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val kcal = parseDecimal(kcalText, fallbackZero = false)
                    val protein = parseDecimal(proteinText, fallbackZero = true)
                    val carbs = parseDecimal(carbsText, fallbackZero = true)
                    val fat = parseDecimal(fatText, fallbackZero = true)
                    val fiber = parseDecimal(fiberText, fallbackZero = true)
                    val cleanUnitName = unitName.trim().takeIf { it.isNotEmpty() }
                    val cleanUnitGrams = unitGramsText.trim().takeIf { it.isNotEmpty() }
                        ?.replace(',', '.')?.toDoubleOrNull()

                    when {
                        cleanName.isEmpty() ->
                            errorMessage = "Informe o nome do alimento."
                        kcal == null ->
                            errorMessage = "Informe as calorias por 100g com um número válido."
                        protein == null || carbs == null || fat == null || fiber == null ->
                            errorMessage = "Verifique os valores de macronutrientes e fibras."
                        cleanUnitName != null && (cleanUnitGrams == null || !cleanUnitGrams.isFinite() || cleanUnitGrams <= 0.0) ->
                            errorMessage = "Informe um peso em gramas maior que zero para a medida caseira."
                        cleanUnitName == null && unitGramsText.trim().isNotEmpty() ->
                            errorMessage = "Informe o nome da medida caseira."
                        else -> onConfirm(
                            cleanName,
                            kcal,
                            protein,
                            carbs,
                            fat,
                            fiber,
                            cleanUnitName,
                            cleanUnitGrams,
                        )
                    }
                },
            ) {
                Text(if (initialFood == null) "Salvar alimento" else "Salvar alterações")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}
