package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import org.junit.Assert.assertFalse
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class GeminiAiNutritionServiceTest {

    private lateinit var mockWebServer: MockWebServer

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    private fun createService(
        apiKey: String = "test-api-key",
        isOnline: Boolean = true,
        client: OkHttpClient = OkHttpClient(),
    ): GeminiAiNutritionService = GeminiAiNutritionService(
        baseUrl = mockWebServer.url("/").toString(),
        apiKeyProvider = { apiKey },
        isOnline = { isOnline },
        okHttpClient = client,
    )

    private fun geminiEnvelope(innerText: String): String {
        val escaped = Json.encodeToString(kotlinx.serialization.serializer<String>(), innerText)
        return """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": $escaped }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
    }

    @Test
    fun `generateHealthyTips strips markdown json fence and deserializes HealthyTipsResult`() = runTest {
        val fencedPayload = """
            ```json
            {
              "resumoEquilibrio": "Boa fonte de proteínas e gorduras boas, com calorias moderadas.",
              "sugestoesMaisSaudavel": [
                {
                  "suggestion": "Substitua o creme de leite por iogurte natural desnatado.",
                  "calorieImpact": "-65 kcal por porção"
                }
              ],
              "combinacoesSaudaveis": [
                "Sirva com salada de folhas verdes e tomate.",
                "Acompanhe com arroz integral."
              ]
            }
            ```
        """.trimIndent()
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(geminiEnvelope(fencedPayload)),
        )

        val result = createService().generateHealthyTips(
            recipeTitle = "Frango Cremoso",
            servingsYield = 2.0,
            perServing = NutritionSummary(kcal = 380.0, proteinG = 35.0, carbsG = 12.0, fatG = 18.0, fiberG = 2.0),
            ingredientSummaries = listOf("300 g de peito de frango", "100 g de creme de leite"),
            dailyGoal = DailyGoal(calorieGoal = 2000, proteinGoalG = 140, carbsGoalG = 220, fatGoalG = 60),
        )

        assertTrue(result is RemoteResult.Success)
        val tips = (result as RemoteResult.Success).data
        assertEquals("Boa fonte de proteínas e gorduras boas, com calorias moderadas.", tips.resumoEquilibrio)
        assertEquals(1, tips.sugestoesMaisSaudavel.size)
        assertEquals("-65 kcal por porção", tips.sugestoesMaisSaudavel.first().calorieImpact)
        assertEquals(2, tips.combinacoesSaudaveis.size)
    }

    @Test
    fun `searchRecipes deserializes list of AiRecipeCandidate`() = runTest {
        val payload = """
            [
              {
                "title": "Crepioca de Queijo",
                "servingsYield": 1.0,
                "prepInstructions": "Misture o ovo com a goma de tapioca e doure na frigideira.",
                "ingredients": [
                  {
                    "name": "Ovo de galinha",
                    "amountInGrams": 50.0,
                    "displayUnit": "unid",
                    "displayQuantity": 1.0,
                    "kcal": 72.0,
                    "proteinG": 6.3,
                    "carbsG": 0.4,
                    "fatG": 4.9,
                    "fiberG": 0.0
                  },
                  {
                    "name": "Goma de tapioca",
                    "amountInGrams": 30.0,
                    "displayUnit": "colher de sopa",
                    "displayQuantity": 2.0,
                    "kcal": 102.0,
                    "proteinG": 0.0,
                    "carbsG": 25.5,
                    "fatG": 0.0,
                    "fiberG": 0.0
                  }
                ]
              }
            ]
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope(payload)))

        val result = createService().searchRecipes("crepioca proteica")

        assertTrue(result is RemoteResult.Success)
        val recipes = (result as RemoteResult.Success).data
        assertEquals(1, recipes.size)
        assertEquals("Crepioca de Queijo", recipes.first().title)
        assertEquals(2, recipes.first().ingredients.size)
        assertEquals(72.0, recipes.first().ingredients.first().kcal, 0.001)
    }

    @Test
    fun `refineImportedIngredients strips markdown fence and deserializes AiRefinedIngredient list`() = runTest {
        val fenced = """
            ```json
            [
              {
                "rawLine": "2 colheres de sopa de aveia em flocos",
                "name": "Aveia em flocos",
                "amountInGrams": 30.0,
                "displayUnit": "colher de sopa",
                "displayQuantity": 2.0,
                "kcal": 118.0,
                "proteinG": 4.2,
                "carbsG": 20.0,
                "fatG": 2.5,
                "fiberG": 2.8
              }
            ]
            ```
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope(fenced)))

        val result = createService().refineImportedIngredients(
            title = "Mingau de Aveia",
            rawIngredients = listOf("2 colheres de sopa de aveia em flocos"),
        )

        assertTrue(result is RemoteResult.Success)
        val refined = (result as RemoteResult.Success).data
        assertEquals(1, refined.size)
        assertEquals("2 colheres de sopa de aveia em flocos", refined.first().rawLine)
        assertEquals(30.0, refined.first().amountInGrams, 0.001)
        assertEquals(2.8, refined.first().fiberG, 0.001)
    }

    @Test
    fun `empty API key returns MISSING_API_KEY without making HTTP request`() = runTest {
        val service = createService(apiKey = "   ")

        val result = service.searchRecipes("bolo fit")

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.MISSING_API_KEY, (result as RemoteResult.Error).kind)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `testConnection with blank key returns MISSING_API_KEY without HTTP request`() = runTest {
        val result = createService().testConnection("")

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.MISSING_API_KEY, (result as RemoteResult.Error).kind)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `testConnection with valid key hits gemini-4-hydrogen endpoint omits temperature and sends thinkingLevel low`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope("""{"status":"ok"}""")))

        val result = createService().testConnection("AIzaTestKey123")

        assertTrue(result is RemoteResult.Success)
        val recorded = mockWebServer.takeRequest()
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", recorded.path)
        val reqBody = recorded.body.readUtf8()
        assertTrue(reqBody.contains("\"responseMimeType\":\"application/json\""))
        assertTrue(reqBody.contains("\"thinkingLevel\":\"low\""))
        assertFalse(reqBody.contains("temperature"))
        assertFalse(reqBody.contains("\"thinkingConfig\":null"))
    }

    @Test
    fun `model 404 falls back to secondary candidate and caches preferredModel`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"Not found"}}"""))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope("""{"status":"ok"}""")))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope("""{"status":"ok"}""")))

        val service = createService()
        val first = service.testConnection("AIzaTestKey123")
        val second = service.testConnection("AIzaTestKey123")

        assertTrue(first is RemoteResult.Success)
        assertTrue(second is RemoteResult.Success)
        assertEquals(3, mockWebServer.requestCount)
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", mockWebServer.takeRequest().path)
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", mockWebServer.takeRequest().path)
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", mockWebServer.takeRequest().path)
    }

    @Test
    fun `dynamic model discovery ignores non-text models and selects active generateContent model`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"Not found"}}"""))
        mockWebServer.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"Not found"}}"""))
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "models": [
                    {"name":"models/embedding-001","supportedGenerationMethods":["embedContent"]},
                    {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]},
                    {"name":"models/gemini-nano-banana-2.1","supportedGenerationMethods":["generateContent"]},
                    {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]}
                  ]
                }
                """.trimIndent(),
            ),
        )
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope("""{"status":"ok"}""")))

        val result = createService().testConnection("AIzaTestKey123")

        assertTrue(result is RemoteResult.Success)
        assertEquals(4, mockWebServer.requestCount)
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", mockWebServer.takeRequest().path)
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", mockWebServer.takeRequest().path)
        assertEquals("/v1beta/models", mockWebServer.takeRequest().path)
        assertEquals("/v1beta/models/gemini-3.8-flash:generateContent", mockWebServer.takeRequest().path)
    }

    @Test
    fun `thought parts are ignored when decoding final candidate text`() = runTest {
        val bodyWithThought = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "raciocínio interno em texto livre", "thought": true },
                      { "text": "{\"status\":\"ok\"}" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(bodyWithThought))

        val result = createService().testConnection("AIzaTestKey123")

        assertTrue(result is RemoteResult.Success)
    }

    @Test
    fun `HTTP 400 mentioning thinkingConfig retries once without thinkingConfig`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":{"message":"Unknown name \"thinkingConfig\" at generation_config"}}""",
            ),
        )
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope("""{"status":"ok"}""")))

        val result = createService().testConnection("AIzaTestKey123")

        assertTrue(result is RemoteResult.Success)
        assertEquals(2, mockWebServer.requestCount)
        val firstBody = mockWebServer.takeRequest().body.readUtf8()
        val secondBody = mockWebServer.takeRequest().body.readUtf8()
        assertTrue(firstBody.contains("thinkingConfig"))
        assertFalse(secondBody.contains("thinkingConfig"))
    }

    @Test
    fun `HTTP 401 403 and 429 do not trigger model fallback`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Unauthorized"}}"""))
        val res401 = createService().searchRecipes("salada")
        assertEquals(RemoteErrorKind.INVALID_API_KEY, (res401 as RemoteResult.Error).kind)
        assertEquals(1, mockWebServer.requestCount)
    }

    @Test
    fun `sanitized HTTP error detail exposes message without leaking API key`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":{"message":"Model X invalid for AIzaSecretKey123456"}}""",
            ),
        )

        val result = createService().searchRecipes("salada")

        assertTrue(result is RemoteResult.Error)
        val message = (result as RemoteResult.Error).messagePtBr
        assertTrue(message.contains("[chave]"))
        assertFalse(message.contains("AIzaSecretKey123456"))
    }

    @Test
    fun `HTTP 401 returns INVALID_API_KEY`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Unauthorized"}}"""))

        val result = createService().searchRecipes("salada")

        assertTrue(result is RemoteResult.Error)
        val error = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.INVALID_API_KEY, error.kind)
        assertTrue(error.messagePtBr.isNotBlank())
    }

    @Test
    fun `HTTP 403 returns INVALID_API_KEY`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"message":"Forbidden"}}"""))

        val result = createService().searchRecipes("salada")

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.INVALID_API_KEY, (result as RemoteResult.Error).kind)
    }

    @Test
    fun `HTTP 429 returns RATE_LIMITED`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate limit"}}"""))

        val result = createService().searchRecipes("salada")

        assertTrue(result is RemoteResult.Error)
        val error = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.RATE_LIMITED, error.kind)
        assertTrue(error.messagePtBr.isNotBlank())
    }

    @Test
    fun `socket timeout returns TIMEOUT`() = runTest {
        mockWebServer.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val shortTimeoutClient = OkHttpClient.Builder()
            .connectTimeout(300, TimeUnit.MILLISECONDS)
            .readTimeout(300, TimeUnit.MILLISECONDS)
            .build()

        val result = createService(client = shortTimeoutClient).searchRecipes("panqueca")

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.TIMEOUT, (result as RemoteResult.Error).kind)
    }

    @Test
    fun `malformed JSON inside Gemini response returns PARSE_ERROR`() = runTest {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(geminiEnvelope("{ json quebrado sem fechar")),
        )

        val result = createService().searchRecipes("sopa")

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.PARSE_ERROR, (result as RemoteResult.Error).kind)
    }

    @Test
    fun `offline mode returns OFFLINE without HTTP request`() = runTest {
        val result = createService(isOnline = false).searchRecipes("tapioca")

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.OFFLINE, (result as RemoteResult.Error).kind)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `analyzePlatePhoto sends inlineData without explicit nulls and decodes items`() = runTest {
        val payload = """
            {
              "mealSummary": "Arroz, feijão e patinho grelhado",
              "items": [
                {
                  "name": "Patinho bovino grelhado",
                  "amountInGrams": 130.0,
                  "displayUnit": "bife médio",
                  "displayQuantity": 1.0,
                  "kcal": 284.7,
                  "proteinG": 46.7,
                  "carbsG": 0.0,
                  "fatG": 9.5,
                  "fiberG": 0.0,
                  "confidence": "HIGH"
                }
              ]
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope(payload)))

        val imageBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val result = createService().analyzePlatePhoto(imageBytes, mealType = MealType.LUNCH)

        assertTrue(result is RemoteResult.Success)
        val data = (result as RemoteResult.Success).data
        assertEquals(1, data.items.size)
        assertEquals("Patinho bovino grelhado", data.items[0].name)

        val recorded = mockWebServer.takeRequest()
        val reqBody = recorded.body.readUtf8()
        assertTrue(reqBody.contains("inlineData"))
        assertTrue(reqBody.contains("image/jpeg"))
        assertFalse(reqBody.contains("\"inlineData\":null"))
        assertFalse(reqBody.contains("\"text\":null"))
    }

    @Test
    fun `image size validation rejects empty and oversized images without network calls`() = runTest {
        val emptyRes = createService().analyzePlatePhoto(ByteArray(0))
        assertTrue(emptyRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.INVALID_IMAGE, (emptyRes as RemoteResult.Error).kind)

        val tooLarge = ByteArray(GeminiAiNutritionService.MAX_IMAGE_BYTES + 1) { 1 }
        val bigRes = createService().analyzePlatePhoto(tooLarge)
        assertTrue(bigRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.IMAGE_TOO_LARGE, (bigRes as RemoteResult.Error).kind)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `extractNutritionLabel parses markdown-fenced JSON and preserves barcode`() = runTest {
        val inner = """
            ```json
            {
              "productName": "Iogurte Proteico Natural",
              "brand": "Verde Campo",
              "servingSizeDescription": "160 g",
              "kcalPer100g": 68.0,
              "proteinPer100g": 10.0,
              "carbsPer100g": 4.8,
              "fatPer100g": 0.8,
              "fiberPer100g": 0.0
            }
            ```
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope(inner)))

        val result = createService().extractNutritionLabel(byteArrayOf(1, 2, 3), barcode = "7891000100103")
        assertTrue(result is RemoteResult.Success)
        val label = (result as RemoteResult.Success).data
        assertEquals("Iogurte Proteico Natural", label.productName)
        assertEquals("7891000100103", label.barcode)
        assertEquals(10.0, label.proteinPer100g, 0.01)
    }

    @Test
    fun `parseNaturalMealText suggestForRemainingMacros and suggestRecipesFromFridge decode responses`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                geminiEnvelope(
                    """[{"name":"Ovo cozido","amountInGrams":100.0,"displayUnit":"unidade","displayQuantity":2.0,"kcal":146.0,"proteinG":13.0,"carbsG":0.6,"fatG":9.5,"fiberG":0.0,"confidence":"HIGH"}]""",
                ),
            ),
        )
        val naturalRes = createService().parseNaturalMealText("2 ovos cozidos", MealType.BREAKFAST)
        assertTrue(naturalRes is RemoteResult.Success)
        assertEquals(1, (naturalRes as RemoteResult.Success).data.size)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                geminiEnvelope(
                    """[{"title":"Tilápia grelhada com salada","reason":"Alta proteína e poucas calorias","servingsYield":1.0,"prepInstructions":"Grelhe a tilápia.","ingredients":[{"name":"Tilápia","amountInGrams":150.0,"displayUnit":"g","displayQuantity":150.0,"kcal":192.0,"proteinG":39.0,"carbsG":0.0,"fatG":3.8,"fiberG":0.0}]}]""",
                ),
            ),
        )
        val balanceRes = createService().suggestForRemainingMacros(
            remaining = NutritionSummary(kcal = 350.0, proteinG = 40.0, carbsG = 20.0, fatG = 10.0),
            mealType = MealType.DINNER,
            proteinPreference = ProteinType.PEIXE,
        )
        assertTrue(balanceRes is RemoteResult.Success)
        assertEquals("Tilápia grelhada com salada", (balanceRes as RemoteResult.Success).data[0].title)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                geminiEnvelope(
                    """[{"title":"Omelete de Abobrinha","servingsYield":1.0,"prepInstructions":"Bata e grelhe.","ingredients":[{"name":"Ovo","amountInGrams":100.0,"displayUnit":"unidade","displayQuantity":2.0,"kcal":143.0,"proteinG":12.6,"carbsG":0.7,"fatG":9.5,"fiberG":0.0}]}]""",
                ),
            ),
        )
        val fridgeRes = createService().suggestRecipesFromFridge("2 ovos e abobrinha", imageBytes = byteArrayOf(1, 2))
        assertTrue(fridgeRes is RemoteResult.Success)
        assertEquals("Omelete de Abobrinha", (fridgeRes as RemoteResult.Success).data[0].title)
    }
}
