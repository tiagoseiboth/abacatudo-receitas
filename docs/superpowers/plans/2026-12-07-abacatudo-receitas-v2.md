# Abacatudo Receitas v2.0 Implementation Plan

> **Execution:** Siga este plano tarefa por tarefa dentro do escopo autorizado pelo usuário. Nota: este ambiente não possui as skills opcionais `executing-plans` ou `subagent-driven-development` empacotadas; a execução pode ser conduzida por lotes ou subagentes nativos com validação Gradle a cada marco.

**Goal:** Evoluir o aplicativo Android nativo **Abacatudo Receitas** da `v1.0` para a `v2.0` com rotina diária mais rápida (cópia de refeições, padrões, recentes, água, peso e `%` de gordura), catálogo ampliado (`~450–600` alimentos TACO, `~60–80` receitas, `10` cardápios diários) e 5 recursos de IA/câmera (foto do prato, código de barras + foto do rótulo, saldo restante, geladeira e frase/voz), preservando 100% dos dados da `v1.0`.

**Architecture:** Evolução modular sobre a base existente (DI manual em `AppContainer`, Room `version = 2` com `Migration(1, 2)` explícita e `exportSchema = true`, Android Keystore AES-256-GCM no `SettingsDataStore`). Fotos usam câmera/galeria nativa com `ImageCompressor` (`≤ 1280 px` JPEG em `cacheDir` efêmero); código de barras usa Google Code Scanner (`play-services-code-scanner`) + `OpenFoodFactsClient` com cache em `food_items` e fallback para foto do rótulo no Gemini; voz usa `RecognizerIntent` nativo alimentando parser híbrido; 4 abas principais mantidas com 5 novas rotas `@Serializable` e componentes extraídos em arquivos próprios.

**Tech Stack:** Gradle `9.9.3`, AGP `9.5.3`, Kotlin `2.3.20`, KSP `2.3.15`, JDK `21`, Android SDK `37.2` / Build-Tools `37.0.0`, Jetpack Compose BOM `2026.03.01`, Material 3, Navigation Compose `2.10.2`, Room `2.8.5`, Jetpack DataStore Preferences `1.3.0`, OkHttp `5.5.1`, Kotlinx Serialization JSON `1.13.0`, Jsoup `1.24.1`, `com.google.android.gms:play-services-code-scanner:16.1.0`, `androidx.exifinterface:exifinterface:1.4.2`, `org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2`, JUnit `4.13.2`, Kotlinx Coroutines Test `1.10.2`, MockWebServer `5.5.1`, `org.xerial:sqlite-jdbc:3.54.1.0` (test).

**Spec:** [docs/superpowers/specs/2026-12-07-abacatudo-receitas-v2-design.md](../specs/2026-12-07-abacatudo-receitas-v2-design.md)

---

## Global Constraints & Environment Notes

- **Caminho real dos fontes Kotlin:** `app/src/main/kotlin/com/abacatudo/receitas/` e `app/src/test/kotlin/com/abacatudo/receitas/` (não `java/`).
- **Shell do ambiente:** Windows PowerShell 5.1 — encadeie comandos com `;` e cheque `$LASTEXITCODE`, nunca `&&` ou `||`.
- **Git:** `git` está disponível no sistema, mas `.git` não está inicializado no workspace; valide cada tarefa com `.\gradlew.bat testDebugUnitTest` (e `assembleDebug` nos marcos de UI). Caso inicialize Git antes da Task 1, faça commits pequenos ao final de cada tarefa (sem nunca commitar `local.properties`, `keystore/`, `*.jks` ou `*.apk`).
- **Segredos:** nunca leia, imprima nem copie os valores `RELEASE_*` ou `GEMINI_API_KEY` de `local.properties`.
- **Compatibilidade `v1.0 → v2.0`:** nunca usar `fallbackToDestructiveMigration()`; toda alteração de schema usa `DatabaseMigrations.MIGRATION_1_2` e `DatabaseSeeder` incremental controlado por `catalogVersion`.
- **Zero bloqueio offline:** recursos offline funcionam sem rede nem chave Gemini; entradas de IA/câmera/EAN sempre passam por revisão antes de gravar no banco.

## Known Pitfalls (Armadilhas Mapeadas)

