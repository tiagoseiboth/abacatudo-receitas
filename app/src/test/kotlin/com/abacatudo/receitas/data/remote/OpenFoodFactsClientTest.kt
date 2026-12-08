package com.abacatudo.receitas.data.remote

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenFoodFactsClientTest {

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

    private fun createClient(
        isOnline: Boolean = true,
        client: OkHttpClient = OkHttpClient(),
    ): OpenFoodFactsClient = OpenFoodFactsClient(
        baseUrl = mockWebServer.url("/").toString(),
        isOnline = { isOnline },
        okHttpClient = client,
    )

    @Test
    fun `fetchProductByBarcode parses pt-BR product and nutriments`() = runTest {
        val body = """
            {
              "status": 1,
              "product": {
                "product_name": "Greek Yogurt",
                "product_name_pt": "Iogurte Grego Natural",
                "brands": "Marca Brasil",
                "serving_size": "100g",
                "nutriments": {
                  "energy-kcal_100g": 85.0,
                  "proteins_100g": "8.5",
                  "carbohydrates_100g": 6.2,
                  "fat_100g": 2.4,
                  "fiber_100g": 0.0
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val result = createClient().fetchProductByBarcode("7891000100103")
        assertTrue(result is RemoteResult.Success)
        val product = (result as RemoteResult.Success).data
        assertEquals("Iogurte Grego Natural", product.name)
        assertEquals("Marca Brasil", product.brand)
        assertEquals(85.0, product.kcalPer100g, 0.01)
        assertEquals(8.5, product.proteinPer100g, 0.01)
    }

    @Test
    fun `fetchProductByBarcode converts energy-kj when kcal missing and returns NOT_FOUND when incomplete or status 0`() = runTest {
        val kjBody = """
            {
              "status": 1,
              "product": {
                "product_name": "Biscoito Integral",
                "nutriments": {
                  "energy-kj_100g": 1673.6,
                  "proteins_100g": 9.0,
                  "carbohydrates_100g": 65.0,
                  "fat_100g": 11.0
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(kjBody))
        val kjRes = createClient().fetchProductByBarcode("7891234567890")
        assertTrue(kjRes is RemoteResult.Success)
        assertEquals(400.0, (kjRes as RemoteResult.Success).data.kcalPer100g, 0.5)

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"status": 0}"""))
        val notFoundRes = createClient().fetchProductByBarcode("7890000000001")
        assertTrue(notFoundRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.NOT_FOUND, (notFoundRes as RemoteResult.Error).kind)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"status":1,"product":{"product_name":"Água","nutriments":{}}}"""),
        )
        val incompleteRes = createClient().fetchProductByBarcode("7890000000002")
        assertTrue(incompleteRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.NOT_FOUND, (incompleteRes as RemoteResult.Error).kind)
    }

    @Test
    fun `handles invalid barcode offline HTTP 404 and timeout`() = runTest {
        val invalid = createClient().fetchProductByBarcode("abc-12")
        assertEquals(RemoteErrorKind.PARSE_ERROR, (invalid as RemoteResult.Error).kind)

        val offline = createClient(isOnline = false).fetchProductByBarcode("7891000100103")
        assertEquals(RemoteErrorKind.OFFLINE, (offline as RemoteResult.Error).kind)

        mockWebServer.enqueue(MockResponse().setResponseCode(404))
        val notFound404 = createClient().fetchProductByBarcode("7891000100103")
        assertEquals(RemoteErrorKind.NOT_FOUND, (notFound404 as RemoteResult.Error).kind)

        mockWebServer.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val shortClient = OkHttpClient.Builder()
            .connectTimeout(250, TimeUnit.MILLISECONDS)
            .readTimeout(250, TimeUnit.MILLISECONDS)
            .build()
        val timeoutRes = createClient(client = shortClient).fetchProductByBarcode("7891000100103")
        assertEquals(RemoteErrorKind.TIMEOUT, (timeoutRes as RemoteResult.Error).kind)
    }

    @Test
    fun `converts per-serving data without leaking _value into 100g and handles numeric product names`() = runTest {
        val body = """
            {
              "status": 1,
              "product": {
                "product_name": "2.0",
                "brands": "Nescau, Nestlé",
                "serving_size": "20 g",
                "serving_quantity": 20,
                "nutrition_data_per": "serving",
                "nutriments": {
                  "energy-kcal_value": 73,
                  "energy-kcal_serving": 73,
                  "proteins_serving": 0.6,
                  "carbohydrates_serving": 17.0,
                  "fat_serving": 0.0,
                  "fiber_serving": 0.9
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val result = createClient().fetchProductByBarcode("7891000053508")
        assertTrue(result is RemoteResult.Success)
        val product = (result as RemoteResult.Success).data
        assertEquals("Nescau 2.0", product.name)
        assertEquals(365.0, product.kcalPer100g, 0.1)
        assertEquals(3.0, product.proteinPer100g, 0.1)
        assertEquals(85.0, product.carbsPer100g, 0.1)
        assertEquals(4.5, product.fiberPer100g, 0.1)
        assertEquals(20.0, product.servingQuantityGrams!!, 0.01)
        assertNull(product.dataQualityWarningPtBr)
    }

    @Test
    fun `respects energy_100g unit and energy-kcal_unit kJ conversion`() = runTest {
        val body = """
            {
              "status": 1,
              "product": {
                "product_name": "Leite Integral",
                "nutrition_data_per": "100ml",
                "serving_size": "1 portion (200 ml)",
                "nutriments": {
                  "energy-kcal_100g": 246.856,
                  "energy-kcal_unit": "kJ",
                  "proteins_100g": 3.3,
                  "carbohydrates_100g": 4.65,
                  "fat_100g": 3.0
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val result = createClient().fetchProductByBarcode("7896051111016")
        assertTrue(result is RemoteResult.Success)
        val product = (result as RemoteResult.Success).data
        assertEquals("100ml", product.nutritionDataPer)
        assertEquals(59.0, product.kcalPer100g, 0.2)
        assertEquals(200.0, product.servingQuantityGrams!!, 0.01)
        assertNull(product.dataQualityWarningPtBr)
    }

    @Test
    fun `prepared-only product returns NOT_FOUND explaining pronto para consumo`() = runTest {
        val body = """
            {
              "status": 1,
              "product": {
                "product_name": "Achocolatado em pó",
                "nutriments": {
                  "energy-kcal_prepared_100g": 86,
                  "proteins_prepared_100g": 3.5,
                  "carbohydrates_prepared_100g": 13,
                  "fat_prepared_100g": 2.1
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val result = createClient().fetchProductByBarcode("7891000412855")
        assertTrue(result is RemoteResult.Error)
        val err = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.NOT_FOUND, err.kind)
        assertTrue(err.messagePtBr.contains("pronto para consumo"))
    }

    @Test
    fun `flags Atwater divergence and macro sum over 105g while tolerating minor label rounding`() = runTest {
        // Caso 1: divergência severa Atwater (kcal 860 vs ~200 kcal pelos macros)
        val badAtwaterBody = """
            {
              "status": 1,
              "product": {
                "product_name": "Produto Inconsistente",
                "nutriments": {
                  "energy-kcal_100g": 860.0,
                  "proteins_100g": 10.0,
                  "carbohydrates_100g": 30.0,
                  "fat_100g": 4.0
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(badAtwaterBody))
        val badRes = createClient().fetchProductByBarcode("7891000000001") as RemoteResult.Success
        assertNotNull(badRes.data.dataQualityWarningPtBr)

        // Caso 2: soma de macros > 105 g
        val over100Body = """
            {
              "status": 1,
              "product": {
                "product_name": "Macros Somam Demais",
                "nutriments": {
                  "energy-kcal_100g": 500.0,
                  "proteins_100g": 40.0,
                  "carbohydrates_100g": 50.0,
                  "fat_100g": 25.0
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(over100Body))
        val overRes = createClient().fetchProductByBarcode("7891000000002") as RemoteResult.Success
        assertNotNull(overRes.data.dataQualityWarningPtBr)

        // Caso 3: arredondamento leve (Pão 252 vs ~257 kcal) não gera falso alarme
        val okBreadBody = """
            {
              "status": 1,
              "product": {
                "product_name": "Pão de Forma",
                "serving_size": "30 g (4 unidades)",
                "nutriments": {
                  "energy-kcal_100g": 252.0,
                  "proteins_100g": 8.4,
                  "carbohydrates_100g": 50.0,
                  "fat_100g": 2.6
                }
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(okBreadBody))
        val okRes = createClient().fetchProductByBarcode("7891000000003") as RemoteResult.Success
        assertNull(okRes.data.dataQualityWarningPtBr)
        assertEquals(30.0, okRes.data.servingQuantityGrams!!, 0.01)
    }
}
