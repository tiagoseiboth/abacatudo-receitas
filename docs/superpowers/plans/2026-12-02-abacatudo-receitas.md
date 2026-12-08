# Abacatudo Receitas Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Construir do zero o aplicativo Android nativo **Abacatudo Receitas** em Kotlin e Jetpack Compose para controle diário de calorias e macronutrientes por receita e alimento avulso, com modo híbrido offline-first (base TACO) e inteligência online via API do Gemini (busca detalhada, refinamento de importação e balão de fala do Abacate Flutuante).

**Architecture:** Aplicativo Android nativo offline-first em camadas (`ui/` Compose + ViewModels `StateFlow`, `domain/` calculadoras e parsers puros testáveis em JVM, `data/local/` Room + DataStore + JSON TACO/receitas embutidos, e `data/remote/` OkHttp + Jsoup + `AiNutritionService` isolado para a API REST do Gemini), conectado por injeção de dependência manual (`AppContainer`) no `AbacatudoApplication`.

**Tech Stack:** Android CLI (`empty-activity`, AGP 9), Kotlin, Jetpack Compose + Material 3 (tema Verde-Claro Abacate), Navigation Compose, Room + KSP, Jetpack DataStore Preferences, OkHttp 4, Kotlinx Serialization JSON, Jsoup, JUnit 4, Kotlinx Coroutines Test, MockWebServer.

**Spec:** `docs/superpowers/specs/2026-12-02-abacatudo-receitas-design.md`

---

## Global Constraints

- Nome do app: **Abacatudo Receitas** (`applicationId` / `namespace`: `com.abacatudo.receitas`).
- Idioma: **100% `pt-BR`** na UI, catálogo TACO inicial, receitas embutidas e prompts/respostas do Gemini.
- Compatibilidade: `minSdk = 26` (Android 8.0), JDK 21, Gradle `9.9.3`, Android SDK Platform `37.2` / Build-Tools `37.0.0`.
- Anti-objetivos estritos: **zero anúncios**, **zero paywalls/assinaturas**, **zero login/conta** e **zero backend proxy**.
- Offline-first: nenhum fluxo principal trava ou falha sem internet ou sem chave da API do Gemini configurada.
- Paleta Material 3 Abacate — Claro: fundo `#F5FBE9`, cartões `#FFFFFF`, borda `#DCEBC7`, primária `#568F2D` (escura `#3A661C`), container `#DFF2B8`, texto `#1C2E14` / `#4B6440`, acentos Proteína `#2B8A6E`, Carboidrato `#E5A91A`, Gordura `#DF4E42`, Caroço `#8C4B1E`. Escuro: fundo `#121A10`, cartões `#1A2617`, borda `#2A3C24`, primária `#A7D96C`, texto sobre primária `#14240D`.
- Assets de referência em `docs/superpowers/specs/assets/icone-abacate.jpg` e `mascote-abacate.jpg` copiados para os recursos do app (`mipmap` / `drawable-nodpi`).
- Endpoint Gemini: `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent` com `responseMimeType = "application/json"`; chave configurável na aba Perfil (DataStore) com fallback opcional em `local.properties` (`GEMINI_API_KEY`, nunca versionada).
- Controle de versão: `git` não está instalado nesta máquina; valide cada tarefa com `.\gradlew.bat testDebugUnitTest` (e `assembleDebug` nos marcos de UI). Caso inicialize git depois, faça commit ao final de cada tarefa.

## Review Focus

