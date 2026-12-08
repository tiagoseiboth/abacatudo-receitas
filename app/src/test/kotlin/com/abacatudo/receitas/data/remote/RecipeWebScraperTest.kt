package com.abacatudo.receitas.data.remote

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class RecipeWebScraperTest {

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

    @Test
    fun `fetchRecipeFromUrl extracts title, yield, ingredients and instructions from Recipe JSON-LD`() = runTest {
        val html = """
            <!DOCTYPE html>
            <html lang="pt-BR">
            <head>
              <title>Bolo de Cenoura</title>
              <script type="application/ld+json">
              {
                "@context": "https://schema.org",
                "@type": "Recipe",
                "name": "Bolo de Cenoura Caseiro",
                "recipeYield": "8 porções",
                "recipeIngredient": [
                  "3 cenouras médias",
                  "3 ovos",
                  "2 xícaras de farinha de trigo"
                ],
                "recipeInstructions": [
                  "Bata as cenouras e os ovos no liquidificador.",
                  "Misture a farinha e asse por 40 minutos."
                ]
              }
              </script>
            </head>
            <body><h1>Bolo de Cenoura Caseiro</h1></body>
            </html>
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val scraper = RecipeWebScraper(isOnline = { true }, allowCleartextHttp = true)
        val result = scraper.fetchRecipeFromUrl(mockWebServer.url("/receita").toString())

        assertTrue(result is RemoteResult.Success)
        val data = (result as RemoteResult.Success).data
        assertEquals("Bolo de Cenoura Caseiro", data.title)
        assertEquals(8.0, data.servingsYield, 0.001)
        assertEquals(
            listOf("3 cenouras médias", "3 ovos", "2 xícaras de farinha de trigo"),
            data.ingredientLines,
        )
        assertTrue(data.prepInstructions.contains("Bata as cenouras"))
        assertTrue(data.prepInstructions.contains("Misture a farinha"))
    }

    @Test
    fun `fetchRecipeFromUrl extracts Recipe from JSON-LD @graph list with HowToStep`() = runTest {
        val html = """
            <!DOCTYPE html>
            <html lang="pt-BR">
            <head>
              <script type="application/ld+json">
              {
                "@context": "https://schema.org",
                "@graph": [
                  { "@type": "WebPage", "name": "Site de Receitas" },
                  {
                    "@type": "Recipe",
                    "name": "Omelete Proteica",
                    "recipeYield": ["2 porções", "2"],
                    "recipeIngredient": ["2 ovos", "100 g de queijo minas"],
                    "recipeInstructions": [
                      { "@type": "HowToStep", "text": "Bata os ovos com sal." },
                      { "@type": "HowToStep", "text": "Doure na frigideira com o queijo." }
                    ]
                  }
                ]
              }
              </script>
            </head>
            <body><p>Conteúdo da página</p></body>
            </html>
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val scraper = RecipeWebScraper(isOnline = { true }, allowCleartextHttp = true)
        val result = scraper.fetchRecipeFromUrl(mockWebServer.url("/omelete").toString())

        assertTrue(result is RemoteResult.Success)
        val data = (result as RemoteResult.Success).data
        assertEquals("Omelete Proteica", data.title)
        assertEquals(2.0, data.servingsYield, 0.001)
        assertEquals(listOf("2 ovos", "100 g de queijo minas"), data.ingredientLines)
        assertTrue(data.prepInstructions.contains("Bata os ovos com sal."))
        assertTrue(data.prepInstructions.contains("Doure na frigideira com o queijo."))
    }

    @Test
    fun `fetchRecipeFromUrl without JSON-LD extracts clean readable text without script or style`() = runTest {
        val html = """
            <!DOCTYPE html>
            <html lang="pt-BR">
            <head>
              <title>Vitamina de Abacate - Receitas</title>
              <style>.banner { color: red; } .hidden-css { display: none; }</style>
              <script>console.log("tracking_secret_payload"); var ad = 1;</script>
            </head>
            <body>
              <h1>Vitamina de Abacate</h1>
              <p>Rendimento: 2 porções</p>
              <h2>Ingredientes</h2>
              <ul>
                <li>1/2 abacate maduro</li>
                <li>300 ml de leite desnatado</li>
              </ul>
              <h2>Modo de preparo</h2>
              <p>Bata tudo no liquidificador até ficar cremoso.</p>
              <script>window.alert("inline_script_noise");</script>
            </body>
            </html>
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val scraper = RecipeWebScraper(isOnline = { true }, allowCleartextHttp = true)
        val result = scraper.fetchRecipeFromUrl(mockWebServer.url("/vitamina").toString())

        assertTrue(result is RemoteResult.Success)
        val data = (result as RemoteResult.Success).data
        assertTrue(data.rawReadableText.contains("Vitamina de Abacate"))
        assertTrue(data.rawReadableText.contains("1/2 abacate maduro"))
        assertTrue(data.rawReadableText.contains("Bata tudo no liquidificador"))
        assertFalse(data.rawReadableText.contains("tracking_secret_payload"))
        assertFalse(data.rawReadableText.contains("inline_script_noise"))
        assertFalse(data.rawReadableText.contains("hidden-css"))
        assertFalse(data.rawReadableText.contains("<script"))
        assertFalse(data.rawReadableText.contains("<style"))
    }

    @Test
    fun `fetchRecipeFromUrl returns SCRAPE_BLOCKED on HTTP 403 with pt-BR guidance to paste text`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(403).setBody("Forbidden"))

        val scraper = RecipeWebScraper(isOnline = { true }, allowCleartextHttp = true)
        val result = scraper.fetchRecipeFromUrl(mockWebServer.url("/bloqueado").toString())

        assertTrue(result is RemoteResult.Error)
        val error = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.SCRAPE_BLOCKED, error.kind)
        assertTrue(error.messagePtBr.lowercase().contains("col"))
    }

    @Test
    fun `fetchRecipeFromUrl returns OFFLINE without HTTP request when offline`() = runTest {
        val scraper = RecipeWebScraper(isOnline = { false })
        val result = scraper.fetchRecipeFromUrl(mockWebServer.url("/offline").toString())

        assertTrue(result is RemoteResult.Error)
        val error = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.OFFLINE, error.kind)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `fetchRecipeFromUrl returns friendly error on invalid URL without throwing`() = runTest {
        val scraper = RecipeWebScraper(isOnline = { true })
        val result = scraper.fetchRecipeFromUrl("nao-e-uma-url-valida")

        assertTrue(result is RemoteResult.Error)
        val error = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.NETWORK_ERROR, error.kind)
        assertTrue(error.messagePtBr.isNotBlank())
    }

    @Test
    fun `fetchRecipeFromUrl returns TIMEOUT on socket timeout`() = runTest {
        mockWebServer.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val shortTimeoutClient = OkHttpClient.Builder()
            .connectTimeout(300, TimeUnit.MILLISECONDS)
            .readTimeout(300, TimeUnit.MILLISECONDS)
            .build()

        val scraper = RecipeWebScraper(okHttpClient = shortTimeoutClient, isOnline = { true }, allowCleartextHttp = true)
        val result = scraper.fetchRecipeFromUrl(mockWebServer.url("/lento").toString())

        assertTrue(result is RemoteResult.Error)
        assertEquals(RemoteErrorKind.TIMEOUT, (result as RemoteResult.Error).kind)
    }

    @Test
    fun `fetchRecipeFromUrl rejects cleartext http URL by default aligned with manifest`() = runTest {
        val scraper = RecipeWebScraper(isOnline = { true })
        val result = scraper.fetchRecipeFromUrl("http://example.com/receita")

        assertTrue(result is RemoteResult.Error)
        val error = result as RemoteResult.Error
        assertEquals(RemoteErrorKind.NETWORK_ERROR, error.kind)
        assertTrue(error.messagePtBr.contains("https://"))
        assertEquals(0, mockWebServer.requestCount)
    }
}
