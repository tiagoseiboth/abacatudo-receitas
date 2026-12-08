package com.abacatudo.receitas.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Produto retornado pela API pública do Open Food Facts normalizado por 100 g/ml. */
@Serializable
data class OpenFoodFactsProduct(
    val barcode: String,
    val name: String,
    val brand: String = "",
    val servingSize: String = "",
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double = 0.0,
    val servingQuantityGrams: Double? = null,
    val nutritionDataPer: String = "100g",
    val dataQualityWarningPtBr: String? = null,
)

/** Cliente HTTP para consulta gratuita de produtos por código de barras no Open Food Facts. */
class OpenFoodFactsClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val isOnline: () -> Boolean = { true },
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val json: Json = defaultJson(),
) {

    suspend fun fetchProductByBarcode(rawBarcode: String): RemoteResult<OpenFoodFactsProduct> {
        val cleanEan = rawBarcode.trim().replace("-", "").replace(" ", "")
        if (!BARCODE_REGEX.matches(cleanEan)) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Código de barras inválido. Informe de 8 a 14 dígitos numéricos.",
            )
        }

        if (!isOnline()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.OFFLINE,
                messagePtBr = "Sem conexão com a internet. Cadastre manualmente ou aguarde conexão para buscar o código.",
            )
        }

        val url = "${baseUrl.trimEnd('/')}/api/v2/product/$cleanEan.json?fields=product_name,product_name_pt,brands,serving_size,serving_quantity,nutrition_data_per,nutrition_data_prepared_per,nutriments,data_quality_errors_tags,data_quality_warnings_tags"
        val httpResult = withContext(Dispatchers.IO) {
            performGet(url)
        }
        return when (httpResult) {
            is RemoteResult.Error -> httpResult
            is RemoteResult.Success -> parseResponse(cleanEan, httpResult.data)
        }
    }

    private fun performGet(url: String): RemoteResult<String> {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                val body = response.body.string()
                when {
                    code == 404 -> RemoteResult.Error(
                        kind = RemoteErrorKind.NOT_FOUND,
                        messagePtBr = "Produto não encontrado na base aberta. Você pode fotografar o rótulo para preencher com IA.",
                    )
                    code == 429 -> RemoteResult.Error(
                        kind = RemoteErrorKind.RATE_LIMITED,
                        messagePtBr = "Muitas consultas ao Open Food Facts. Aguarde alguns segundos ou fotografe o rótulo.",
                    )
                    code == 408 || code == 504 -> RemoteResult.Error(
                        kind = RemoteErrorKind.TIMEOUT,
                        messagePtBr = "A consulta do código de barras demorou demais. Tente novamente ou fotografe o rótulo.",
                    )
                    !response.isSuccessful -> RemoteResult.Error(
                        kind = RemoteErrorKind.NETWORK_ERROR,
                        messagePtBr = "Falha ao consultar o código de barras (HTTP $code).",
                    )
                    else -> RemoteResult.Success(body)
                }
            }
        } catch (_: SocketTimeoutException) {
            RemoteResult.Error(
                kind = RemoteErrorKind.TIMEOUT,
                messagePtBr = "A consulta do código de barras demorou demais. Tente novamente ou fotografe o rótulo.",
            )
        } catch (e: InterruptedIOException) {
            val isTimeout = e.message?.contains("timeout", ignoreCase = true) == true
            RemoteResult.Error(
                kind = if (isTimeout) RemoteErrorKind.TIMEOUT else RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = if (isTimeout) {
                    "A consulta do código de barras demorou demais. Tente novamente ou fotografe o rótulo."
                } else {
                    "Erro de comunicação ao buscar o código de barras."
                },
            )
        } catch (_: IOException) {
            RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Erro de conexão ao consultar o código de barras.",
            )
        }
    }

    private fun parseResponse(
        barcode: String,
        rawBody: String,
    ): RemoteResult<OpenFoodFactsProduct> {
        val root = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()
            ?: return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Não foi possível ler a resposta do Open Food Facts.",
            )

        val status = (root["status"] as? JsonPrimitive)?.intOrNull ?: 0
        val product = root["product"] as? JsonObject
        if (status != 1 || product == null) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.NOT_FOUND,
                messagePtBr = "Produto não encontrado na base aberta. Fotografe o rótulo para preencher com IA.",
            )
        }

        val namePt = (product["product_name_pt"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val nameFallback = (product["product_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val rawName = namePt.ifEmpty { nameFallback }
        val brand = (product["brands"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val productName = if (rawName.isNotBlank() && rawName.none(Char::isLetter) && brand.isNotBlank()) {
            val primaryBrand = brand.substringBefore(',').trim()
            if (primaryBrand.isNotEmpty()) "$primaryBrand $rawName" else rawName
        } else {
            rawName
        }
        val servingSize = (product["serving_size"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val rawDataPer = (product["nutrition_data_per"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase().orEmpty()
        val normalizedDataPer = if (rawDataPer == "100ml") "100ml" else "100g"
        val servingQty = extractDouble(product, "serving_quantity")?.takeIf { it > 0.0 }
            ?: parseServingGrams(servingSize)

        val nutriments = product["nutriments"] as? JsonObject
        val kcal = extractKcalPer100(nutriments, servingQty, rawDataPer)
        val protein = extractNutrientPer100(nutriments, "proteins", servingQty, rawDataPer)
        val carbs = extractNutrientPer100(nutriments, "carbohydrates", servingQty, rawDataPer)
        val fat = extractNutrientPer100(nutriments, "fat", servingQty, rawDataPer)
        val fiber = extractNutrientPer100(nutriments, "fiber", servingQty, rawDataPer) ?: 0.0

        val hasEssentialNutrition = kcal != null && (protein != null || carbs != null || fat != null)
        if (productName.isBlank() || !hasEssentialNutrition) {
            val hasPreparedOnly = nutriments != null &&
                (extractDouble(nutriments, "energy-kcal_prepared_100g") != null ||
                    extractDouble(nutriments, "energy_prepared_100g") != null)
            val msg = if (hasPreparedOnly) {
                "Este produto só possui tabela 'pronto para consumo' no Open Food Facts. Fotografe o rótulo da embalagem para extrair os valores corretos com IA."
            } else {
                "Produto encontrado sem tabela nutricional completa. Fotografe o rótulo para extrair com IA."
            }
            return RemoteResult.Error(
                kind = RemoteErrorKind.NOT_FOUND,
                messagePtBr = msg,
            )
        }

        val safeKcal = kcal.coerceAtLeast(0.0)
        val safeProt = (protein ?: 0.0).coerceAtLeast(0.0)
        val safeCarbs = (carbs ?: 0.0).coerceAtLeast(0.0)
        val safeFat = (fat ?: 0.0).coerceAtLeast(0.0)
        val safeFiber = fiber.coerceAtLeast(0.0)
        val warning = evaluateQualityWarning(
            kcal = safeKcal,
            protein = safeProt,
            carbs = safeCarbs,
            fat = safeFat,
            fiber = safeFiber,
            product = product,
        )

        return RemoteResult.Success(
            OpenFoodFactsProduct(
                barcode = barcode,
                name = productName,
                brand = brand,
                servingSize = servingSize,
                kcalPer100g = safeKcal,
                proteinPer100g = safeProt,
                carbsPer100g = safeCarbs,
                fatPer100g = safeFat,
                fiberPer100g = safeFiber,
                servingQuantityGrams = servingQty,
                nutritionDataPer = normalizedDataPer,
                dataQualityWarningPtBr = warning,
            ),
        )
    }

    private fun extractKcalPer100(
        nutriments: JsonObject?,
        servingQty: Double?,
        rawDataPer: String,
    ): Double? {
        if (nutriments == null) return null

        val energyKcalUnit = (nutriments["energy-kcal_unit"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val energyUnit = (nutriments["energy_unit"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

        extractDouble(nutriments, "energy-kcal_100g")?.let { raw ->
            return if (energyKcalUnit.equals("kj", ignoreCase = true)) raw / KJ_PER_KCAL else raw
        }
        extractDouble(nutriments, "energy-kj_100g")?.let { raw ->
            return raw / KJ_PER_KCAL
        }
        extractDouble(nutriments, "energy_100g")?.let { raw ->
            return if (energyUnit.equals("kcal", ignoreCase = true)) raw else raw / KJ_PER_KCAL
        }

        if (servingQty != null && servingQty > 0.0) {
            val scale = 100.0 / servingQty
            extractDouble(nutriments, "energy-kcal_serving")?.let { raw ->
                val kcalSrv = if (energyKcalUnit.equals("kj", ignoreCase = true)) raw / KJ_PER_KCAL else raw
                return kcalSrv * scale
            }
            extractDouble(nutriments, "energy-kj_serving")?.let { raw ->
                return (raw / KJ_PER_KCAL) * scale
            }
            extractDouble(nutriments, "energy_serving")?.let { raw ->
                val kcalSrv = if (energyUnit.equals("kcal", ignoreCase = true)) raw else raw / KJ_PER_KCAL
                return kcalSrv * scale
            }
        }

        if (rawDataPer in HUNDRED_BASE_VALUES) {
            extractDouble(nutriments, "energy-kcal_value")?.let { raw ->
                return if (energyKcalUnit.equals("kj", ignoreCase = true)) raw / KJ_PER_KCAL else raw
            }
        }
        return null
    }

    private fun extractNutrientPer100(
        nutriments: JsonObject?,
        baseKey: String,
        servingQty: Double?,
        rawDataPer: String,
    ): Double? {
        if (nutriments == null) return null
        extractDouble(nutriments, "${baseKey}_100g")?.let { return it }
        if (servingQty != null && servingQty > 0.0) {
            extractDouble(nutriments, "${baseKey}_serving")?.let { return it * (100.0 / servingQty) }
        }
        if (rawDataPer in HUNDRED_BASE_VALUES) {
            extractDouble(nutriments, "${baseKey}_value")?.let { return it }
        }
        return null
    }

    private fun evaluateQualityWarning(
        kcal: Double,
        protein: Double,
        carbs: Double,
        fat: Double,
        fiber: Double,
        product: JsonObject,
    ): String? {
        val macroSum = protein + carbs + fat
        if (macroSum > 105.0) {
            return "Atenção: a soma de proteínas, carboidratos e gorduras na base aberta (${macroSum.roundToInt()} g/100g) excede 100 g. Confira na embalagem ou fotografe o rótulo com IA."
        }
        if (kcal > 950.0) {
            return "Atenção: o valor energético da base aberta (${kcal.roundToInt()} kcal/100g) excede o limite físico (pode estar em kJ). Confira na embalagem ou fotografe o rótulo com IA."
        }

        val atwaterTotal = 4.0 * protein + 4.0 * carbs + 9.0 * fat
        val netCarbs = max(0.0, carbs - fiber)
        val atwaterNet = 4.0 * protein + 4.0 * netCarbs + 2.0 * fiber + 9.0 * fat
        val minDiff = min(abs(kcal - atwaterTotal), abs(kcal - atwaterNet))
        val denom = maxOf(kcal, atwaterTotal, 1.0)
        if (minDiff > 30.0 && (minDiff / denom) > 0.25) {
            return "Atenção: as calorias da base aberta (${kcal.roundToInt()} kcal) divergem dos macros (~${atwaterTotal.roundToInt()} kcal). Confira na embalagem ou fotografe o rótulo com IA."
        }

        val errorTags = product["data_quality_errors_tags"] as? JsonArray
        val hasNutritionQualityError = errorTags?.any { element ->
            val tag = (element as? JsonPrimitive)?.contentOrNull?.lowercase().orEmpty()
            "nutrition" in tag || "energy" in tag
        } == true
        if (hasNutritionQualityError) {
            return "Atenção: este registro possui alerta de inconsistência nutricional no Open Food Facts. Confira na embalagem ou fotografe o rótulo com IA."
        }

        return null
    }

    private fun parseServingGrams(servingSize: String): Double? {
        if (servingSize.isBlank()) return null
        val match = SERVING_GRAMS_REGEX.find(servingSize) ?: return null
        val parsed = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun extractDouble(
        obj: JsonObject?,
        key: String,
    ): Double? {
        val raw = (obj?.get(key) as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
        return raw.replace(',', '.').toDoubleOrNull()
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://world.openfoodfacts.org/"
        private const val USER_AGENT = "AbacatudoReceitas/2.0.2 (Android)"
        private const val KJ_PER_KCAL = 4.184
        private val HUNDRED_BASE_VALUES = setOf("100g", "100ml", "")
        private val BARCODE_REGEX = Regex("^\\d{8,14}$")
        private val SERVING_GRAMS_REGEX = Regex("(\\d+(?:[.,]\\d+)?)\\s*(g|gr|ml)\\b", RegexOption.IGNORE_CASE)

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
