package com.abacatudo.receitas.ui.screens.scanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.OpenFoodFactsClient
import com.abacatudo.receitas.data.remote.OpenFoodFactsProduct
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.MealType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** Origem dos dados exibidos no formulário de produto industrializado. */
enum class ProductLookupSource(val labelPtBr: String) {
    MANUAL("Manual"),
    LOCAL_CACHE("Catálogo local"),
    OPEN_FOOD_FACTS("Open Food Facts"),
    GEMINI_LABEL("Rótulo via IA"),
}

/** Base em que os valores nutricionais estão sendo informados ou editados. */
enum class NutritionInputBasis(val labelPtBr: String) {
    PER_100("Por 100 g/ml"),
    PER_SERVING("Por porção"),
}

/** Estado da tela de scanner de código de barras (EAN), Open Food Facts e leitura de rótulo por IA. */
data class ScannerProdutoUiState(
    val returnToDate: String? = null,
    val returnToMealType: MealType? = null,
    val isOnline: Boolean = false,
    val barcodeInput: String = "",
    val existingFoodId: Long? = null,
    val nameText: String = "",
    val brandText: String = "",
    val servingNote: String = "",
    val inputBasis: NutritionInputBasis = NutritionInputBasis.PER_100,
    val servingSizeGramsText: String = "",
    val unitLabel: String = "g",
    val dataQualityWarning: String? = null,
    val kcalPer100gText: String = "",
    val proteinPer100gText: String = "",
    val carbsPer100gText: String = "",
    val fatPer100gText: String = "",
    val fiberPer100gText: String = "0",
    val consumedGramsText: String = "100",
    val lookupSource: ProductLookupSource = ProductLookupSource.MANUAL,
    val showLabelFallbackCta: Boolean = false,
    val isLookingUp: Boolean = false,
    val isSaving: Boolean = false,
    val lookupError: String? = null,
    val validationError: String? = null,
    val feedbackMessage: String? = null,
    val savedSuccessfully: Boolean = false,
    val savedAndLogged: Boolean = false,
)