1. **Quantidades inválidas (`<= 0`) em receitas e registros:** `servingsYield <= 0`, `servingsConsumed <= 0` ou `amountInGrams <= 0` não podem causar `NaN`, `Infinity` ou valores negativos — fixado em `RecipeNutritionCalculatorTest` (Task 2).
2. **Déficit agressivo abaixo do piso seguro:** perfis leves com déficit intenso não podem gerar meta menor que `1200 kcal` (feminino) ou `1500 kcal` (masculino) — fixado em `GoalCalculatorTest` (Task 2).
3. **Falhas e respostas sujas da API do Gemini:** erros HTTP `401`/`403` (chave inválida), `429` (limite), timeout ou JSON envolvido em blocos markdown ```` ```json ```` devem retornar erro amigável em `pt-BR` ou limpar o wrapper sem quebrar — fixado em `GeminiAiNutritionServiceTest` (Task 5).
4. **Texto brasileiro variado na importação e busca:** acentos, frações (`1/2`, `1,5`), medidas caseiras (`colher de sopa`, `xícara`, `unid.`) e ingredientes desconhecidos devem ser normalizados e sinalizados como `UNRESOLVED` em vez de descartados — fixado em `LocalRecipeTextParserTest` e `FoodMatcherTest` (Task 3).
5. **Preservação histórica de metas e snapshots:** alterar a meta no Perfil ou editar/excluir uma receita ou alimento não pode alterar calorias nem metas de dias passados no Histórico — fixado em `GoalHistoryResolverTest` (Task 4) e `DiaryRepositorySnapshotTest` (Task 4).

---

## File Structure

```text
abacatudo-receitas/
├── docs/superpowers/specs/2026-12-02-abacatudo-receitas-design.md
├── docs/superpowers/plans/2026-12-02-abacatudo-receitas.md
├── gradle/libs.versions.toml
├── build.gradle.kts / settings.gradle.kts / local.properties (.gitignore)
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── assets/
        │   │   ├── taco_foods_pt_br.json
        │   │   └── builtin_recipes_pt_br.json
        │   ├── res/
        │   │   ├── drawable-nodpi/mascote_abacate.jpg
        │   │   ├── mipmap-*/ic_launcher*.png (derivados de icone-abacate.jpg)
        │   │   └── values/strings.xml
        │   └── java/com/abacatudo/receitas/
        │       ├── AbacatudoApplication.kt
        │       ├── MainActivity.kt
        │       ├── di/AppContainer.kt
        │       ├── domain/model/{DomainModels.kt}
        │       ├── domain/calculator/{GoalCalculator.kt, RecipeNutritionCalculator.kt, GoalHistoryResolver.kt}
        │       ├── domain/parser/{TextNormalizer.kt, LocalRecipeTextParser.kt, FoodMatcher.kt}
        │       ├── data/local/{AbacatudoDatabase.kt, Converters.kt, DatabaseSeeder.kt, SettingsDataStore.kt}
        │       ├── data/local/entity/{Entities.kt}
        │       ├── data/local/dao/{Daos.kt}
        │       ├── data/repository/{DiaryRepository.kt, RecipeRepository.kt, FoodRepository.kt, ProfileRepository.kt}
        │       ├── data/remote/{ConnectivityObserver.kt, RecipeWebScraper.kt, AiNutritionService.kt, GeminiAiNutritionService.kt}
        │       └── ui/
        │           ├── theme/{Color.kt, Theme.kt, Type.kt}
        │           ├── navigation/{AbacatudoNavHost.kt, Screen.kt}
        │           ├── components/{MacroComponents.kt, FloatingAvocadoAssistant.kt}
        │           └── screens/
        │               ├── onboarding/{OnboardingScreen.kt, OnboardingViewModel.kt}
        │               ├── hoje/{HojeScreen.kt, HojeViewModel.kt, MealQuickPickerSheet.kt}
        │               ├── receitas/{ReceitasScreen.kt, ReceitasViewModel.kt}
        │               ├── criar/{CriarEditarReceitaScreen.kt, CriarEditarReceitaViewModel.kt}
        │               ├── importar/{ImportarReceitaScreen.kt, ImportarReceitaViewModel.kt}
        │               ├── detalhe/{DetalheReceitaScreen.kt, DetalheReceitaViewModel.kt}
        │               ├── historico/{HistoricoScreen.kt, HistoricoViewModel.kt}
        │               └── perfil/{PerfilScreen.kt, PerfilViewModel.kt}
        └── test/java/com/abacatudo/receitas/
            ├── domain/calculator/{GoalCalculatorTest.kt, RecipeNutritionCalculatorTest.kt, GoalHistoryResolverTest.kt}
            ├── domain/parser/{LocalRecipeTextParserTest.kt, FoodMatcherTest.kt}
            ├── data/repository/DiaryRepositorySnapshotTest.kt
            └── data/remote/{RecipeWebScraperTest.kt, GeminiAiNutritionServiceTest.kt}