1. **9 arquivos de teste possuem fakes privados implementando DAOs / `AiNutritionService`:** ao adicionar métodos em `FoodItemDao`, `RecipeDao`, `MealLogDao` ou `AiNutritionService`, atualize **todos** os fakes correspondentes ou o compile de `testDebugUnitTest` falhará:
   - `app/src/test/kotlin/com/abacatudo/receitas/data/repository/DiaryRepositorySnapshotTest.kt` (`FoodItemDao`:203, `RecipeDao`:239, `MealLogDao`:325)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/criar/CriarEditarReceitaViewModelTest.kt` (`FoodItemDao`:285, `RecipeDao`:308)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/detalhe/DetalheReceitaViewModelTest.kt` (`AiNutritionService`:509, `UserProfileDao`:540, `GoalHistoryDao`:549, `FoodItemDao`:558, `RecipeDao`:572, `MealLogDao`:638)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/historico/HistoricoViewModelTest.kt` (`UserProfileDao`:204, `GoalHistoryDao`:213, `MealLogDao`:222, `RecipeDao`:246, `FoodItemDao`:265)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/hoje/HojeViewModelTest.kt` (`UserProfileDao`:437, `GoalHistoryDao`:446, `FoodItemDao`:456, `RecipeDao`:480, `MealLogDao`:528)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/importar/ImportarReceitaViewModelTest.kt` (`AiNutritionService`:413, `FoodItemDao`:443, `RecipeDao`:466)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/onboarding/OnboardingViewModelTest.kt` (`UserProfileDao`:151, `GoalHistoryDao`:160)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/perfil/PerfilViewModelTest.kt` (`AiNutritionService`:240, `UserProfileDao`:262, `GoalHistoryDao`:271, `FoodItemDao`:280, `RecipeDao`:305)
   - `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/receitas/ReceitasViewModelTest.kt` (`AiNutritionService`:407, `FoodItemDao`:432, `RecipeDao`:446, `MealLogDao`:504)
2. **Room `TableInfo` + `MIGRATION_1_2`:** para que a verificação de schema do Room não falhe ao abrir um banco migrado da `v1`:
   - `category: String = ""` deve levar `@ColumnInfo(defaultValue = "")` na entidade e `ALTER TABLE ... ADD COLUMN category TEXT NOT NULL DEFAULT ''` no SQL.
   - `barcode: String? = null` deve usar `@Index(value = ["barcode"], unique = true)` na `FoodItemEntity` e `CREATE UNIQUE INDEX IF NOT EXISTS index_food_items_barcode ON food_items (barcode)` no SQL. Em SQLite, múltiplos `NULL` são permitidos em índice `UNIQUE`; sempre normalize string vazia/espaços para `null` antes de gravar `barcode`!
3. **Teste de migração sem Robolectric:** evite Robolectric em `compileSdk = 37.2`; use `org.xerial:sqlite-jdbc:3.54.1.0` na JVM executando exatamente `DatabaseMigrations.MIGRATION_1_2_STATEMENTS` (a mesma lista de DDL executada em produção pelo `MIGRATION_1_2`) e valide a geração do schema `app/schemas/.../2.json` pelo KSP.
4. **Backup XML em Android (`allowBackup="true"`):** no `backup_rules.xml` (`full-backup-content`) e `data_extraction_rules.xml`, o arquivo do DataStore fica em `files/datastore/abacatudo_settings.preferences_pb`, logo a regra de exclusão usa `domain="file"` e `path="datastore/abacatudo_settings.preferences_pb"`.

---

## Task Overview & Tracking

| Task | Escopo | Dependências | Marco de verificação |
| :--- | :--- | :--- | :--- |
| **Task 1** | Build, Manifest, Backup rules, ProGuard, `FileProvider`, `.gitignore` | — | `testDebugUnitTest` + `assembleDebug` |
| **Task 2** | `ApiKeyCipher` (Android Keystore) + `SettingsDataStore` (`catalogVersion`) | Task 1 | `SettingsDataStoreSecurityTest` |
| **Task 3** | `DomainModels` `v2` + `WaterGoalCalculator` + `WeightRecalcPolicy` + `NaturalMealTextParser` | Task 1 | 3 suítes de domínio |
| **Task 4** | Room `v2` (`Entities`, `DatabaseMigrations`, `Daos`), `2.json` schema e fakes | Task 1, 3 | `Migration1To2Test` + toda suíte existente |
| **Task 5** | Catálogo (`≥ 450` TACO, `≥ 60` receitas, `10` cardápios) + `DatabaseSeeder` incremental | Task 2, 4 | `AssetsValidationTest` + `DatabaseSeederIncrementalTest` |
| **Task 6** | `WaterRepository`, `BodyMetricsRepository`, `MealTemplateRepository`, `MealPlanRepository` + `AppContainer` | Task 4, 5 | 4 suítes de repositório |
| **Task 7** | `GeminiAiNutritionService` multimodal, `OpenFoodFactsClient`, `RecipeWebScraper` TLS | Task 1, 3 | `GeminiAiNutritionServiceTest` + `OpenFoodFactsClientTest` + `RecipeWebScraperTest` |
| **Task 8** | `core/media` (`ImageCompressor`, `TempCameraFileHelper`, `BarcodeScannerLauncher`, `VoiceInputHelper`) | Task 1 | `ImageCompressorMathTest` |
| **Task 9** | Rotina na aba `Hoje` (`WaterTrackerCard`, cópia, padrões, recentes, `ProteinFilterRow`) | Task 6, 9 deps | `HojeViewModelTest` + `assembleDebug` |
| **Task 10** | Peso & `%` gordura (`BodyMetricsSection`), água no `Historico`, água/chave no `Perfil` | Task 6, 9 | `HistoricoViewModelTest` + `PerfilViewModelTest` |
| **Task 11** | Filtros por proteína em `Receitas` + tela `Cardapios` | Task 6, 9 | `ReceitasViewModelTest` + `CardapiosViewModelTest` |
| **Task 12** | Hub `RegistroInteligente` (Foto do prato + Texto/Voz + Revisão Unificada) | Task 6, 7, 8 | `RegistroInteligenteViewModelTest` |
| **Task 13** | `ScannerProduto` (EAN + Rótulo), `SugestoesSaldo` e `Geladeira` | Task 6, 7, 8 | `ScannerProdutoViewModelTest` + `SugestoesSaldoViewModelTest` + `GeladeiraViewModelTest` |
| **Task 14** | `Screen.kt`, `AbacatudoNavHost.kt` + suíte completa + `assembleDebug` + `assembleRelease` | Task 9–13 | `testDebugUnitTest` + `assembleDebug` + `assembleRelease` |

---

## File Structure (Novos e Modificados na `v2.0`)

```text
abacatudo-receitas/
├── .gitignore                                         (Modify: adicionar *.apk)
├── gradle/libs.versions.toml                          (Modify: remover navigation3; adicionar scanner, exif, play-services coroutines, sqlite-jdbc)
├── docs/superpowers/plans/2026-12-07-abacatudo-receitas-v2.md
└── app/
    ├── build.gradle.kts                               (Modify: versionCode=2, versionName="2.0", room.schemaLocation, deps)
    ├── proguard-rules.pro                             (Create: regras Room, Serialization, OkHttp, Jsoup, GMS Scanner)
    ├── schemas/com.abacatudo.receitas.data.local.AbacatudoDatabase/2.json (Generated by KSP)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml                    (Modify: adjustResize em activity, backup rules, FileProvider, barcode_ui metadata)
        │   ├── assets/
        │   │   ├── taco_foods_pt_br.json              (Modify: 226 -> ~450-600 com category e proteinType)
        │   │   ├── builtin_recipes_pt_br.json         (Modify: 28 -> ~60-80 com category e proteinType)
        │   │   └── builtin_meal_plans_pt_br.json      (Create: 10 cardápios diários)
        │   ├── res/xml/
        │   │   ├── backup_rules.xml                   (Modify: excluir abacatudo_settings.preferences_pb)
        │   │   ├── data_extraction_rules.xml          (Modify: excluir abacatudo_settings.preferences_pb)
        │   │   └── file_paths.xml                     (Create: cache-path camera_temp)
        │   └── kotlin/com/abacatudo/receitas/
        │       ├── MainActivity.kt                    (Modify: remover seedIfNeeded duplicado)
        │       ├── di/AppContainer.kt                 (Modify: registrar novos clientes, cipher e repositórios)
        │       ├── core/
        │       │   ├── security/ApiKeyCipher.kt       (Create)
        │       │   └── media/{ImageCompressor.kt, TempCameraFileHelper.kt, BarcodeScannerLauncher.kt, VoiceInputHelper.kt} (Create)
        │       ├── domain/
        │       │   ├── model/DomainModels.kt          (Modify)
        │       │   ├── calculator/{WaterGoalCalculator.kt, WeightRecalcPolicy.kt} (Create)
        │       │   └── parser/NaturalMealTextParser.kt (Create)
        │       ├── data/
        │       │   ├── local/{AbacatudoDatabase.kt, DatabaseMigrations.kt, DatabaseSeeder.kt, SettingsDataStore.kt, MealPlanAssetLoader.kt}
        │       │   ├── local/entity/Entities.kt       (Modify)
        │       │   ├── local/dao/Daos.kt              (Modify)
        │       │   ├── repository/{DiaryRepository.kt, FoodRepository.kt, WaterRepository.kt, BodyMetricsRepository.kt, MealTemplateRepository.kt, MealPlanRepository.kt}
        │       │   └── remote/{AiNutritionService.kt, GeminiAiNutritionService.kt, OpenFoodFactsClient.kt, RecipeWebScraper.kt}
        │       └── ui/
        │           ├── components/{WaterTrackerCard.kt, BodyMetricsSection.kt, ProteinFilterRow.kt} (Create)
        │           ├── navigation/{Screen.kt, AbacatudoNavHost.kt} (Modify)
        │           └── screens/
        │               ├── hoje/{HojeScreen.kt, HojeViewModel.kt, MealQuickPickerSheet.kt, MealCopyDialogs.kt}
        │               ├── historico/{HistoricoScreen.kt, HistoricoViewModel.kt}
        │               ├── perfil/{PerfilScreen.kt, PerfilViewModel.kt}
        │               ├── receitas/{ReceitasScreen.kt, ReceitasViewModel.kt}
        │               ├── cardapios/{CardapiosScreen.kt, CardapiosViewModel.kt} (Create)
        │               ├── inteligente/{RegistroInteligenteScreen.kt, RegistroInteligenteViewModel.kt} (Create)
        │               ├── scanner/{ScannerProdutoScreen.kt, ScannerProdutoViewModel.kt} (Create)
        │               ├── saldo/{SugestoesSaldoScreen.kt, SugestoesSaldoViewModel.kt} (Create)
        │               └── geladeira/{GeladeiraScreen.kt, GeladeiraViewModel.kt} (Create)
        └── test/kotlin/com/abacatudo/receitas/
            ├── testutil/V2InMemoryFakes.kt            (Create)
            ├── data/local/{SettingsDataStoreSecurityTest.kt, Migration1To2Test.kt, AssetsValidationTest.kt, DatabaseSeederIncrementalTest.kt}
            ├── data/repository/{WaterRepositoryTest.kt, BodyMetricsRepositoryTest.kt, MealTemplateAndCopyTest.kt, MealPlanRepositoryTest.kt}
            ├── data/remote/{GeminiAiNutritionServiceTest.kt, OpenFoodFactsClientTest.kt, RecipeWebScraperTest.kt}
            ├── domain/calculator/{WaterGoalCalculatorTest.kt, WeightRecalcPolicyTest.kt}
            ├── domain/parser/NaturalMealTextParserTest.kt
            ├── core/media/ImageCompressorMathTest.kt
            └── ui/screens/.../*ViewModelTest.kt
```

---

### Task 1: Fundação de Build, Manifest, Backup Rules, ProGuard, `FileProvider` e `.gitignore`

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/res/xml/backup_rules.xml`
- Modify: `app/src/main/res/xml/data_extraction_rules.xml`
- Create: `app/src/main/res/xml/file_paths.xml`
- Create: `app/proguard-rules.pro`
- Modify: `.gitignore`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/MainActivity.kt`

- [ ] **Step 1: Atualizar `gradle/libs.versions.toml`**

Remova `nav3Core`, `lifecycleViewmodelNav3` e os 3 aliases `navigation3` não utilizados. Adicione em `[versions]`:
```toml
exifinterface = "1.4.2"
playServicesCodeScanner = "16.1.0"
sqliteJdbc = "3.54.1.0"
```
E em `[libraries]`:
```toml
androidx-exifinterface = { module = "androidx.exifinterface:exifinterface", version.ref = "exifinterface" }
kotlinx-coroutines-play-services = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-play-services", version.ref = "coroutines" }
play-services-code-scanner = { module = "com.google.android.gms:play-services-code-scanner", version.ref = "playServicesCodeScanner" }
sqlite-jdbc = { module = "org.xerial:sqlite-jdbc", version.ref = "sqliteJdbc" }
```

- [ ] **Step 2: Atualizar `app/build.gradle.kts`**

1. Em `defaultConfig`, altere `versionCode = 2` e `versionName = "2.0"`.
2. Adicione bloco `ksp { arg("room.schemaLocation", "$projectDir/schemas") }` no nível raiz de `app/build.gradle.kts` (ou configure `room.schemaLocation`).
3. Em `dependencies`: remova `androidx.navigation3.ui`, `androidx.navigation3.runtime`, `androidx.lifecycle.viewmodel.navigation3`; adicione:
```kotlin
  implementation(libs.androidx.exifinterface)
  implementation(libs.play.services.code.scanner)
  implementation(libs.kotlinx.coroutines.play.services)
  testImplementation(libs.sqlite.jdbc)
```

- [ ] **Step 3: Criar `app/src/main/res/xml/file_paths.xml` e atualizar `backup_rules.xml` / `data_extraction_rules.xml`**

`app/src/main/res/xml/file_paths.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<paths>
    <cache-path name="camera_temp" path="camera_temp/" />
</paths>
```

`app/src/main/res/xml/backup_rules.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<full-backup-content>
    <include domain="database" path="." />
    <exclude domain="file" path="datastore/abacatudo_settings.preferences_pb" />
</full-backup-content>
```

`app/src/main/res/xml/data_extraction_rules.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<data-extraction-rules>
    <cloud-backup>
        <include domain="database" path="." />
        <exclude domain="file" path="datastore/abacatudo_settings.preferences_pb" />
    </cloud-backup>
    <device-transfer>
        <include domain="database" path="." />
        <exclude domain="file" path="datastore/abacatudo_settings.preferences_pb" />
    </device-transfer>
</data-extraction-rules>
```

- [ ] **Step 4: Atualizar `app/src/main/AndroidManifest.xml`**

1. Remova `android:windowSoftInputMode="adjustResize"` de `<application>` e adicione-o em `<activity android:name=".MainActivity" ...>`.
2. Adicione em `<application>`:
```xml
        android:fullBackupContent="@xml/backup_rules"
        android:dataExtractionRules="@xml/data_extraction_rules"
```
3. Adicione dentro de `<application>` o `FileProvider` e o meta-data opcional do Google Code Scanner:
```xml
        <meta-data
            android:name="com.google.mlkit.vision.DEPENDENCIES"
            android:value="barcode_ui" />

        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>
```

- [ ] **Step 5: Criar `app/proguard-rules.pro` e atualizar `.gitignore` e `MainActivity.kt`**

Em `app/proguard-rules.pro`:
```proguard
# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.abacatudo.receitas.**$$serializer { *; }
-keepclassmembers class com.abacatudo.receitas.** {
    *** Companion;
}

# Room & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# OkHttp & Jsoup
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
```
Em `.gitignore`, adicione a linha `*.apk`.
Em `MainActivity.kt` (linhas 26-29), remova o bloco `lifecycleScope.launch { container.databaseSeeder.seedIfNeeded() }` (e imports não usados `lifecycleScope` e `launch`), mantendo a chamada única em `AbacatudoApplication.onCreate()`.

- [ ] **Step 6: Validar baseline**

Run: `.\gradlew.bat testDebugUnitTest; if ($LASTEXITCODE -eq 0) { .\gradlew.bat assembleDebug }`
Expected: `BUILD SUCCESSFUL` com 18 suítes, 97 testes, 0 falhas e APK debug gerado.

---

### Task 2: Cifragem da Chave API do Gemini (`core/security`) e `SettingsDataStore`

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/core/security/ApiKeyCipher.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/local/SettingsDataStore.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/local/SettingsDataStoreSecurityTest.kt`

- [ ] **Step 1: Escrever o teste que falha (`SettingsDataStoreSecurityTest.kt`)**

Cubra 4 cenários usando um `ApiKeyCipher` determinístico de teste (ex.: XOR/Base64) e `TemporaryFolder` para DataStore real:
1. Salvar `"AIza-chave-teste"` grava no DataStore valor diferente de texto puro (prefixado e cifrado) e `geminiApiKeyFlow.first()` retorna `"AIza-chave-teste"`.
2. Migração `v1 → v2`: se `gemini_api_key` (chave legada em texto puro) estiver presente e `gemini_api_key_enc` ausente, ler `geminiApiKeyFlow` retorna a chave legada e aciona migração cifrando para `gemini_api_key_enc` e removendo `gemini_api_key`.
3. Ciphertext corrompido ou `ApiKeyCipher` lançando exceção na decifragem retorna `""` (ou `BuildConfig.DEFAULT_GEMINI_API_KEY`) sem crashar o app.
4. `catalogVersionFlow` inicia em `1` e persiste `2` após `saveCatalogVersion(2)`.

- [ ] **Step 2: Rodar o teste para confirmar falha de compilação**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.local.SettingsDataStoreSecurityTest"`
Expected: FAIL (`Unresolved reference: ApiKeyCipher`).

- [ ] **Step 3: Implementar `ApiKeyCipher.kt`**

```kotlin
package com.abacatudo.receitas.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ApiKeyCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String?
}

class AndroidKeyStoreApiKeyCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : ApiKeyCipher {

    override fun encrypt(plainText: String): String {
        if (plainText.isBlank()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val bodyB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$PREFIX$ivB64:$bodyB64"
    }

    override fun decrypt(cipherText: String): String? {
        if (cipherText.isBlank()) return ""
        if (!cipherText.startsWith(PREFIX)) return null
        val payload = cipherText.removePrefix(PREFIX)
        val parts = payload.split(':', limit = 2)
        if (parts.size != 2) return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getExistingKey() ?: return null, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun getExistingKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(keyAlias, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "abacatudo_gemini_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val PREFIX = "v1:"
    }
}
```

- [ ] **Step 4: Atualizar `SettingsDataStore.kt`**

Aceitar construtor secundário ou parâmetros com defaults para testabilidade:
```kotlin
class SettingsDataStore(
    private val dataStore: DataStore<Preferences>,
    private val apiKeyCipher: ApiKeyCipher = AndroidKeyStoreApiKeyCipher(),
) {
    constructor(
        context: Context,
        apiKeyCipher: ApiKeyCipher = AndroidKeyStoreApiKeyCipher(),
    ) : this(context.settingsDataStore, apiKeyCipher)
```
- Chaves: `GEMINI_API_KEY_ENC = stringPreferencesKey("gemini_api_key_enc")`, `LEGACY_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")`, `THEME_PREFERENCE`, `CATALOG_VERSION = intPreferencesKey("catalog_version")`.
- `geminiApiKeyFlow`: lê `GEMINI_API_KEY_ENC`; se presente e não vazio, decifra via `apiKeyCipher.decrypt(enc)`. Se nulo/ausente e existir `LEGACY_GEMINI_API_KEY` não vazio, retorna a chave legada e fornece método `suspend fun migrateLegacyApiKeyIfNeeded()` (chamado no `saveGeminiApiKey` ou no bootstrap de `AppContainer` / `getDecryptedApiKey()`). Se decifragem retornar `null` (corrompido), retorna `BuildConfig.DEFAULT_GEMINI_API_KEY`.
- `saveGeminiApiKey(key: String)`: remove `LEGACY_GEMINI_API_KEY`; se `key.trim()` vazio, remove `GEMINI_API_KEY_ENC`; caso contrário grava `apiKeyCipher.encrypt(key.trim())`.
- `isApiKeyStoredFlow: Flow<Boolean>` (útil na tela Perfil para mostrar status sem expor texto).
- `catalogVersionFlow: Flow<Int>` (default `1`) e `saveCatalogVersion(version: Int)`.

- [ ] **Step 5: Rodar o teste e verificar passagem**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.local.SettingsDataStoreSecurityTest"`
Expected: PASS (4 testes).

---

### Task 3: Modelos de Domínio, Calculadoras e Parser de Frase Natural (`v2`)

**Files:**
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/domain/model/DomainModels.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/domain/calculator/WaterGoalCalculator.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/domain/calculator/WeightRecalcPolicy.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/domain/parser/NaturalMealTextParser.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/domain/calculator/WaterGoalCalculatorTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/domain/calculator/WeightRecalcPolicyTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/domain/parser/NaturalMealTextParserTest.kt`

- [ ] **Step 1: Escrever os testes que falham**

1. `WaterGoalCalculatorTest.kt`:
   - `70.0 kg` → `2450 ml` (`70 * 35 = 2450`).
   - `72.0 kg` → `2500 ml` (`2520` arredonda para múltiplo de `50`).
   - `40.0 kg` → `1500 ml` (piso mínimo de segurança).
   - `0.0 kg` ou `Double.NaN` → `2000 ml` (fallback padrão).
2. `WeightRecalcPolicyTest.kt`:
   - `useAutoGoal = false` → `false` mesmo com variação de `5 kg`.
   - `previous = 75.0, new = 74.4, useAutoGoal = true` → `false` (`< 1.0 kg`).
   - `previous = 75.0, new = 74.0, useAutoGoal = true` → `true` (`>= 1.0 kg`).
   - `previous = 75.0, new = 76.2, useAutoGoal = true` → `true` (ganho também dispara sugestão).
3. `NaturalMealTextParserTest.kt`:
   - `"2 ovos mexidos, 1 pão francês e 200 ml de café com leite"` → 3 itens casados com `FoodMatcher` e gramas convertidas.
   - `"150g de patinho grelhado + 100g arroz e feijão"` → preserva `"arroz e feijao"` quando `"e"` **não** precede quantidade numérica.
   - Entrada vazia → lista vazia; item desconhecido → `IngredientResolutionStatus.UNRESOLVED`.

- [ ] **Step 2: Rodar os testes para verificar falha**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.domain.*"`
Expected: FAIL (classes novas ainda não existem).

- [ ] **Step 3: Atualizar `DomainModels.kt`**

Adicionar:
- `enum class ProteinType(val labelPtBr: String)`: `BOVINA("Bovina")`, `SUINA("Suína")`, `AVES("Aves")`, `PEIXE("Peixe")`, `FRUTOS_DO_MAR("Frutos do mar")`, `OVOS("Ovos")`, `VEGETAL("Vegetal")`; mais helper `companion object { fun fromCodeOrNull(raw: String?): ProteinType? }`.
- `enum class SmartEntryMode { PLATE_PHOTO, TEXT_OR_VOICE }`
- `enum class DetectionConfidence(val labelPtBr: String) { HIGH("Alta"), MEDIUM("Média"), LOW("Baixa") }`
- `enum class MealPlanApplyMode { APPEND, REPLACE }`
- DTOs `@Serializable` para cardápios embutidos:
```kotlin
@Serializable
data class BuiltinMealPlansAsset(val plans: List<BuiltinMealPlan>)

@Serializable
data class BuiltinMealPlan(
    val id: String,
    val title: String,
    val description: String,
    val primaryProteinType: String,
    val targetKcalLabel: String,
    val entries: List<BuiltinMealPlanEntry>,
)

@Serializable
data class BuiltinMealPlanEntry(
    val mealType: MealType,
    val entryType: LogEntryType,
    val referenceName: String,
    val servings: Double? = null,
    val amountInGrams: Double? = null,
    val displayUnit: String? = null,
    val displayQuantity: Double? = null,
)
```

- [ ] **Step 4: Implementar `WaterGoalCalculator`, `WeightRecalcPolicy` e `NaturalMealTextParser`**

- `WaterGoalCalculator.calculateDailyGoalMl(weightKg: Double): Int`: se `!weightKg.isFinite() || weightKg <= 0.0` retorna `2000`; caso contrário `((weightKg * 35.0) / 50.0).roundToInt() * 50` limitado por `.coerceAtLeast(1500)`.
- `WeightRecalcPolicy.shouldSuggestRecalculation(previousWeightKg: Double?, newWeightKg: Double, useAutoGoal: Boolean, thresholdKg: Double = 1.0): Boolean`: retorna `useAutoGoal && previousWeightKg != null && previousWeightKg > 0.0 && newWeightKg > 0.0 && abs(newWeightKg - previousWeightKg) >= thresholdKg`.
- `NaturalMealTextParser.parse(text: String, catalog: List<FoodCatalogEntry>): List<MatchedIngredientResult>`:
  1. Divide por `\r?\n`, `;`, `,` e `+`.
  2. Em cada segmento, só divide por `\s+e\s+` quando o trecho seguinte iniciar por número/fração/artigo quantificador (`^\s*(?:\d|½|⅓|⅔|¼|¾|um|uma|dois|duas|meio|meia)\b`), evitando quebrar expressões como `"arroz e feijão"` ou `"café com leite"`.
  3. Passa cada segmento limpo por `LocalRecipeTextParser.parseIngredientLine(segment)` (expondo helper público caso seja privado hoje em `LocalRecipeTextParser`) e `FoodMatcher.match(parsed, catalog)`.

- [ ] **Step 5: Rodar os testes de domínio e verificar passagem**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.domain.*"`
Expected: PASS em todos os testes de domínio antigos e novos.

---

### Task 4: Schema Room `v2`, `Migration(1, 2)`, Novos DAOs e Teste SQLite JVM

**Files:**
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/local/entity/Entities.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/local/DatabaseMigrations.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/local/AbacatudoDatabase.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/local/dao/Daos.kt`
- Create: `app/src/test/kotlin/com/abacatudo/receitas/testutil/V2InMemoryFakes.kt`
- Modify (atualizar fakes privados): os 9 arquivos listados em *Known Pitfalls #1*
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/local/Migration1To2Test.kt`

- [ ] **Step 1: Atualizar `Entities.kt`**

Alterações exatas em entidades existentes:
```kotlin
// Em UserProfileEntity:
    val onboardingCompleted: Boolean,
    val waterGoalMl: Int? = null,

// Em FoodItemEntity (@Entity indices adiciona Index(value = ["barcode"], unique = true)):
    @ColumnInfo(defaultValue = "") val category: String = "",
    val proteinType: String? = null,
    val barcode: String? = null,
    val brand: String? = null,

// Em RecipeEntity:
    @ColumnInfo(defaultValue = "") val category: String = "",
    val proteinType: String? = null,
```
E adicionar 4 novas entidades:
```kotlin
@Entity(
    tableName = "water_logs",
    indices = [Index(value = ["date"])],
)
data class WaterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val amountMl: Int,
    val loggedAt: Long,
)

@Entity(tableName = "body_metrics")
data class BodyMetricEntity(
    @PrimaryKey val date: String,
    val weightKg: Double,
    val bodyFatPercent: Double? = null,
    val updatedAt: Long,
)

@Entity(tableName = "meal_templates")
data class MealTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val defaultMealType: MealType? = null,
    val createdAt: Long,
)

@Entity(
    tableName = "meal_template_items",
    foreignKeys = [
        ForeignKey(
            entity = MealTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = FoodItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["templateId"]),
        Index(value = ["recipeId"]),
        Index(value = ["foodItemId"]),
    ],
)
data class MealTemplateItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateId: Long,
    val entryType: LogEntryType,
    val recipeId: Long? = null,
    val foodItemId: Long? = null,
    val titleSnapshot: String,
    val servings: Double? = null,
    val amountInGrams: Double? = null,
    val displayUnit: String? = null,
    val displayQuantity: Double? = null,
    val kcalSnapshot: Double,
    val proteinSnapshotG: Double,
    val carbsSnapshotG: Double,
    val fatSnapshotG: Double,
    val fiberSnapshotG: Double,
)
```

- [ ] **Step 2: Criar `DatabaseMigrations.kt` e atualizar `AbacatudoDatabase.kt`**

Em `DatabaseMigrations.kt`, defina `val MIGRATION_1_2_STATEMENTS: List<String>`:
```kotlin
val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
    "ALTER TABLE user_profile ADD COLUMN waterGoalMl INTEGER",
    "ALTER TABLE food_items ADD COLUMN category TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE food_items ADD COLUMN proteinType TEXT",
    "ALTER TABLE food_items ADD COLUMN barcode TEXT",
    "ALTER TABLE food_items ADD COLUMN brand TEXT",
    "CREATE UNIQUE INDEX IF NOT EXISTS index_food_items_barcode ON food_items (barcode)",
    "ALTER TABLE recipes ADD COLUMN category TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE recipes ADD COLUMN proteinType TEXT",
    """
    CREATE TABLE IF NOT EXISTS water_logs (
        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        date TEXT NOT NULL,
        amountMl INTEGER NOT NULL,
        loggedAt INTEGER NOT NULL
    )
    """.trimIndent(),
    "CREATE INDEX IF NOT EXISTS index_water_logs_date ON water_logs (date)",
    """
    CREATE TABLE IF NOT EXISTS body_metrics (
        date TEXT PRIMARY KEY NOT NULL,
        weightKg REAL NOT NULL,
        bodyFatPercent REAL,
        updatedAt INTEGER NOT NULL
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS meal_templates (
        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        name TEXT NOT NULL,
        defaultMealType TEXT,
        createdAt INTEGER NOT NULL
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS meal_template_items (
        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        templateId INTEGER NOT NULL,
        entryType TEXT NOT NULL,
        recipeId INTEGER,
        foodItemId INTEGER,
        titleSnapshot TEXT NOT NULL,
        servings REAL,
        amountInGrams REAL,
        displayUnit TEXT,
        displayQuantity REAL,
        kcalSnapshot REAL NOT NULL,
        proteinSnapshotG REAL NOT NULL,
        carbsSnapshotG REAL NOT NULL,
        fatSnapshotG REAL NOT NULL,
        fiberSnapshotG REAL NOT NULL,
        FOREIGN KEY(templateId) REFERENCES meal_templates(id) ON UPDATE NO ACTION ON DELETE CASCADE,
        FOREIGN KEY(recipeId) REFERENCES recipes(id) ON UPDATE NO ACTION ON DELETE SET NULL,
        FOREIGN KEY(foodItemId) REFERENCES food_items(id) ON UPDATE NO ACTION ON DELETE SET NULL
    )
    """.trimIndent(),
    "CREATE INDEX IF NOT EXISTS index_meal_template_items_templateId ON meal_template_items (templateId)",
    "CREATE INDEX IF NOT EXISTS index_meal_template_items_recipeId ON meal_template_items (recipeId)",
    "CREATE INDEX IF NOT EXISTS index_meal_template_items_foodItemId ON meal_template_items (foodItemId)",
)
```
E `val MIGRATION_1_2 = object : Migration(1, 2)` iterando `MIGRATION_1_2_STATEMENTS.forEach(db::execSQL)`.
Em `AbacatudoDatabase.kt`: atualize `version = 2`, `exportSchema = true`, registre `.addMigrations(DatabaseMigrations.MIGRATION_1_2)` em `create(context)` e exponha `abstract fun waterLogDao(): WaterLogDao`, `abstract fun bodyMetricDao(): BodyMetricDao`, `abstract fun mealTemplateDao(): MealTemplateDao`.

- [ ] **Step 3: Atualizar `Daos.kt` e os fakes dos 9 arquivos de teste**

Em `Daos.kt`:
- `FoodItemDao`: adicionar `getByBarcode(barcode: String): FoodItemEntity?` e `getByNormalizedName(normalizedName: String): FoodItemEntity?`.
- `RecipeDao`: adicionar `getByNormalizedTitle(normalizedTitle: String): RecipeEntity?` e `getBuiltinRecipes(): List<RecipeEntity>`.
- `MealLogDao`: adicionar `getRecentForMealType(mealType: MealType, limit: Int = 20): List<MealLogEntryEntity>` e `deleteByDate(date: String)`.
- Novas interfaces:
  - `WaterLogDao`: `observeByDate(date)`, `observeByDateRange(startDate, endDate)`, `getLatestForDate(date)`, `insert(entry)`, `deleteById(id)`.
  - `BodyMetricDao`: `observeAllDesc()`, `observeByDateRange(startDate, endDate)`, `getLatest()`, `getByDate(date)`, `count()`, `upsert(metric)`, `deleteByDate(date)`.
  - `MealTemplateDao`: `MealTemplateWithItems` (`@Embedded` + `@Relation`), `observeAllWithItems()`, `getByIdWithItems(id)`, `insertTemplate(template)`, `insertItems(items)`, `deleteTemplateById(id)`.
- Atualize os fakes privados nos 9 arquivos de teste listados em *Known Pitfalls #1* e crie `testutil/V2InMemoryFakes.kt` com `InMemoryWaterLogDao`, `InMemoryBodyMetricDao`, `InMemoryMealTemplateDao`.

- [ ] **Step 4: Escrever e rodar `Migration1To2Test.kt`**

Em `Migration1To2Test.kt` usando `DriverManager.getConnection("jdbc:sqlite::memory:")`:
1. Crie o DDL exato das 6 tabelas da `v1` e insira 1 perfil, 1 meta histórica, 2 alimentos TACO/custom, 1 receita com 1 ingrediente e 1 lançamento em `meal_log_entries`.
2. Execute `DatabaseMigrations.MIGRATION_1_2_STATEMENTS` (com `PRAGMA foreign_keys = ON`).
3. Valide que todos os registros `v1` permanecem intactos, novos campos têm defaults corretos (`category == ""`, `waterGoalMl == null`), múltiplos alimentos com `barcode = NULL` são aceitos, dois alimentos com mesmo `barcode` falham por `UNIQUE constraint`, `DELETE` em `meal_templates` apaga `meal_template_items` em cascata, e confirme que `app/schemas/com.abacatudo.receitas.data.local.AbacatudoDatabase/2.json` foi gerado pelo KSP.

Run: `.\gradlew.bat testDebugUnitTest`
Expected: PASS (suíte completa existente + `Migration1To2Test`) e `2.json` presente em `app/schemas/`.

---

### Task 5: Catálogo Ampliado (`taco_foods_pt_br.json`, `builtin_recipes_pt_br.json`, `builtin_meal_plans_pt_br.json`) e Seed Incremental

**Files:**
- Modify: `app/src/main/assets/taco_foods_pt_br.json`
- Modify: `app/src/main/assets/builtin_recipes_pt_br.json`
- Create: `app/src/main/assets/builtin_meal_plans_pt_br.json`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/local/MealPlanAssetLoader.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/local/DatabaseSeeder.kt`
- Modify: `app/src/test/kotlin/com/abacatudo/receitas/data/local/AssetsValidationTest.kt`
- Create: `app/src/test/kotlin/com/abacatudo/receitas/data/local/DatabaseSeederIncrementalTest.kt`

- [ ] **Step 1: Atualizar `AssetsValidationTest.kt` primeiro (TDD)**

Amplie `AssetsValidationTest.kt` para exigir:
- `foods.size >= 450` (com `category` não vazia e `proteinType` válido em `ProteinType` quando preenchido; mínimo de `12` itens bovinos, `8` suínos, `10` aves e `12` peixes/frutos do mar).
- Todos os `226` nomes da `v1.0` preservados sem quebra.
- `recipes.size >= 60` com `category` não vazia, `proteinType` válido quando presente e 100% dos `foodName` presentes em `taco_foods_pt_br.json`.
- `builtin_meal_plans_pt_br.json` com `plans.size >= 8`, cobrindo `MealType` válidos e 100% de `referenceName` presentes em `recipes` (se `RECIPE`) ou `foods` (se `FOOD`).

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.local.AssetsValidationTest"`
Expected: FAIL (`Expected at least 450 TACO foods, got 226`).

- [ ] **Step 2: Expandir os assets JSON e criar `MealPlanAssetLoader.kt`**

1. Atualize `taco_foods_pt_br.json` para `~480–550` itens mantendo exatamente os `226` nomes da `v1.0` e preenchendo `category` e `proteinType` em todos os alimentos (cortes bovinos: patinho, coxão mole, coxão duro, alcatra, contrafilé, filé mignon, maminha, picanha sem capa, acém, músculo, lagarto, cupim, carne seca dessalgada, carne moída; suínos: lombo, filé mignon suíno, pernil, bisteca, costelinha; aves: peito, coxa, sobrecoxa sem/com pele, coração, moela, frango desfiado, peru; peixes/frutos do mar: tilápia, salmão, merluza, pescada, atum fresco/água/óleo, sardinha, bacalhau dessalgado, cação, truta, camarão, lula, mexilhão; além de laticínios, queijos, pães, tubérculos, legumes, frutas, oleaginosas e temperos).
2. Atualize `builtin_recipes_pt_br.json` para `~65` receitas brasileiras equilibradas com `category` e `proteinType`.
3. Crie `builtin_meal_plans_pt_br.json` com `10` cardápios diários completos (`Café da manhã`, `Almoço`, `Jantar`, `Lanches`).
4. Crie `MealPlanAssetLoader.kt` para ler e decodificar `builtin_meal_plans_pt_br.json` de `context.assets`.

- [ ] **Step 3: Atualizar `DatabaseSeeder.kt` para seed incremental versionado e escrever `DatabaseSeederIncrementalTest.kt`**

Atualize `TacoFoodAsset` (`category: String = ""`, `proteinType: String? = null`) e `BuiltinRecipeAsset` (`proteinType: String? = null`).
Injete em `DatabaseSeeder` lambdas testáveis:
- `bodyMetricDao: BodyMetricDao? = null`
- `userProfileDao: UserProfileDao? = null`
- `getCatalogVersion: suspend () -> Int = { 1 }`
- `saveCatalogVersion: suspend (Int) -> Unit = {}`
Quando `getCatalogVersion() < CURRENT_CATALOG_VERSION` (constante `2`) ou banco vazio:
1. Carregue `taco_foods_pt_br.json` e `builtin_recipes_pt_br.json`.
2. Insira apenas alimentos cujo `normalizedName` ainda não exista em `food_items`; nos alimentos não-custom existentes que tenham `category.isBlank()`, atualize `category` e `proteinType`.
3. Insira apenas receitas cujo `normalizedTitle` ainda não exista em `recipes`; nas receitas `BUILTIN` existentes com `category.isBlank()`, atualize `category` e `proteinType`.
4. Se `bodyMetricDao != null && bodyMetricDao.count() == 0`, busque `userProfileDao?.getProfile()` e insira o registro inicial em `body_metrics` com `weightKg = profile.weightKg`.
5. Salve `saveCatalogVersion(CURRENT_CATALOG_VERSION)`.

Crie `DatabaseSeederIncrementalTest.kt` (usando `runInTransaction` real/fake + DAOs in-memory) testando:
- Upgrade a partir de estado `v1` (com alimento custom e receita editada pelo usuário): novos alimentos/receitas entram, existentes não duplicam, receitas/alimentos custom permanecem preservados, `body_metrics` recebe ponto inicial, `catalogVersion` vai para `2`.
- Segunda chamada com `catalogVersion == 2`: é no-op.

- [ ] **Step 4: Validar testes de assets e seeder**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.local.*"`
Expected: PASS.

---

### Task 6: Novos Repositórios, Extensões de Repositórios e `AppContainer`

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/repository/WaterRepository.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/repository/BodyMetricsRepository.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/repository/MealTemplateRepository.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/repository/MealPlanRepository.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/repository/DiaryRepository.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/repository/FoodRepository.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/di/AppContainer.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/repository/WaterRepositoryTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/repository/BodyMetricsRepositoryTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/repository/MealTemplateAndCopyTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/repository/MealPlanRepositoryTest.kt`

- [ ] **Step 1: Escrever testes dos novos repositórios (TDD)**

1. `WaterRepositoryTest`: somar `+200`, `+300`, `+500`; `undoLast(date)` remove apenas o registro mais recente daquela data; entradas `<= 0` lançam `IllegalArgumentException`.
2. `BodyMetricsRepositoryTest`: registrar peso + `%` gordura opcional; sobrescrever mesma data (PK `date`); registrar data mais recente atualiza `user_profile.weightKg`; verificar retorno de `previousWeightKg` para `WeightRecalcPolicy`.
3. `MealTemplateAndCopyTest`: copiar refeição de ontem para hoje cria snapshots independentes; salvar refeição como padrão e aplicar depois em outra data funciona mesmo após alterar a receita original.
4. `MealPlanRepositoryTest`: aplicar cardápio em modo `APPEND` soma aos itens existentes; modo `REPLACE` limpa o dia e insere as 4 refeições em transação.

- [ ] **Step 2: Rodar testes para confirmar falha**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.repository.*"`
Expected: FAIL.

- [ ] **Step 3: Implementar os repositórios e atualizar `DiaryRepository`, `FoodRepository` e `AppContainer`**

- `WaterRepository`: `observeTotalForDate`, `observeRange`, `addWater(date, amountMl)`, `undoLastWater(date): Boolean`.
- `BodyMetricsRepository`: `observeAllDesc()`, `observeRange(start, end)`, `recordMetric(date, weightKg, bodyFatPercent?)` (atualiza `user_profile.weightKg` se for a data mais recente e retorna o peso anterior do perfil), `deleteMetric(date)`.
- `MealTemplateRepository`: `observeTemplates()`, `saveFromEntries(name, mealType, entries)`, `deleteTemplate(id)`.
- `DiaryRepository`: adicionar `copyMeal(sourceDate, sourceMealType, targetDate, targetMealType)`, `logDirectSnapshot(date, mealType, title, amountInGrams, displayUnit, displayQuantity, nutrition, foodItemId?, recipeId?)`, `applyTemplate(template, targetDate, targetMealType)`, `getRecentEntriesForMeal(mealType)`, `replaceDayEntries(date, entries)`.
- `MealPlanRepository`: carrega planos via `MealPlanAssetLoader` (ou lista injetada para teste), resolve `referenceName` no `RecipeDao` / `FoodItemDao` e aplica `APPEND` ou `REPLACE` em transação.
- `FoodRepository`: `normalizeBarcode(raw)` (trim; vazio → `null`), `findByBarcode(raw)`, parâmetros opcionais `category`, `proteinType`, `barcode`, `brand` em `createCustomFood`, `searchFoods(query, proteinType: ProteinType? = null)`.
- `AppContainer.kt`: atualizar `databaseSeeder` (com `bodyMetricDao`, `userProfileDao`, `catalogVersionFlow.first()`, `saveCatalogVersion`), instanciar `ApiKeyCipher`, `SettingsDataStore`, `waterRepository`, `bodyMetricsRepository`, `mealTemplateRepository`, `mealPlanRepository`, `imageCompressor`, `openFoodFactsClient`.

- [ ] **Step 4: Rodar testes de repositório**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.repository.*"`
Expected: PASS.

---

### Task 7: Camada Remota (`GeminiAiNutritionService` Multimodal, `OpenFoodFactsClient` e `RecipeWebScraper`)

**Files:**
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/remote/AiNutritionService.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/remote/GeminiAiNutritionService.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/data/remote/OpenFoodFactsClient.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/data/remote/RecipeWebScraper.kt`
- Modify (atualizar `FakeAiNutritionService`): `DetalheReceitaViewModelTest.kt`, `ImportarReceitaViewModelTest.kt`, `PerfilViewModelTest.kt`, `ReceitasViewModelTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/remote/GeminiAiNutritionServiceTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/data/remote/OpenFoodFactsClientTest.kt`
- Modify Test: `app/src/test/kotlin/com/abacatudo/receitas/data/remote/RecipeWebScraperTest.kt`

- [ ] **Step 1: Escrever testes com `MockWebServer` (TDD)**

1. `GeminiAiNutritionServiceTest.kt`:
   - `analyzePlatePhoto` envia payload contendo `inlineData` (`mimeType = "image/jpeg"`, base64) e decodifica `AiPlateAnalysisResult`.
   - Imagem acima do teto (`> MAX_IMAGE_BYTES`) retorna `RemoteErrorKind.IMAGE_TOO_LARGE` antes de chamar rede.
   - `extractNutritionLabel`, `parseNaturalMealText`, `suggestForRemainingMacros` e `suggestRecipesFromFridge` (com e sem imagem) decodificam JSON com e sem cercas markdown.
2. `OpenFoodFactsClientTest.kt`:
   - `status = 1` com `nutriments` completos retorna produto `pt-BR` normalizado por `100 g`.
   - `status = 0` retorna `RemoteErrorKind.NOT_FOUND`.
   - `status = 1` faltando `energy-kcal_100g` ou todos os macros retorna `RemoteErrorKind.NOT_FOUND` (orientando foto do rótulo).
   - Offline ou timeout retorna `OFFLINE` / `TIMEOUT`.
3. `RecipeWebScraperTest.kt`:
   - Link `http://` retorna mensagem clara compatível com bloqueio de tráfego não-TLS (ou upgrade HTTPS configurável em teste).

- [ ] **Step 2: Estender `AiNutritionService.kt` e atualizar `FakeAiNutritionService` nos 4 ViewModelTests**

Adicionar em `RemoteErrorKind`: `NOT_FOUND`, `IMAGE_TOO_LARGE`, `INVALID_IMAGE`.
Adicionar DTOs `@Serializable`:
- `AiDetectedFoodItem(name, amountInGrams, displayUnit, displayQuantity, kcal, proteinG, carbsG, fatG, fiberG = 0.0, confidence = "MEDIUM")`
- `AiPlateAnalysisResult(mealSummary, items: List<AiDetectedFoodItem>)`
- `AiNutritionLabelResult(productName, brand = "", servingSizeDescription = "", kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, fiberPer100g = 0.0, barcode: String? = null)`
- `AiMealSuggestion(title, reason, servingsYield = 1.0, prepInstructions = "", ingredients: List<AiRecipeIngredient>)`
Adicionar os 5 métodos `suspend` na interface `AiNutritionService` e nos 4 `FakeAiNutritionService`.

- [ ] **Step 3: Implementar multimodal em `GeminiAiNutritionService.kt`, criar `OpenFoodFactsClient.kt` e ajustar `RecipeWebScraper.kt`**

- Em `GeminiAiNutritionService.kt`: atualizar `GeminiPart(val text: String? = null, val inlineData: GeminiInlineData? = null)` + `GeminiInlineData(val mimeType: String, val data: String)`. Garantir que `decodeGeminiResponse` leia `parts.firstNotNullOfOrNull { it.text?.takeIf(String::isNotBlank) }`.
- Em `OpenFoodFactsClient.kt`: `suspend fun fetchProductByBarcode(ean: String): RemoteResult<OpenFoodFactsProduct>`, consultando `{baseUrl}api/v2/product/$cleanEan.json?fields=product_name,product_name_pt,brands,serving_size,nutriments`, com `User-Agent: AbacatudoReceitas/2.0 (Android)`.
- Em `RecipeWebScraper.kt`: rejeitar `http://` quando `rejectCleartextHttp = true` (default) orientando usar `https://` ou colar o texto, alinhado ao `usesCleartextTraffic="false"` do manifest.

- [ ] **Step 4: Rodar suíte remota**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.data.remote.*"`
Expected: PASS.

---

### Task 8: Mídia, Scanner EAN e Voz (`core/media`)

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/core/media/ImageCompressor.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/core/media/TempCameraFileHelper.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/core/media/BarcodeScannerLauncher.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/core/media/VoiceInputHelper.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/core/media/ImageCompressorMathTest.kt`

- [ ] **Step 1: Escrever `ImageCompressorMathTest.kt` (TDD)**

Validar cálculo puro de `computeSampleSize(width, height, maxDimension = 1280)` (retorna potência de 2 adequada, nunca `< 1`) e `computeTargetDimensions(width, height, maxDimension = 1280)` (mantém proporção exata, não amplia imagens menores que `1280 px`).

- [ ] **Step 2: Implementar os 4 helpers de `core/media`**

- `ImageCompressor`: lê orientação EXIF (`ExifInterface`), decodifica com `inSampleSize`, rotaciona se necessário, redimensiona para lado maior `≤ 1280 px`, comprime em JPEG (`quality = 80`, reduzindo para `65` se passar de `2_800_000` bytes para caber em `< 4 MB` Base64).
- `TempCameraFileHelper`: cria arquivo em `File(context.cacheDir, "camera_temp")` e retorna URI via `FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)`; método `deleteQuietly(uri/file)`.
- `BarcodeScannerLauncher`: usa `GmsBarcodeScanning.getClient(context, options)` (EAN-13, EAN-8, UPC-A, UPC-E) com `kotlinx-coroutines-play-services` (`await()`), mapeando cancelamento e `MlKitException` / Play Services ausente para `BarcodeScanOutcome.Unavailable`.
- `VoiceInputHelper`: `isAvailable(context)` via `packageManager.resolveActivity`, `buildIntent()` com `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, `EXTRA_LANGUAGE = "pt-BR"`.

- [ ] **Step 3: Rodar teste**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.core.media.*"`
Expected: PASS.

---

### Task 9: Rotina Diária na Aba `Hoje` (Água, Cópia, Padrões, Recentes e Atalhos)

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/components/ProteinFilterRow.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/components/WaterTrackerCard.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/hoje/MealCopyDialogs.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/hoje/HojeViewModel.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/hoje/HojeScreen.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/hoje/MealQuickPickerSheet.kt`
- Modify Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/hoje/HojeViewModelTest.kt`

- [ ] **Step 1: Expandir `HojeViewModelTest.kt` (TDD)**

Adicionar testes para:
- Meta automática de água pelo peso (`70 kg -> 2450 ml`), registro `+200`/`+300`/`+500 ml` e `undoLastWater()`.
- `copyMealFromDate(yesterday, LUNCH, LUNCH)` cria novos lançamentos com timestamp atual.
- `saveMealAsTemplate` + `applyMealTemplate` + `deleteMealTemplate`.
- Filtro por `ProteinType` na aba de alimentos do picker e lista `recentItems` por refeição.

- [ ] **Step 2: Implementar componentes modulares (`ProteinFilterRow`, `WaterTrackerCard`, `MealCopyDialogs`)**

- `ProteinFilterRow(selected: ProteinType?, onSelect: (ProteinType?) -> Unit)`: `LazyRow` com chips em `pt-BR` (`Todas`, `Bovina`, `Aves`, `Suína`, `Peixe`, `Frutos do mar`, `Ovos`, `Vegetal`).
- `WaterTrackerCard`: mostra progresso em `ml`, barra animada, botões `+200 ml`, `+300 ml`, `+500 ml`, `+ Outro` (diálogo numérico) e `Desfazer`.
- `MealCopyDialogs`: diálogos para escolher data de origem da cópia (com prévia dos itens), nomear novo padrão de refeição e gerenciar padrões salvos.

- [ ] **Step 3: Atualizar `HojeViewModel.kt`, `HojeScreen.kt` e `MealQuickPickerSheet.kt`**

- Em `HojeScreen`: adicionar callbacks opcionais `onOpenSmartEntry`, `onOpenBarcodeScanner`, `onOpenRemainingSuggestions`, `onOpenMealPlans`; inserir `WaterTrackerCard`, botão `"O que posso comer?"`, barra compacta de ações rápidas e menu `⋮` em cada refeição.
- Em `MealQuickPickerSheet`: adicionar seção **Recentes**, nova aba **Padrões** e `ProteinFilterRow` na aba **Alimentos**.

- [ ] **Step 4: Rodar testes e verificar build**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.ui.screens.hoje.*"; if ($LASTEXITCODE -eq 0) { .\gradlew.bat assembleDebug }`
Expected: PASS e `assembleDebug` sem erros.

---

### Task 10: Peso & `%` Gordura, Resumo Hídrico no `Histórico` e Meta de Água no `Perfil`

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/components/BodyMetricsSection.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/historico/HistoricoViewModel.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/historico/HistoricoScreen.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/perfil/PerfilViewModel.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/perfil/PerfilScreen.kt`
- Modify Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/historico/HistoricoViewModelTest.kt`
- Modify Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/perfil/PerfilViewModelTest.kt`

- [ ] **Step 1: Expandir `HistoricoViewModelTest.kt` e `PerfilViewModelTest.kt` (TDD)**

- `HistoricoViewModelTest`: período `NINETY_DAYS`, média de água e dias na meta, registro de peso (`75 -> 73.5`) disparando `recalcSuggestion` quando `useAutoGoal == true`, confirmação gravando nova meta em `goal_history` apenas a partir de hoje.
- `PerfilViewModelTest`: meta manual de água (`null` volta para automático), registro rápido de peso + `%` gordura sincronizando `body_metrics`.

- [ ] **Step 2: Criar `BodyMetricsSection.kt` e atualizar `Historico*` e `Perfil*`**

- `BodyMetricsSection`: gráfico em `Canvas` com eixo de peso (`kg`), pontos opcionais de `%` gordura, variação acumulada, botão `+ Registrar peso / % gordura` e lista editável/excluível.
- `HistoricoScreen`: adiciona opção `90 dias`, resumo hídrico no card superior, `BodyMetricsSection` e diálogo/banner de confirmação para recalcular meta quando `WeightRecalcPolicy` sugerir.
- `PerfilScreen`: adiciona campo opcional `Meta diária de água (ml)` com legenda do valor automático calculado pelo peso, campo opcional `% gordura` ao atualizar peso e badge informando armazenamento cifrado no Android Keystore.

- [ ] **Step 3: Rodar testes**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.ui.screens.historico.*" --tests "com.abacatudo.receitas.ui.screens.perfil.*"`
Expected: PASS.

---

### Task 11: Filtros por Proteína em `Receitas` e Tela `Cardápios`

**Files:**
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/receitas/ReceitasViewModel.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/receitas/ReceitasScreen.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/cardapios/CardapiosViewModel.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/cardapios/CardapiosScreen.kt`
- Modify Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/receitas/ReceitasViewModelTest.kt`
- Create Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/cardapios/CardapiosViewModelTest.kt`

- [ ] **Step 1: Escrever testes (TDD)**

- `ReceitasViewModelTest`: filtrar por `ProteinType.PEIXE` retorna apenas receitas com `proteinType == "PEIXE"`.
- `CardapiosViewModelTest`: carrega planos, filtra por proteína, detecta dia já preenchido pedindo escolha `APPEND` vs `REPLACE`, aplica plano e emite mensagem de sucesso.

- [ ] **Step 2: Implementar atualizações em `Receitas*` e nova tela `Cardapios*`**

- Em `ReceitasScreen`: integrar `ProteinFilterRow` + chips de acesso rápido para **Geladeira** e **Cardápios**.
- Em `CardapiosScreen`: listar `BuiltinMealPlan` com totais nutricionais calculados, expansão das 4 refeições, seletor de data e diálogo de confirmação (`Somar` vs `Substituir`).

- [ ] **Step 3: Rodar testes**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.ui.screens.receitas.*" --tests "com.abacatudo.receitas.ui.screens.cardapios.*"`
Expected: PASS.

---

### Task 12: Hub Unificado `RegistroInteligente` (Foto do Prato + Frase Natural / Voz)

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/inteligente/RegistroInteligenteViewModel.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/inteligente/RegistroInteligenteScreen.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/inteligente/RegistroInteligenteViewModelTest.kt`

- [ ] **Step 1: Escrever `RegistroInteligenteViewModelTest.kt` (TDD)**

Cobrir:
1. Análise offline de frase natural (`NaturalMealTextParser`) popula itens com origem `TACO local` e permite editar quantidade recalculando kcal/macros proporcionalmente.
2. Refinamento com Gemini (mock) substitui/enriquece itens preservando edição posterior e troca manual por item TACO.
3. Análise de foto de prato popula itens com selo `Estimado por IA` + confiança (`HIGH`/`MEDIUM`/`LOW`).
4. `confirmAndLogAll()` grava todos os itens marcados no `DiaryRepository` para a data e `MealType` selecionados.

- [ ] **Step 2: Implementar `RegistroInteligenteViewModel` e `RegistroInteligenteScreen`**

- Alternância entre modo `Foto do prato` (câmera nativa `TakePicture` + galeria `PickVisualMedia`) e `Texto / Voz` (campo livre + microfone `VoiceInputHelper`).
- Lista editável de revisão unificada: alterar gramas/medida, trocar por alimento da base TACO (seletor modal simples), remover item, escolher refeição e confirmar lançamento em lote.
- Garantia de deletar arquivo temporário da câmera em bloco `finally` ao concluir ou sair.

- [ ] **Step 3: Rodar testes**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.ui.screens.inteligente.*"`
Expected: PASS.

---

### Task 13: `ScannerProduto` (EAN + Rótulo), `SugestoesSaldo` e `Geladeira`

**Files:**
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/scanner/ScannerProdutoViewModel.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/scanner/ScannerProdutoScreen.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/saldo/SugestoesSaldoViewModel.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/saldo/SugestoesSaldoScreen.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/geladeira/GeladeiraViewModel.kt`
- Create: `app/src/main/kotlin/com/abacatudo/receitas/ui/screens/geladeira/GeladeiraScreen.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/scanner/ScannerProdutoViewModelTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/saldo/SugestoesSaldoViewModelTest.kt`
- Test: `app/src/test/kotlin/com/abacatudo/receitas/ui/screens/geladeira/GeladeiraViewModelTest.kt`

- [ ] **Step 1: Escrever os 3 arquivos de teste (TDD)**

- `ScannerProdutoViewModelTest`: cache local acerta antes da rede; EAN ausente localmente consulta Open Food Facts e pré-preenche formulário `100 g`; `NOT_FOUND` abre CTA de foto do rótulo; foto do rótulo via Gemini preenche macros `100 g`; salvar grava em `food_items` com `barcode` normalizado (e lança no diário quando aberto de `Hoje`).
- `SugestoesSaldoViewModelTest`: calcula saldo restante correto (`meta - consumido`), envia ao `AiNutritionService.suggestForRemainingMacros`, permite salvar receita ou registrar direto (`isInLibrary = false`).
- `GeladeiraViewModelTest`: envia ingredientes/foto para `suggestRecipesFromFridge`, calcula breakdown nutricional por porção e salva receita na biblioteca.

- [ ] **Step 2: Implementar os 3 pares de Screen + ViewModel**

- `ScannerProdutoScreen`: botão `Escanear código de barras`, input manual de EAN + `Buscar`, botão `Fotografar rótulo (IA)` e formulário editável por `100 g/ml` (+ gramas consumidas opcionais se vier de `Hoje`).
- `SugestoesSaldoScreen`: card com saldo restante (kcal, P, C, G), chips opcionais de preferência proteica, cards de sugestões com `Registrar na refeição` e `Salvar receita`.
- `GeladeiraScreen`: campo de ingredientes + botão voz + anexar foto da geladeira (`TakePicture`/`PickVisualMedia`), cards de `AiRecipeCandidate` reutilizando a UX de preview de `ReceitasScreen`.

- [ ] **Step 3: Rodar os 3 conjuntos de testes**

Run: `.\gradlew.bat testDebugUnitTest --tests "com.abacatudo.receitas.ui.screens.scanner.*" --tests "com.abacatudo.receitas.ui.screens.saldo.*" --tests "com.abacatudo.receitas.ui.screens.geladeira.*"`
Expected: PASS.

---

### Task 14: Navegação Final (`Screen.kt` + `AbacatudoNavHost.kt`) e Verificação de Release

**Files:**
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/navigation/Screen.kt`
- Modify: `app/src/main/kotlin/com/abacatudo/receitas/ui/navigation/AbacatudoNavHost.kt`

- [ ] **Step 1: Atualizar `Screen.kt`**

Adicionar as 5 rotas `@Serializable`:
```kotlin
    @Serializable
    data class RegistroInteligente(
        val date: String,
        val mealType: MealType,
        val initialMode: SmartEntryMode = SmartEntryMode.PLATE_PHOTO,
    ) : Screen

    @Serializable
    data class ScannerProduto(
        val returnToDate: String? = null,
        val returnToMealType: MealType? = null,
    ) : Screen

    @Serializable
    data class SugestoesSaldo(
        val date: String,
        val mealType: MealType,
    ) : Screen

    @Serializable
    data object Geladeira : Screen

    @Serializable
    data class Cardapios(
        val targetDate: String? = null,
    ) : Screen
```

- [ ] **Step 2: Conectar rotas e ViewModelFactories em `AbacatudoNavHost.kt`**

Conecte os callbacks de `HojeScreen` (`onOpenSmartEntry`, `onOpenBarcodeScanner`, `onOpenRemainingSuggestions`, `onOpenMealPlans`) e `ReceitasScreen` (`onOpenFridge`, `onOpenMealPlans`, `onOpenRecipeDetail`), mantendo `showBottomBar = tabs.any { it.isSelected(currentDestination) }` para exibir a barra inferior apenas nas 4 abas principais.

- [ ] **Step 3: Verificação completa de testes, Debug e Release**

1. Rodar toda a suíte unitária sem cache de tarefas:
```powershell
.\gradlew.bat testDebugUnitTest --rerun-tasks
```
Expected: `BUILD SUCCESSFUL`, 0 falhas, 0 erros, 0 skipped.

2. Gerar APK Debug:
```powershell
.\gradlew.bat assembleDebug
```
Expected: `app/build/outputs/apk/debug/app-debug.apk` atualizado.

3. Gerar APK Release (assinado com `keystore/abacatudo-release.jks` via `local.properties`):
```powershell
.\gradlew.bat assembleRelease
```
Expected: `app/build/outputs/apk/release/app-release.apk` gerado com sucesso.

4. Confirmar schema Room exportado:
```powershell
Test-Path "app/schemas/com.abacatudo.receitas.data.local.AbacatudoDatabase/2.json"
```
Expected: `True`.