/** ViewModel da tela ScannerProduto: cache local -> Open Food Facts -> fallback foto do rótulo via Gemini. */
class ScannerProdutoViewModel(
    val returnToDate: String? = null,
    val returnToMealType: MealType? = null,
    private val foodRepository: FoodRepository,
    private val diaryRepository: DiaryRepository,
    private val fetchOpenFoodFacts: suspend (String) -> RemoteResult<OpenFoodFactsProduct>,
    private val aiNutritionService: AiNutritionService,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val checkIsOnline: () -> Boolean = { isOnlineFlow.value },
) : ViewModel() {

    constructor(
        returnToDate: String?,
        returnToMealType: MealType?,
        foodRepository: FoodRepository,
        diaryRepository: DiaryRepository,
        openFoodFactsClient: OpenFoodFactsClient,
        aiNutritionService: AiNutritionService,
        connectivityObserver: ConnectivityObserver,
    ) : this(
        returnToDate = returnToDate,
        returnToMealType = returnToMealType,
        foodRepository = foodRepository,
        diaryRepository = diaryRepository,
        fetchOpenFoodFacts = openFoodFactsClient::fetchProductByBarcode,
        aiNutritionService = aiNutritionService,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        checkIsOnline = connectivityObserver::refresh,
    )

    private val _uiState = MutableStateFlow(
        ScannerProdutoUiState(
            returnToDate = returnToDate,
            returnToMealType = returnToMealType,
            isOnline = isOnlineFlow.value,
        ),
    )
    val uiState: StateFlow<ScannerProdutoUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            isOnlineFlow.collectLatest { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
    }

    fun onBarcodeInputChange(value: String) {
        _uiState.update {
            it.copy(
                barcodeInput = value,
                lookupError = null,
                validationError = null,
                savedSuccessfully = false,
                savedAndLogged = false,
            )
        }
    }

    fun onNameChange(value: String) = updateField { it.copy(nameText = value) }
    fun onBrandChange(value: String) = updateField { it.copy(brandText = value) }
    fun onServingSizeGramsChange(value: String) = updateField { it.copy(servingSizeGramsText = value) }
    fun onKcalChange(value: String) = updateField { it.copy(kcalPer100gText = value) }
    fun onProteinChange(value: String) = updateField { it.copy(proteinPer100gText = value) }
    fun onCarbsChange(value: String) = updateField { it.copy(carbsPer100gText = value) }
    fun onFatChange(value: String) = updateField { it.copy(fatPer100gText = value) }
    fun onFiberChange(value: String) = updateField { it.copy(fiberPer100gText = value) }
    fun onConsumedGramsChange(value: String) = updateField { it.copy(consumedGramsText = value) }

    fun onInputBasisChange(target: NutritionInputBasis) {
        _uiState.update { current ->
            if (current.inputBasis == target) return@update current
            val servingGrams = parsePositive(current.servingSizeGramsText)
            if (servingGrams == null) {
                return@update current.copy(
                    inputBasis = target,
                    validationError = null,
                )
            }
            val factor = if (target == NutritionInputBasis.PER_SERVING) {
                servingGrams / 100.0
            } else {
                100.0 / servingGrams
            }
            fun scaleField(raw: String): String {
                val parsed = parseNonNegative(raw) ?: return raw
                return formatDecimal(parsed * factor)
            }
            current.copy(
                inputBasis = target,
                kcalPer100gText = scaleField(current.kcalPer100gText),
                proteinPer100gText = scaleField(current.proteinPer100gText),
                carbsPer100gText = scaleField(current.carbsPer100gText),
                fatPer100gText = scaleField(current.fatPer100gText),
                fiberPer100gText = scaleField(current.fiberPer100gText),
                validationError = null,
            )
        }
    }

    fun lookupBarcode(rawBarcode: String = _uiState.value.barcodeInput) {
        val cleanEan = rawBarcode.trim().replace("-", "").replace(" ", "")
        if (!BARCODE_REGEX.matches(cleanEan)) {
            _uiState.update {
                it.copy(
                    barcodeInput = cleanEan,
                    lookupError = "Informe um código de barras numérico de 8 a 14 dígitos.",
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                barcodeInput = cleanEan,
                isLookingUp = true,
                lookupError = null,
                validationError = null,
                showLabelFallbackCta = false,
                savedSuccessfully = false,
                savedAndLogged = false,
            )
        }

        viewModelScope.launch {
            val cached = foodRepository.findByBarcode(cleanEan)
            if (cached != null) {
                val cachedMeasures = foodRepository.decodeMeasures(cached.householdMeasuresJson)
                val cachedPortion = cachedMeasures.firstOrNull {
                    it.name.equals("porção", ignoreCase = true) ||
                        it.name.equals("porcao", ignoreCase = true)
                }?.grams
                _uiState.update {
                    it.copy(
                        isLookingUp = false,
                        existingFoodId = cached.id,
                        nameText = cached.name,
                        brandText = cached.brand.orEmpty(),
                        servingNote = "Encontrado no catálogo local",
                        inputBasis = NutritionInputBasis.PER_100,
                        servingSizeGramsText = cachedPortion?.let(::formatDecimal).orEmpty(),
                        unitLabel = "g",
                        dataQualityWarning = null,
                        kcalPer100gText = formatDecimal(cached.kcalPer100g),
                        proteinPer100gText = formatDecimal(cached.proteinPer100g),
                        carbsPer100gText = formatDecimal(cached.carbsPer100g),
                        fatPer100gText = formatDecimal(cached.fatPer100g),
                        fiberPer100gText = formatDecimal(cached.fiberPer100g),
                        lookupSource = ProductLookupSource.LOCAL_CACHE,
                        showLabelFallbackCta = false,
                        feedbackMessage = "Produto encontrado no seu catálogo local!",
                    )
                }
                return@launch
            }

            when (val result = fetchOpenFoodFacts(cleanEan)) {
                is RemoteResult.Success -> {
                    val product = result.data
                    val resolvedUnit = if (product.nutritionDataPer == "100ml") "ml" else "g"
                    _uiState.update {
                        it.copy(
                            isLookingUp = false,
                            existingFoodId = null,
                            nameText = product.name,
                            brandText = product.brand,
                            servingNote = product.servingSize,
                            inputBasis = NutritionInputBasis.PER_100,
                            servingSizeGramsText = product.servingQuantityGrams?.let(::formatDecimal).orEmpty(),
                            unitLabel = resolvedUnit,
                            dataQualityWarning = product.dataQualityWarningPtBr,
                            kcalPer100gText = formatDecimal(product.kcalPer100g),
                            proteinPer100gText = formatDecimal(product.proteinPer100g),
                            carbsPer100gText = formatDecimal(product.carbsPer100g),
                            fatPer100gText = formatDecimal(product.fatPer100g),
                            fiberPer100gText = formatDecimal(product.fiberPer100g),
                            lookupSource = ProductLookupSource.OPEN_FOOD_FACTS,
                            showLabelFallbackCta = product.dataQualityWarningPtBr != null,
                            feedbackMessage = product.dataQualityWarningPtBr ?: "Dados preenchidos via Open Food Facts!",
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLookingUp = false,
                            dataQualityWarning = null,
                            lookupError = result.messagePtBr,
                            showLabelFallbackCta = true,
                        )
                    }
                }
            }
        }
    }

    fun analyzeNutritionLabel(imageBytes: ByteArray) {
        if (imageBytes.isEmpty()) {
            _uiState.update { it.copy(lookupError = "Imagem vazia ou inválida.") }
            return
        }
        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(lookupError = "Sem conexão com a internet para ler o rótulo com o Gemini.")
            }
            return
        }

        _uiState.update {
            it.copy(
                isLookingUp = true,
                lookupError = null,
                validationError = null,
                savedSuccessfully = false,
                savedAndLogged = false,
            )
        }

        viewModelScope.launch {
            val barcode = _uiState.value.barcodeInput.trim().ifBlank { null }
            when (val result = aiNutritionService.extractNutritionLabel(imageBytes, barcode = barcode)) {
                is RemoteResult.Success -> {
                    val label = result.data
                    val extractedServing = parseServingSizeFromDescription(label.servingSizeDescription)
                    _uiState.update { state ->
                        state.copy(
                            isLookingUp = false,
                            barcodeInput = label.barcode?.takeIf { it.isNotBlank() } ?: state.barcodeInput,
                            nameText = label.productName.ifBlank { state.nameText },
                            brandText = label.brand.ifBlank { state.brandText },
                            servingNote = label.servingSizeDescription,
                            inputBasis = NutritionInputBasis.PER_100,
                            servingSizeGramsText = extractedServing?.let(::formatDecimal) ?: state.servingSizeGramsText,
                            dataQualityWarning = null,
                            kcalPer100gText = formatDecimal(label.kcalPer100g),
                            proteinPer100gText = formatDecimal(label.proteinPer100g),
                            carbsPer100gText = formatDecimal(label.carbsPer100g),
                            fatPer100gText = formatDecimal(label.fatPer100g),
                            fiberPer100gText = formatDecimal(label.fiberPer100g),
                            lookupSource = ProductLookupSource.GEMINI_LABEL,
                            showLabelFallbackCta = false,
                            feedbackMessage = "Tabela nutricional extraída do rótulo!",
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLookingUp = false,
                            lookupError = result.messagePtBr,
                            showLabelFallbackCta = true,
                        )
                    }
                }
            }
        }
    }

    fun reportMediaError(message: String) {
        _uiState.update { it.copy(isLookingUp = false, lookupError = message) }
    }

    fun saveProduct(alsoLogToDiary: Boolean = false) {
        val state = _uiState.value
        if (state.isSaving) return

        val cleanName = state.nameText.trim()
        if (cleanName.isEmpty()) {
            _uiState.update { it.copy(validationError = "Informe o nome do produto.") }
            return
        }

        val rawKcal = parseNonNegative(state.kcalPer100gText)
        val rawProtein = parseNonNegative(state.proteinPer100gText)
        val rawCarbs = parseNonNegative(state.carbsPer100gText)
        val rawFat = parseNonNegative(state.fatPer100gText)
        val rawFiber = if (state.fiberPer100gText.isBlank()) 0.0 else parseNonNegative(state.fiberPer100gText)
        if (rawKcal == null || rawProtein == null || rawCarbs == null || rawFat == null || rawFiber == null) {
            _uiState.update {
                it.copy(
                    validationError = "Informe valores numéricos válidos (≥ 0) para calorias e macros (${state.inputBasis.labelPtBr.lowercase()}).",
                )
            }
            return
        }

        val optionalServingGrams = parsePositive(state.servingSizeGramsText)
        if (state.inputBasis == NutritionInputBasis.PER_SERVING && optionalServingGrams == null) {
            _uiState.update {
                it.copy(
                    validationError = "Informe o tamanho da porção em g/ml (maior que zero) para converter para 100 g/ml.",
                )
            }
            return
        }

        val normFactor = if (state.inputBasis == NutritionInputBasis.PER_SERVING && optionalServingGrams != null) {
            100.0 / optionalServingGrams
        } else {
            1.0
        }
        val kcal = rawKcal * normFactor
        val protein = rawProtein * normFactor
        val carbs = rawCarbs * normFactor
        val fat = rawFat * normFactor
        val fiber = rawFiber * normFactor

        val canLog = alsoLogToDiary && returnToDate != null && returnToMealType != null
        val consumedGrams = if (canLog) {
            parsePositive(state.consumedGramsText) ?: run {
                _uiState.update { it.copy(validationError = "Informe uma quantidade consumida maior que zero.") }
                return
            }
        } else {
            0.0
        }

        _uiState.update { it.copy(isSaving = true, validationError = null) }
        viewModelScope.launch {
            try {
                val normalizedBarcode = FoodRepository.normalizeBarcode(state.barcodeInput)
                val existingById = state.existingFoodId?.let { foodRepository.getById(it) }
                val existingByBarcode = normalizedBarcode?.let { foodRepository.findByBarcode(it) }
                val existing = existingById ?: existingByBarcode

                val foodId = if (existing != null) {
                    val existingMeasures = foodRepository.decodeMeasures(existing.householdMeasuresJson)
                    val mergedMeasures = if (optionalServingGrams != null) {
                        existingMeasures.filterNot {
                            it.name.equals("porção", ignoreCase = true) ||
                                it.name.equals("porcao", ignoreCase = true)
                        } + HouseholdMeasure(name = "porção", grams = optionalServingGrams)
                    } else {
                        existingMeasures
                    }
                    foodRepository.updateFood(
                        existing.copy(
                            name = cleanName,
                            kcalPer100g = kcal,
                            proteinPer100g = protein,
                            carbsPer100g = carbs,
                            fatPer100g = fat,
                            fiberPer100g = fiber,
                            householdMeasuresJson = foodRepository.encodeMeasures(mergedMeasures),
                            barcode = normalizedBarcode ?: existing.barcode,
                            brand = state.brandText.trim().takeIf { it.isNotEmpty() },
                        ),
                    )
                    existing.id
                } else {
                    val measures = if (optionalServingGrams != null) {
                        listOf(HouseholdMeasure(name = "porção", grams = optionalServingGrams))
                    } else {
                        emptyList()
                    }
                    foodRepository.createCustomFood(
                        name = cleanName,
                        kcalPer100g = kcal,
                        proteinPer100g = protein,
                        carbsPer100g = carbs,
                        fatPer100g = fat,
                        fiberPer100g = fiber,
                        householdMeasures = measures,
                        category = "Industrializados",
                        barcode = normalizedBarcode,
                        brand = state.brandText,
                    )
                }

                if (canLog) {
                    diaryRepository.logFood(
                        date = returnToDate,
                        mealType = returnToMealType,
                        foodItemId = foodId,
                        amountInGrams = consumedGrams,
                        displayUnit = "g",
                        displayQuantity = consumedGrams,
                    )
                }

                _uiState.update {
                    it.copy(
                        isSaving = false,
                        existingFoodId = foodId,
                        savedSuccessfully = true,
                        savedAndLogged = canLog,
                        feedbackMessage = if (canLog) {
                            "Produto salvo e registrado em ${returnToMealType.labelPtBr}!"
                        } else {
                            "Produto \"$cleanName\" salvo em Alimentos! Acesse em Hoje → + → Alimentos ou Perfil → Customizados."
                        },
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        validationError = err.message ?: "Não foi possível salvar o produto.",
                    )
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(lookupError = null, validationError = null, feedbackMessage = null) }
    }

    private fun updateField(transform: (ScannerProdutoUiState) -> ScannerProdutoUiState) {
        _uiState.update { transform(it).copy(validationError = null) }
    }

    private fun parseNonNegative(raw: String): Double? {
        val parsed = raw.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it >= 0.0 }
    }

    private fun parsePositive(raw: String): Double? {
        val parsed = raw.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun formatDecimal(value: Double): String =
        if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)
        }

    private fun parseServingSizeFromDescription(description: String): Double? {
        if (description.isBlank()) return null
        val match = SERVING_GRAMS_REGEX.find(description) ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
    }

    private companion object {
        val BARCODE_REGEX = Regex("^\\d{8,14}$")
        val SERVING_GRAMS_REGEX = Regex("(\\d+(?:[.,]\\d+)?)\\s*(g|gr|ml)\\b", RegexOption.IGNORE_CASE)
    }
}