```

---

### Task 1: Scaffold do Projeto Android, Dependências, Ícone/Mascote e Tema Abacate

**Files:**
- Create: Projeto base via `android create empty-activity` em `C:\Users\letig\.gemini\antigravity\scratch\abacatudo-receitas`
- Modify: `gradle/libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/drawable-nodpi/mascote_abacate.jpg`, `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png` (e demais densidades via ferramenta padrão / script Python ou Java `ImageIO` no build setup a partir de `icone-abacate.jpg`)
- Create: `app/src/main/java/com/abacatudo/receitas/ui/theme/Color.kt`, `Theme.kt`, `Type.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/ui/theme/AbacatudoThemeTokensTest.kt`

**Interfaces:**
- Produces:
  - `AbacatudoTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)` em `com.abacatudo.receitas.ui.theme`
  - `AbacatudoMacroColors` (`proteinColor`, `carbsColor`, `fatColor`, `pitAccentColor`, `cardBorderColor`) acessível via `LocalAbacatudoColors`

- [ ] **Step 1: Gerar projeto base com `android create` sem apagar `docs/`**

Execute no workspace temporário ou `--force` cuidando para preservar `docs/`:
```powershell
android create empty-activity --name="Abacatudo Receitas" --namespace="com.abacatudo.receitas" --application-id="com.abacatudo.receitas" --min-sdk=26 --output="C:\Users\letig\.gemini\antigravity\scratch\abacatudo-receitas-tmp"
```
Mova os arquivos gerados para `abacatudo-receitas/` mantendo `docs/` intacto e apague a pasta temporária.

- [ ] **Step 2: Configurar Gradle, KSP, Room, DataStore, OkHttp, Kotlinx Serialization, Jsoup, Navigation Compose, MockWebServer e `BuildConfig.GEMINI_API_KEY`**

Atualize `gradle/libs.versions.toml` e `app/build.gradle.kts`:
- Ative `buildFeatures { compose = true; buildConfig = true }` e `minSdk = 26`.
- Adicione `ksp`, `room-runtime`/`room-ktx`/`room-compiler`, `datastore-preferences`, `navigation-compose`, `material-icons-extended`, `okhttp`, `kotlinx-serialization-json`, `jsoup`, `junit`, `kotlinx-coroutines-test`, `mockwebserver`.
- Leia `GEMINI_API_KEY` opcional de `local.properties` para `buildConfigField("String", "DEFAULT_GEMINI_API_KEY", "\"$geminiKey\"")` (string vazia se ausente).
- Adicione `INTERNET` e `ACCESS_NETWORK_STATE` em `AndroidManifest.xml` e `usesCleartextTraffic="false"`.

- [ ] **Step 3: Copiar `mascote_abacate.jpg` e gerar `ic_launcher` a partir de `docs/superpowers/specs/assets/icone-abacate.jpg`**

Copie `mascote-abacate.jpg` para `app/src/main/res/drawable-nodpi/mascote_abacate.jpg` e gere os ícones `ic_launcher.png` / `ic_launcher_round.png` nas densidades mipmap a partir de `icone-abacate.jpg` (com recorte quadrado centralizado).

- [ ] **Step 4: Escrever teste de contraste/tokens do tema e implementar `Color.kt`, `Type.kt` e `Theme.kt`**

Em `AbacatudoThemeTokensTest.kt`:
```kotlin
@Test
fun `light and dark palettes match avocado spec hex codes`() {
    assertEquals(Color(0xFFF5FBE9), AvocadoLightColors.background)
    assertEquals(Color(0xFF568F2D), AvocadoLightColors.primary)
    assertEquals(Color(0xFFDFF2B8), AvocadoLightColors.primaryContainer)
    assertEquals(Color(0xFF121A10), AvocadoDarkColors.background)
    assertEquals(Color(0xFFA7D96C), AvocadoDarkColors.primary)
}
```
Execute `.\gradlew.bat testDebugUnitTest` (falha antes da implementação, passa após implementar `Color.kt`, `Theme.kt` e `Type.kt`).

- [ ] **Step 5: Verificar build inicial**

Execute: `.\gradlew.bat testDebugUnitTest assembleDebug`  
Expected: `BUILD SUCCESSFUL` com zero erros de compilação ou recursos.

---

### Task 2: Modelos de Domínio, `GoalCalculator` e `RecipeNutritionCalculator`

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/domain/model/DomainModels.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/domain/calculator/GoalCalculator.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/domain/calculator/RecipeNutritionCalculator.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/domain/calculator/GoalCalculatorTest.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/domain/calculator/RecipeNutritionCalculatorTest.kt`

**Interfaces:**
- Produces:
  - Enums/Models: `BiologicalSex`, `ActivityLevel(factor)`, `GoalPace(dailyDeficitKcal)`, `MealType`, `RecipeSource`, `IngredientResolutionStatus`, `LogEntryType`, `HouseholdMeasure(name, grams)`, `NutritionSummary(kcal, proteinG, carbsG, fatG, fiberG)`, `DailyGoal(calorieGoal, proteinGoalG, carbsGoalG, fatGoalG, hitSafetyFloor)`
  - `object GoalCalculator { fun calculate(sex: BiologicalSex, age: Int, heightCm: Int, weightKg: Double, activityLevel: ActivityLevel, goalPace: GoalPace): DailyGoal }`
  - `object RecipeNutritionCalculator { fun calculateIngredient(foodPer100g: NutritionSummary, amountInGrams: Double): NutritionSummary; fun calculateRecipe(ingredients: List<NutritionSummary>, servingsYield: Double): RecipeNutritionBreakdown; fun scaleByServings(perServing: NutritionSummary, servingsConsumed: Double): NutritionSummary }`

- [ ] **Step 1: Escrever testes que falham para `GoalCalculatorTest` (incluindo piso seguro de `Review Focus #2`)**

```kotlin
@Test
fun `mifflin st jeor with moderate activity and 500 deficit returns 30-40-30 macros`() { ... }

@Test
fun `aggressive deficit clamps to 1200 kcal floor for female and 1500 for male`() {
    val female = GoalCalculator.calculate(BiologicalSex.FEMALE, 35, 155, 50.0, ActivityLevel.SEDENTARY, GoalPace.INTENSE_750)
    assertEquals(1200, female.calorieGoal)
    assertTrue(female.hitSafetyFloor)

    val male = GoalCalculator.calculate(BiologicalSex.MALE, 45, 165, 58.0, ActivityLevel.SEDENTARY, GoalPace.INTENSE_750)
    assertEquals(1500, male.calorieGoal)
    assertTrue(male.hitSafetyFloor)
}
```

- [ ] **Step 2: Escrever testes que falham para `RecipeNutritionCalculatorTest` (incluindo guarda `<= 0` de `Review Focus #1`)**

```kotlin
@Test
fun `calculateRecipe divides total nutrition by servingsYield`() { ... }

@Test
fun `zero or negative servingsYield or grams clamps safely without NaN`() {
    val ing = RecipeNutritionCalculator.calculateIngredient(
        NutritionSummary(kcal = 165.0, proteinG = 31.0, carbsG = 0.0, fatG = 3.6, fiberG = 0.0),
        amountInGrams = -50.0
    )
    assertEquals(0.0, ing.kcal, 0.01)

    val breakdown = RecipeNutritionCalculator.calculateRecipe(listOf(NutritionSummary(400.0, 30.0, 20.0, 10.0, 2.0)), servingsYield = 0.0)
    assertEquals(400.0, breakdown.perServing.kcal, 0.01)
}
```

- [ ] **Step 3: Executar testes para confirmar falha**

Execute: `.\gradlew.bat testDebugUnitTest --tests "*.GoalCalculatorTest" --tests "*.RecipeNutritionCalculatorTest"`  
Expected: FAIL (classes ainda não existem).

- [ ] **Step 4: Implementar `DomainModels.kt`, `GoalCalculator.kt` e `RecipeNutritionCalculator.kt`**

- `GoalCalculator`: Mifflin-St Jeor (`+5` M / `-161` F) × fator (`1.20`, `1.375`, `1.55`, `1.725`) − déficit (`0`, `250`, `500`, `750`), piso `1200` F / `1500` M, split `30% / 40% / 30%` dividido por `4`, `4`, `9`.
- `RecipeNutritionCalculator`: `coerceAtLeast(0.0)` em gramas e `coerceAtLeast(1.0)` como divisor seguro para `servingsYield <= 0`.

- [ ] **Step 5: Executar testes e confirmar aprovação**

Execute: `.\gradlew.bat testDebugUnitTest`  
Expected: PASS em todos os testes de domínio.

---

### Task 3: Normalização em Português, Parser Local de Texto e `FoodMatcher`

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/domain/parser/TextNormalizer.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/domain/parser/LocalRecipeTextParser.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/domain/parser/FoodMatcher.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/domain/parser/LocalRecipeTextParserTest.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/domain/parser/FoodMatcherTest.kt`

**Interfaces:**
- Consumes: `DomainModels.kt`
- Produces:
  - `object TextNormalizer { fun normalize(text: String): String }` (remove acentos via NFD, converte para minúsculas, colapsa espaços)
  - `data class ParsedIngredientLine(val rawLine: String, val quantity: Double, val unit: String, val ingredientName: String)`
  - `data class ParsedRecipeDraft(val title: String, val servingsYield: Double, val ingredients: List<ParsedIngredientLine>, val prepInstructions: String)`
  - `object LocalRecipeTextParser { fun parse(rawText: String): ParsedRecipeDraft }`
  - `data class MatchedIngredientResult(val parsed: ParsedIngredientLine, val foodId: Long?, val foodName: String?, val amountInGrams: Double, val status: IngredientResolutionStatus)`
  - `object FoodMatcher { fun match(parsed: ParsedIngredientLine, catalog: List<FoodCatalogEntry>): MatchedIngredientResult }`

- [ ] **Step 1: Escrever testes que falham para `LocalRecipeTextParserTest` e `FoodMatcherTest` (`Review Focus #4`)**

Cobrir:
- Frações brasileiras (`"1/2 xícara de aveia em flocos"`, `"1,5 colher de sopa de azeite de oliva"`, `"2 ovos médios"`).
- Acentos e termos compostos (`"Peito de frango grelhado — 300 g"`).
- Ingrediente desconhecido (`"1 pitada de pó mágico"` → `status == IngredientResolutionStatus.UNRESOLVED`, `foodId == null`).
- Bloco completo com título, `"Rende 4 porções"`, `"Ingredientes:"` e `"Modo de preparo:"`.

- [ ] **Step 2: Executar testes para confirmar falha**

Execute: `.\gradlew.bat testDebugUnitTest --tests "*.LocalRecipeTextParserTest" --tests "*.FoodMatcherTest"`  
Expected: FAIL.

- [ ] **Step 3: Implementar `TextNormalizer.kt`, `LocalRecipeTextParser.kt` e `FoodMatcher.kt`**

- `LocalRecipeTextParser`: reconhece cabeçalhos (`ingredientes`, `preparo`, `rendimento`/`porcoes`), parseia frações (`1/2`, `1 1/2`, `1,5`) e unidades brasileiras (`g`, `kg`, `ml`, `l`, `colher(es) de sopa/cha`, `xicara(s)`, `unid(ade)`).
- `FoodMatcher`: normaliza tokens, prioriza correspondência exata ou por prefixo/subconjunto de tokens contra `FoodCatalogEntry` e converte unidade caseira para gramas usando `householdMeasures` do alimento (ou fallback padrão `colher de sopa = 15g`, `colher de chá = 5g`, `xícara = 160g`, `unid = 80g` apenas quando gramas diretas não forem informadas).

- [ ] **Step 4: Executar testes e confirmar aprovação**

Execute: `.\gradlew.bat testDebugUnitTest`  
Expected: PASS.

---

### Task 4: Banco Local Room, Assets TACO/Receitas, `GoalHistoryResolver`, DataStore, Repositórios e `AppContainer`

**Files:**
- Create: `app/src/main/assets/taco_foods_pt_br.json` (~220 alimentos brasileiros TACO com medidas caseiras)
- Create: `app/src/main/assets/builtin_recipes_pt_br.json` (~25 receitas brasileiras saudáveis)
- Create: `app/src/main/java/com/abacatudo/receitas/data/local/entity/Entities.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/data/local/dao/Daos.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/data/local/Converters.kt`, `AbacatudoDatabase.kt`, `DatabaseSeeder.kt`, `SettingsDataStore.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/domain/calculator/GoalHistoryResolver.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/data/repository/{ProfileRepository.kt, FoodRepository.kt, RecipeRepository.kt, DiaryRepository.kt}`
- Create: `app/src/main/java/com/abacatudo/receitas/di/AppContainer.kt`, `AbacatudoApplication.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/domain/calculator/GoalHistoryResolverTest.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/data/repository/DiaryRepositorySnapshotTest.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/data/local/AssetsValidationTest.kt`

**Interfaces:**
- Consumes: `DomainModels.kt`, `GoalCalculator`, `RecipeNutritionCalculator`, `TextNormalizer`
- Produces:
  - Room Entities exatas da spec: `UserProfileEntity`, `GoalHistoryEntity`, `FoodItemEntity`, `RecipeEntity` (com `isInLibrary`, `cachedTipsJson`, `cachedTipsUpdatedAt`), `RecipeIngredientEntity`, `MealLogEntryEntity` (com `entryType: LogEntryType`, `recipeId`, `foodItemId`, `titleSnapshot`, `servingsConsumed`, `amountInGrams`, `displayUnit`, `displayQuantity`)
  - `object GoalHistoryResolver { fun resolveGoalForDate(date: String, history: List<GoalHistorySnapshot>, fallbackCurrent: DailyGoal): DailyGoal }`
  - `ProfileRepository`, `FoodRepository`, `RecipeRepository`, `DiaryRepository` e `SettingsDataStore` (`geminiApiKeyFlow`, `saveGeminiApiKey(key)`, `themePreferenceFlow`)

- [ ] **Step 1: Escrever testes que falham para `GoalHistoryResolverTest`, `DiaryRepositorySnapshotTest` (`Review Focus #5`) e `AssetsValidationTest`**

- `GoalHistoryResolverTest`: verifica que uma alteração de meta em `2026-12-01` não muda a meta retornada para `2026-11-28`, mas aplica a nova meta para `2026-12-01` e `2026-12-02`.
- `DiaryRepositorySnapshotTest` (com DAOs fake em memória): registra uma receita e um alimento avulso no diário, depois altera a receita/alimento e exclui o original; verifica que `MealLogEntryEntity` preserva `titleSnapshot`, `kcalConsumed` e macros intactos.
- `AssetsValidationTest`: valida que `taco_foods_pt_br.json` tem `>= 200` itens e `builtin_recipes_pt_br.json` tem `>= 20` receitas com ingredientes válidos e `servingsYield >= 1`.

- [ ] **Step 2: Executar testes para confirmar falha**

Execute: `.\gradlew.bat testDebugUnitTest --tests "*.GoalHistoryResolverTest" --tests "*.DiaryRepositorySnapshotTest" --tests "*.AssetsValidationTest"`  
Expected: FAIL.

- [ ] **Step 3: Criar `taco_foods_pt_br.json`, `builtin_recipes_pt_br.json`, entidades, DAOs, `AbacatudoDatabase`, `DatabaseSeeder`, `SettingsDataStore`, repositórios e `AppContainer`**

- `DatabaseSeeder`: executa em `Dispatchers.IO` de forma idempotente (verifica se `foodCount == 0` / `recipeCount == 0` dentro de transação) para não travar a UI na primeira abertura.
- `ProfileRepository.saveProfileAndGoal(...)`: atualiza `UserProfileEntity` e grava/atualiza `GoalHistoryEntity` com `effectiveDate = LocalDate.now().toString()`.
- `DiaryRepository`: suporta `logRecipe(...)`, `logFood(...)`, `updateEntryServings(...)`, `updateEntryGrams(...)`, `deleteEntry(...)` e fluxos reativos `observeDaySummary(date)` e `observeHistory(days)`.

- [ ] **Step 4: Executar testes e verificar compilação Room + KSP**

Execute: `.\gradlew.bat testDebugUnitTest`  
Expected: PASS em todos os testes de domínio, assets e snapshots.

---

### Task 5: Camada Online — `RecipeWebScraper`, `AiNutritionService` (`GeminiAiNutritionService`) e `ConnectivityObserver`

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/data/remote/ConnectivityObserver.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/data/remote/RecipeWebScraper.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/data/remote/AiNutritionService.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/data/remote/GeminiAiNutritionService.kt`
- Modify: `app/src/main/java/com/abacatudo/receitas/di/AppContainer.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/data/remote/RecipeWebScraperTest.kt`
- Test: `app/src/test/java/com/abacatudo/receitas/data/remote/GeminiAiNutritionServiceTest.kt`

**Interfaces:**
- Consumes: `DomainModels.kt`, `ParsedRecipeDraft`, `SettingsDataStore`
- Produces:
  - `sealed interface RemoteResult<out T> { data class Success<T>(val data: T) : RemoteResult<T>; data class Error(val kind: RemoteErrorKind, val messagePtBr: String) : RemoteResult<Nothing> }` (`RemoteErrorKind`: `OFFLINE`, `MISSING_API_KEY`, `INVALID_API_KEY`, `RATE_LIMITED`, `TIMEOUT`, `PARSE_ERROR`, `SCRAPE_BLOCKED`)
  - `interface AiNutritionService { suspend fun testConnection(apiKey: String): RemoteResult<Unit>; suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>>; suspend fun refineImportedIngredients(title: String, rawIngredients: List<String>): RemoteResult<List<AiRefinedIngredient>>; suspend fun generateHealthyTips(recipe: RecipeWithIngredients, dailyGoal: DailyGoal): RemoteResult<HealthyTipsResult> }`
  - `class RecipeWebScraper { suspend fun fetchRecipeFromUrl(url: String): RemoteResult<ScrapedRecipeContent> }`

- [ ] **Step 1: Escrever testes com `MockWebServer` para `RecipeWebScraperTest` e `GeminiAiNutritionServiceTest` (`Review Focus #3`)**

- `RecipeWebScraperTest`:
  - HTML com `<script type="application/ld+json">` (`@type: "Recipe"`) extrai título, rendimento, ingredientes e instruções.
  - HTML sem JSON-LD extrai texto limpo sem `<script>`/`<style>`.
  - Resposta HTTP `403` retorna `RemoteErrorKind.SCRAPE_BLOCKED` com mensagem orientando colar o texto.
- `GeminiAiNutritionServiceTest`:
  - Resposta `200` com JSON válido (inclusive envolto em ```` ```json ... ``` ````) desserializa `HealthyTipsResult` (`resumoEquilibrio`, `sugestoesMaisSaudavel`, `combinacoesSaudaveis`) e `List<AiRecipeCandidate>`.
  - Chave vazia retorna `RemoteErrorKind.MISSING_API_KEY` sem disparar chamada HTTP.
  - HTTP `401`/`403` → `INVALID_API_KEY`; HTTP `429` → `RATE_LIMITED`; JSON inválido → `PARSE_ERROR`.

- [ ] **Step 2: Executar testes para confirmar falha**

Execute: `.\gradlew.bat testDebugUnitTest --tests "*.RecipeWebScraperTest" --tests "*.GeminiAiNutritionServiceTest"`  
Expected: FAIL.

- [ ] **Step 3: Implementar `ConnectivityObserver`, `RecipeWebScraper`, `AiNutritionService`, `GeminiAiNutritionService` e conectar no `AppContainer`**

- `GeminiAiNutritionService` recebe `baseUrl` injetável (padrão `https://generativelanguage.googleapis.com/`) e lê a chave do `SettingsDataStore` com fallback para `BuildConfig.DEFAULT_GEMINI_API_KEY`.
- Prompts do Gemini explicitamente em `pt-BR` exigindo JSON no esquema acordado.

- [ ] **Step 4: Executar testes e confirmar aprovação**

Execute: `.\gradlew.bat testDebugUnitTest`  
Expected: PASS.

---

### Task 6: Shell de Navegação, `OnboardingScreen` e `PerfilScreen`

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/ui/navigation/Screen.kt`, `AbacatudoNavHost.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/components/MacroComponents.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/onboarding/{OnboardingScreen.kt, OnboardingViewModel.kt}`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/perfil/{PerfilScreen.kt, PerfilViewModel.kt}`
- Modify: `app/src/main/java/com/abacatudo/receitas/MainActivity.kt`

**Interfaces:**
- Consumes: `ProfileRepository`, `FoodRepository`, `RecipeRepository`, `AiNutritionService`, `SettingsDataStore`, `GoalCalculator`, `AbacatudoTheme`
- Produces:
  - Bottom Navigation com 4 abas (`Hoje`, `Receitas`, `Histórico`, `Perfil`) e rotas para `Onboarding`, `DetalheReceita(recipeId)`, `CriarEditarReceita(recipeId?)`, `ImportarReceita`
  - Componentes reutilizáveis em `MacroComponents.kt`: `CalorieRingCard`, `MacroPillsRow`, `CustomFoodDialog`

- [ ] **Step 1: Criar `MacroComponents.kt` (`CalorieRingCard`, `MacroPillsRow`, `CustomFoodDialog`) e rotas em `Screen.kt`**
- [ ] **Step 2: Implementar `OnboardingViewModel` e `OnboardingScreen`**

Exibe o mascote `R.drawable.mascote_abacate`, coleta sexo, idade, altura, peso, nível de atividade e ritmo de emagrecimento, mostra a prévia da meta calculada e oferece botão **"Pular por enquanto"** (salva meta padrão `2000 kcal` com `onboardingCompleted = true`).

- [ ] **Step 3: Implementar `PerfilViewModel` e `PerfilScreen`**

Permite:
- Alternar entre cálculo automático (recalculando com `GoalCalculator`) e edição manual livre de kcal + P/C/G.
- Salvar chave da API do Gemini e executar **"Testar Conexão"** via `AiNutritionService.testConnection`.
- Visualizar contagem de alimentos TACO e receitas salvas e abrir `CustomFoodDialog` para cadastrar novo alimento avulso/ingrediente.

- [ ] **Step 4: Conectar `AbacatudoNavHost` e `MainActivity` (`enableEdgeToEdge`) e verificar build**

Execute: `.\gradlew.bat testDebugUnitTest assembleDebug`  
Expected: `BUILD SUCCESSFUL`.

---

### Task 7: `HojeScreen` (Receitas + Alimentos Avulsos) e `HistoricoScreen`

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/hoje/{HojeViewModel.kt, HojeScreen.kt, MealQuickPickerSheet.kt}`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/historico/{HistoricoViewModel.kt, HistoricoScreen.kt}`
- Modify: `app/src/main/java/com/abacatudo/receitas/ui/navigation/AbacatudoNavHost.kt`

**Interfaces:**
- Consumes: `DiaryRepository`, `RecipeRepository`, `FoodRepository`, `ProfileRepository`, `ConnectivityObserver`, `CalorieRingCard`, `MacroPillsRow`, `CustomFoodDialog`
- Produces:
  - Fluxo completo de registro diário de receitas (por porção) e alimentos avulsos (gramas ou medida caseira)
  - Navegação de um dia clicado no `HistoricoScreen` diretamente para aquela data em `HojeScreen`

- [ ] **Step 1: Implementar `HojeViewModel` e `HojeScreen`**

- Cabeçalho com seletor de data (`< Hoje, 02 Dez >`) + indicador discreto `Online • Gemini` / `Offline`.
- `CalorieRingCard` verde-abacate + `MacroPillsRow` (Proteína `#2B8A6E`, Carbo `#E5A91A`, Gordura `#DF4E42`).
- 4 cartões de refeição (`Café da Manhã`, `Almoço`, `Jantar`, `Lanches`) com botão `+` que abre `MealQuickPickerSheet` com **duas abas (`Receitas` e `Alimentos`)**:
  - Aba `Receitas`: lista favoritas, recentes e busca instantânea; ao selecionar, pergunta porções (`0.5`, `1`, `1.5`, `2` ou manual).
  - Aba `Alimentos`: busca na base TACO + customizados e botão `+ Novo Alimento`; ao selecionar, permite escolher `g`/`ml` ou medida caseira cadastrada.
- Tocar em item registrado abre modal de edição (ajustar porções/gramas, abrir detalhe se for receita, ou excluir).

- [ ] **Step 2: Implementar `HistoricoViewModel` e `HistoricoScreen`**

- Alternância `7 dias` / `30 dias`, médias diárias de kcal e macros, gráfico de barras em Compose `Canvas` comparando cada dia com a **meta daquela data** (`GoalHistoryEntity`), e lista clicável dos dias que abre `HojeScreen` na data escolhida.

- [ ] **Step 3: Verificar build e testes**

Execute: `.\gradlew.bat testDebugUnitTest assembleDebug`  
Expected: `BUILD SUCCESSFUL`.

---

### Task 8: `ReceitasScreen` (Busca Híbrida), `CriarEditarReceitaScreen` e `ImportarReceitaScreen`

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/receitas/{ReceitasViewModel.kt, ReceitasScreen.kt}`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/criar/{CriarEditarReceitaViewModel.kt, CriarEditarReceitaScreen.kt}`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/importar/{ImportarReceitaViewModel.kt, ImportarReceitaScreen.kt}`
- Modify: `app/src/main/java/com/abacatudo/receitas/ui/navigation/AbacatudoNavHost.kt`

**Interfaces:**
- Consumes: `RecipeRepository`, `FoodRepository`, `DiaryRepository`, `AiNutritionService`, `RecipeWebScraper`, `LocalRecipeTextParser`, `FoodMatcher`, `RecipeNutritionCalculator`, `ConnectivityObserver`
- Produces:
  - Busca local instantânea + busca online Gemini com preview e opções **"Salvar na biblioteca"** (`isInLibrary = true`) ou **"Registrar direto na refeição"** (`isInLibrary = false` se não salvar na biblioteca)
  - Editor manual de receitas e importador híbrido (URL / Texto) com tela de revisão obrigatória

- [ ] **Step 1: Implementar `ReceitasViewModel` e `ReceitasScreen`**

- Barra de busca + botão `[IA]` ("Buscar com Gemini"), chips de filtro (`Todas`, `Favoritas`, `Minhas`, `Catálogo`), cards mostrando kcal e P/C/G por porção e rendimento, e FAB `+ Nova Receita` com escolha entre **Digitar manualmente** e **Importar por link / texto**.
- Sheet/dialog de resultados Gemini com selo *"Valores estimados por IA — revise antes de salvar"*, permitindo salvar na biblioteca e/ou registrar direto no diário.

- [ ] **Step 2: Implementar `CriarEditarReceitaViewModel` e `CriarEditarReceitaScreen`**

- Nome, rendimento em porções, preparo opcional, autocomplete de ingredientes TACO/customizados com seleção de gramas ou medida caseira, botão para criar alimento customizado na hora e card fixo mostrando totais em tempo real (`Por Porção` / `Receita Inteira`).

- [ ] **Step 3: Implementar `ImportarReceitaViewModel` e `ImportarReceitaScreen`**

- Abas **Link (URL)** e **Texto Colado** (texto funciona 100% offline).
- Botão opcional **"Refinar com Gemini"** (quando online e com chave).
- **Tela de revisão obrigatória** exibindo status de cada ingrediente (`Base TACO`, `Estimado por Gemini` ou `Precisa ajuste`), permitindo trocar alimento ou ajustar gramas antes de salvar.

- [ ] **Step 4: Verificar build e testes**

Execute: `.\gradlew.bat testDebugUnitTest assembleDebug`  
Expected: `BUILD SUCCESSFUL`.

---

### Task 9: `DetalheReceitaScreen`, `FloatingAvocadoAssistant` (Balão de Fala Gemini) e Verificação Final

**Files:**
- Create: `app/src/main/java/com/abacatudo/receitas/ui/components/FloatingAvocadoAssistant.kt`
- Create: `app/src/main/java/com/abacatudo/receitas/ui/screens/detalhe/{DetalheReceitaViewModel.kt, DetalheReceitaScreen.kt}`
- Modify: `app/src/main/java/com/abacatudo/receitas/ui/navigation/AbacatudoNavHost.kt`

**Interfaces:**
- Consumes: `RecipeRepository`, `DiaryRepository`, `ProfileRepository`, `AiNutritionService`, `ConnectivityObserver`, `RecipeNutritionCalculator`
- Produces:
  - `FloatingAvocadoAssistant(state: AvocadoAssistantUiState, onToggleBubble: () -> Unit, onGenerateOrRefreshTips: () -> Unit, onDismissBubble: () -> Unit)`

- [ ] **Step 1: Implementar `FloatingAvocadoAssistant.kt`**

- Mascote `R.drawable.mascote_abacate` em botão circular flutuante no canto inferior direito com animação suave de flutuação (`rememberInfiniteTransition`) e indicador de dica disponível/em cache.
- Ao tocar, abre o **balão de fala** animado apontando para o mascote com os 4 estados da spec: sem dicas online (botão `Gerar Dicas com Gemini`), carregando, dicas prontas/em cache offline (`resumoEquilibrio`, `sugestoesMaisSaudavel`, `combinacoesSaudaveis`, data/hora do cache, `Atualizar`, `×`), e aviso amigável offline/sem chave.

- [ ] **Step 2: Implementar `DetalheReceitaViewModel` e `DetalheReceitaScreen`**

- Toggle `Por Porção` vs `Receita Inteira`, card nutricional com P/C/G, botão principal `Registrar em uma Refeição` (escolhe `MealType` e porções), menu `[⋮]` (`Editar`, `Duplicar`, `Excluir`), lista de ingredientes com macros individuais e modo de preparo — com `bottom padding` suficiente no scroll para o **Abacate Flutuante** nunca cobrir texto ou botões.
- Persistir dicas geradas no Room via `RecipeRepository.saveGeminiTips(recipeId, tipsJson, timestamp)`.

- [ ] **Step 3: Verificação Final Completa (Testes + APK Debug + Checklist de Qualidade)**

Execute:
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```
Expected:
- Todos os testes unitários (`GoalCalculatorTest`, `RecipeNutritionCalculatorTest`, `LocalRecipeTextParserTest`, `FoodMatcherTest`, `GoalHistoryResolverTest`, `DiaryRepositorySnapshotTest`, `AssetsValidationTest`, `RecipeWebScraperTest`, `GeminiAiNutritionServiceTest`, `AbacatudoThemeTokensTest`) passam 100% (`BUILD SUCCESSFUL`).
- APK de debug gerado em `app/build/outputs/apk/debug/app-debug.apk`.
- Se houver emulador/dispositivo conectado no final, opcionalmente instalar e validar com `android run` / `android screen capture`.
