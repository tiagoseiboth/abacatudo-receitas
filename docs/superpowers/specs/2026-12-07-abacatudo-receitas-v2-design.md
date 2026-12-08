# Documento de Design — Abacatudo Receitas (v2.0)

> **Data:** 2026-12-07  
> **Versão alvo:** `v2.0` (`com.abacatudo.receitas`)  
> **Documento anterior:** [2026-12-02-abacatudo-receitas-design.md](2026-12-02-abacatudo-receitas-design.md) (`v1.0`)  
> **Status:** Design validado (pronto para plano de implementação)

---

## 1. Resumo de Entendimento (Understanding Summary)

- **O que será construído:** evolução coesa em pacote único (`v2.0`) do **Abacatudo Receitas**, integrando **4 melhorias de rotina diária e catálogo** e **5 recursos de IA e câmera**, além de saneamento técnico, segurança e compatibilidade de atualização:
  - **Rotina diária e catálogo (offline-first):** (1) registro mais rápido no diário (copiar refeição, combos/refeições padrão, atalhos de recentes); (2) hidratação diária com meta baseada no peso, atalhos rápidos e histórico; (3) acompanhamento de peso (`kg`) e taxa de gordura corporal (`%`) com gráfico e gatilho de recálculo de meta; (4) ampliação do catálogo TACO (`~450–600` alimentos com variedade de cortes/preparos de carnes), receitas (`~60–80` com filtro por categoria/proteína) e `8–12` modelos prontos de cardápio diário aplicáveis em 1 toque.
  - **IA e câmera (online, sempre com revisão antes de salvar):** (5) foto do prato; (6) leitura de código de barras (Open Food Facts + cache local) e foto de rótulo nutricional; (7) sugestão do que comer pelo saldo restante do dia; (8) receita com o que há na geladeira (texto e/ou foto); (9) registro rápido por frase natural ou voz.
- **Por que existe:** reduzir drasticamente o atrito para registrar refeições cotidianas, enriquecer a aderência à culinária brasileira (cortes de carnes, água, composição corporal) e aproveitar visão/linguagem do Gemini sem comprometer a confiabilidade nutricional.
- **Para quem é:** uso pessoal, família e amigos via APK distribuído diretamente (assinado com `keystore/abacatudo-release.jks`), com cada usuário utilizando sua própria chave gratuita do Gemini.
- **Restrições-chave:**
  - 100% gratuito, em português brasileiro (`pt-BR`), offline-first, sem login, sem nuvem e sem backend proxy próprio.
  - Atualização **sem perda de dados** sobre a `v1.0` (`Migration(1, 2)` no Room + seed incremental não-destrutivo) + correções técnicas e de segurança já mapeadas.
  - Ambiente Android alvo padronizado: `minSdk = 26`, `compileSdk = 37` (minor `2`), `targetSdk = 37`, `buildToolsVersion = "37.0.0"`, `jvmToolchain(21)`.
- **Não-objetivos explícitos (fora da v2.0):**
  - Chat conversacional aberto no Abacate Flutuante.
  - Planejamento semanal com lista de compras automática.
  - Modo cozinha (tela sempre ativa / checklist passo a passo).
  - Notificações ou lembretes locais agendados.
  - Conta de usuário, sincronização em nuvem ou backend intermediário.
  - Integração com Health Connect, Google Fit ou wearables.
  - Anúncios, paywall, rede social ou exportação de relatórios em PDF.
- **Critérios de sucesso:**
  - Registrar uma refeição recorrente em poucos segundos mesmo offline.
  - Fotografar prato/rótulo ou bipar embalagem com revisão transparente antes de persistir.
  - Acompanhar água, peso e `%` de gordura integrados às metas e ao histórico.
  - Atualizar a partir do APK `v1.0` mantendo receitas, alimentos customizados, chave/preferências e lançamentos históricos intactos.

---

## 2. Premissas e Requisitos Não-Funcionais (Assumptions & NFRs)

- **Desempenho:** buscas locais (~600 alimentos, ~80 receitas) e leitura do diário em `< 100 ms`; imagens redimensionadas e comprimidas antes do envio (`≤ 1280 px` no lado maior, JPEG ~80%) para reduzir latência, consumo de banda e tokens.
- **Escala:** dezenas de usuários independentes (1 SQLite local por aparelho, milhares de lançamentos anuais); todas as chamadas ao Gemini ocorrem exclusivamente sob demanda do usuário (nunca em segundo plano), preservando a cota gratuita da API.
- **Segurança e privacidade:** chave da API do Gemini cifrada localmente via **Android Keystore (AES-256-GCM)** e **excluída** do Auto Backup e transferência de dispositivos; fotos capturadas para análise são gravadas apenas em `cacheDir` e removidas logo após a resposta/descarte; permissões de câmera e microfone solicitadas somente no acionamento explícito do recurso.
- **Confiabilidade e disponibilidade:** 100% dos fluxos offline abrem e funcionam sem internet nem chave API; toda estimativa gerada por IA ou obtida por EAN exibe selo de origem e exige revisão/confirmação explícita do usuário antes de gravar no banco; migração Room `v1 → v2` determinística e testada.
- **Manutenção e modularidade:** evitar crescimento das telas grandes existentes (`~800–1013` linhas) extraindo novos componentes e fluxos para pacotes/arquivos próprios; ativar `exportSchema = true` no Room com versionamento de schemas em `app/schemas/`.
- **Entrada por voz:** reconhecimento nativo do Android (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`), enviando apenas o texto transcrito ao parser híbrido (sem envio de áudio ao Gemini).
- **Código de barras:** consulta à API pública gratuita **Open Food Facts API v2** (sem necessidade de chave), com cache local em `food_items` e fallback direto para foto do rótulo via Gemini quando o produto não existir ou estiver incompleto.

---

## 3. Decision Log Completo (`D1`–`D11`)

| ID | Decisão | Alternativas consideradas | Motivo da escolha |
| :--- | :--- | :--- | :--- |
| **D1** | Pacote único `v2.0` unindo rotina diária + catálogo ampliado + IA/câmera | Focar só em rotina, só em IA, ou dividir em fases `v1.1`/`v1.2`/`v2.0` | Projetar schema Room `v2`, navegação, permissões e `AiNutritionService` integrados desde o início sem retrabalho |
| **D2** | Público pessoal/família e amigos (APK direto, chave própria do Gemini, sem backend/login) | Backend proxy na nuvem para distribuição pública em loja | Zero custo operacional, privacidade local e aderência direta ao modelo offline-first |
| **D3** | Preservar 100% dos dados da `v1.0` (`Migration(1, 2)` + seed incremental) e incluir correções técnicas/segurança | Instalação limpa ou ajustes mínimos apenas de build | Upgrade seguro sobre o APK `v1.0` assinado e correção de fragilidades de manifesto/backup/chave |
| **D4** | Expandir TACO (`~450–600` alimentos, cortes/preparos variados de carnes), receitas (`~60–80` com filtro por categoria/proteína) e `8–12` cardápios diários prontos em 1 toque | Expandir apenas TACO/receitas sem cardápios prontos, ou gerar cardápios só via Gemini | Agilidade offline imediata com ampla cobertura de proteínas brasileiras |
| **D5** | Métricas corporais restritas a **peso (`kg`)** e **taxa de gordura corporal (`%`, opcional)** | Incluir medidas de cintura, quadril, abdômen ou dobras | Acompanhamento objetivo e aderente à meta de emagrecimento sem excesso de campos |
| **D6** | Leitura de código de barras via **Open Food Facts API v2** com cache local e fallback para foto do rótulo via Gemini | Apenas foto no Gemini ou apenas digitação manual | Consulta gratuita sem gastar cota do Gemini quando o EAN já estiver catalogado |
| **D7** | Padronizar ambiente local com Android SDK `37.2` + Build-Tools `37.0.0` em `E:\Android\Sdk` e desaninhar pasta duplicada | Reduzir `compileSdk` para `36` | Alinhamento total com a configuração de build existente da `v1.0` |
| **D8** | **Opção A (Escolhida):** Evolução modular sobre a base atual + captura nativa + Google Code Scanner + hub de revisão unificado | Opção B (CameraX + ML Kit bundled) e Opção C (Gemini-first sem scanner dedicado) | Melhor equilíbrio entre leveza de APK, confiabilidade em diferentes aparelhos, testabilidade e velocidade de entrega |
| **D9** | Cifragem da chave Gemini com Android Keystore (AES-256-GCM) + exclusão explícita em `backup_rules.xml` e `data_extraction_rules.xml` + migração automática da chave legada da `v1.0` | Manter texto puro no DataStore ou `EncryptedSharedPreferences` depreciado | Protege a credencial contra leitura casual/backup em nuvem usando API padrão atual do Android |
| **D10** | Entrada por voz via `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` nativo alimentando parser híbrido (local offline + refinamento Gemini) | Gravação de áudio enviada ao Gemini multimodal | Menor latência, zero consumo de cota na transcrição e funcionamento offline com o parser local |
| **D11** | Criar `app/proguard-rules.pro` completo e manter `isMinifyEnabled = false` por padrão (validação de R8 opcional na etapa de release) | Ativar R8 imediatamente sem regras validadas ou deixar arquivo ausente | Corrige referência quebrada no `build.gradle.kts` sem introduzir risco prematuro de stripping em runtime |

---

## 4. Abordagens Avaliadas

- **Opção A — Evolução Modular + Captura Nativa + Google Code Scanner + Revisão Unificada *(Escolhida)*:** aproveita `AppContainer`, Room e Material 3 existentes; usa `TakePicture`/`PickVisualMedia` para fotos, `play-services-code-scanner` para EAN, `RecognizerIntent` para voz e uma tela única de revisão para entradas naturais/visuais. *Trade-off:* o scanner rápido depende do Google Play Services (mitigado por campo de digitação manual de EAN e foto do rótulo).
- **Opção B — Câmera Embutida Unificada (CameraX + ML Kit On-Device) *(Descartada)*:** tela própria ao vivo alternando modos de captura com ML Kit empacotado. *Motivo do descarte:* aumenta significativamente o tamanho do APK, a complexidade de ciclo de vida/rotação/foco entre fabricantes e o esforço de manutenção para ganho marginal frente ao fluxo nativo.
- **Opção C — Enxuta "Câmera Nativa + Gemini-First" *(Descartada)*:** sem scanner ao vivo dedicado, dependendo de foto ou digitação manual de EAN. *Motivo do descarte:* piora a ergonomia ao escanear embalagens no dia a dia e consome mais cota do Gemini para rótulos triviais.

---

## 5. Design Final Detalhado (`v2.0`)

### 5.1 Arquitetura, Fundação Técnica e Migração `v1 → v2`

```mermaid
flowchart LR
    UI["Camada UI (Compose + ViewModels)"] --> Domain["Camada Domain (Calculadoras, Parsers, Casos de Uso)"]
    UI --> Media["core/media (ImageCompressor, FileProvider, Voz Nativa)"]
    Domain --> Repos["Repositórios (Diary, Recipe, Food, Profile, Water, BodyMetrics)"]
    Repos --> RoomDB["Room DB v2 (Migration 1->2, exportSchema=true)"]
    UI --> Scanner["Google Code Scanner (EAN)"]
    Scanner --> OFF["OpenFoodFactsClient (API v2 + Cache food_items)"]
    OFF -->|Não encontrado| Gemini["GeminiAiNutritionService (Texto + inlineData JPEG)"]
    Domain --> Gemini
    Media --> Gemini
    Security["core/security (Android Keystore AES-256-GCM)"] --> Settings["SettingsDataStore"]
    Settings --> Gemini
```

- **Injeção de dependências (`AppContainer.kt`):** mantém construção manual sem reflexão, adicionando `ApiKeyCipher`, `ImageCompressor`, `OpenFoodFactsClient`, `WaterRepository`, `BodyMetricsRepository` e `MealTemplateRepository`.
- **Segurança (`core/security/ApiKeyCipher` + `SettingsDataStore`):**
  - Chave da API do Gemini cifrada com chave simétrica `AES/GCM/NoPadding` mantida no `AndroidKeyStore`.
  - No DataStore (`abacatudo_settings`), persiste o par cifrado (`iv:ciphertext` em Base64) em vez da string legível. Se encontrar a preferência legada `gemini_api_key` da `v1.0`, migra automaticamente na primeira leitura para o formato cifrado e remove a chave em texto puro.
  - `backup_rules.xml` e `data_extraction_rules.xml` passam a ser referenciados explicitamente no `AndroidManifest.xml`, excluindo `abacatudo_settings.preferences_pb` do backup/transferência em nuvem e mantendo o banco Room elegível ao backup local.
- **Correções de manifesto, build e inicialização:**
  - Mover `android:windowSoftInputMode="adjustResize"` de `<application>` para `<activity>` (`MainActivity`) no `AndroidManifest.xml`, além de configurar `<provider>` (`FileProvider`) para fotos temporárias em `cacheDir`.
  - Remover `androidx-navigation3-runtime`, `androidx-navigation3-ui` e `androidx-lifecycle-viewmodel-navigation3` não utilizadas de `app/build.gradle.kts` e `gradle/libs.versions.toml`.
  - Criar `app/proguard-rules.pro` cobrindo `kotlinx.serialization`, Room, OkHttp, Jsoup e Google Play Services Code Scanner.
  - Adicionar `*.apk` ao `.gitignore` da raiz para evitar versionamento acidental de artefatos de build.
  - Remover a chamada duplicada de `container.databaseSeeder.seedIfNeeded()` em `MainActivity.onCreate()`, mantendo execução única assíncrona coordenada no `AbacatudoApplication` (e aguardada com segurança pelo `AbacatudoNavHost` caso o usuário abra o app no instante do primeiro seed).
- **Migração Room (`AbacatudoDatabase`, `version = 2`, `exportSchema = true`):**
  - `Migration(1, 2)` executada via SQL explícito (`ALTER TABLE` com valores default seguros e `CREATE TABLE` + índices para as novas entidades), garantindo preservação total dos dados da `v1.0`.
  - Schemas JSON exportados em `app/schemas/` para rastreabilidade e testes de migração.

---

### 5.2 Modelo de Dados Local (`v2`) e Catálogo Ampliado

#### Alterações em tabelas existentes (`Entities.kt`)
- **`user_profile`:** adiciona `waterGoalMl: Int? = null` (`null` indica cálculo automático pelo peso; valor preenchido indica meta manual).
- **`food_items`:** adiciona `category: String = ""`, `proteinType: String? = null` (`BOVINA`, `SUINA`, `AVES`, `PEIXE`, `FRUTOS_DO_MAR`, `OVOS`, `VEGETAL`), `barcode: String? = null` (com índice único parcial `WHERE barcode IS NOT NULL` ou índice dedicado para lookup instantâneo) e `brand: String? = null`.
- **`recipes`:** adiciona `category: String = ""` (aproveitando o campo já existente no JSON da `v1.0`) e `proteinType: String? = null`.

#### Novas tabelas Room
- **`water_logs`:** `id` (PK), `date` (`YYYY-MM-DD`, indexado), `amountMl` (`Int > 0`), `loggedAt` (`Long`).
- **`body_metrics`:** `date` (`YYYY-MM-DD`, PK — consolidado diário editável), `weightKg` (`Double`), `bodyFatPercent` (`Double?` — opcional, conforme **D5**), `updatedAt` (`Long`).
- **`meal_templates`:** `id` (PK), `name` (`String`), `defaultMealType` (`MealType?`), `createdAt` (`Long`).
- **`meal_template_items`:** `id` (PK), `templateId` (FK `meal_templates.id` `ON DELETE CASCADE`, indexado), `entryType` (`RECIPE` | `FOOD`), `recipeId` (`Long?`, `ON DELETE SET NULL`), `foodItemId` (`Long?`, `ON DELETE SET NULL`), `titleSnapshot` (`String`), `servings` (`Double?`), `amountInGrams` (`Double?`), `displayUnit` (`String?`), `displayQuantity` (`Double?`), `kcalSnapshot` (`Double`), `proteinSnapshotG` (`Double`), `carbsSnapshotG` (`Double`), `fatSnapshotG` (`Double`), `fiberSnapshotG` (`Double`).

#### Catálogo ampliado e seed incremental (`DatabaseSeeder`)
- **`taco_foods_pt_br.json`:** ampliado de `226` para **~450–600 alimentos** brasileiros com `category` e `proteinType`, cobrindo cortes e preparos variados (bovinos: patinho, coxão mole, alcatra, contrafilé, acém, músculo, carne moída magra/comum; suínos: lombo, filé mignon suíno, pernil, bisteca; aves: peito, sobrecoxa sem/com pele, coxa, coração; peixes e frutos do mar: tilápia, salmão, merluza, sardinha, atum, camarão, cação; além de laticínios, vegetais, grãos e preparos regionais).
- **`builtin_recipes_pt_br.json`:** ampliado de `28` para **~60–80 receitas** com `category` e `proteinType`, distribuídas por café da manhã, almoço, jantar e lanches.
- **`builtin_meal_plans_pt_br.json` (novo asset):** **8–12 modelos de cardápio diário** (ex.: *Dia Prático com Frango ~1600 kcal*, *Dia Proteico com Carne Bovina ~1800 kcal*, *Dia Leve com Peixe ~1500 kcal*, *Dia Econômico com Suíno e Ovos ~1700 kcal*, *Dia Vegetariano ~1650 kcal*), compostos pelas 4 refeições referenciando receitas/alimentos embutidos por nome exato.
- **Versionamento incremental (`catalogVersion` no DataStore):**
  - Quando `savedCatalogVersion < CURRENT_CATALOG_VERSION` (ex.: `2`), `DatabaseSeeder` executa dentro de transação:
    1. Insere somente alimentos e receitas `BUILTIN` cujo `normalizedName`/`normalizedTitle` ainda não exista (preservando receitas editadas/excluídas e alimentos customizados do usuário).
    2. Preenche `category` e `proteinType` nos alimentos e receitas `BUILTIN` existentes da `v1.0` cujo campo esteja vazio.
    3. Em upgrades `v1 → v2`, se `body_metrics` estiver vazia e `user_profile` já existir, cria o ponto inicial em `body_metrics` com a data da migração e `user_profile.weightKg`.

---

### 5.3 Fluxos de Rotina Diária (Offline-First)

- **Registro rápido no diário (`Hoje`):**
  - Cada card de refeição (`Café da manhã`, `Almoço`, `Jantar`, `Lanches`) ganha menu compacto (`⋮`) com: **Copiar de ontem**, **Copiar de outra data** (seletor de data com prévia dos itens), **Salvar como refeição padrão** (quando houver `≥ 1` item na refeição) e **Aplicar refeição padrão**.
  - `MealQuickPickerSheet` passa a incluir a seção **Recentes** (últimos alimentos/receitas registrados naquele `MealType`) e uma nova aba **Padrões** (combos salvos em `meal_templates`), permitindo lançar todos os itens de um combo em 1 toque.
  - Todo item copiado ou aplicado a partir de um padrão gera novos `MealLogEntryEntity` com snapshot nutricional completo (alterações futuras em receitas/templates não modificam dias passados).
- **Hidratação diária (`Hoje` + `Histórico`):**
  - `WaterTrackerCard` em `Hoje`: exibe progresso `consumido / meta ml`, barra visual, atalhos **`+200 ml`**, **`+300 ml`**, **`+500 ml`**, botão **`+ Outro`** (entrada livre em ml) e botão **`Desfazer`** (remove o último `water_logs` inserido no dia selecionado).
  - Cálculo da meta automática: `((weightKg * 35.0) / 50.0).roundToInt() * 50`, com piso mínimo de `1500 ml`, podendo ser sobrescrita manualmente na aba `Perfil`.
  - Na aba `Histórico`, exibe média diária de água no período e contagem de dias em que a meta hídrica foi atingida.
- **Peso e `%` de gordura corporal (`Histórico` + `Perfil`):**
  - `BodyMetricsSection` na aba `Histórico` com janela de **7 / 30 / 90 dias**, gráfico de tendência de **peso (`kg`)**, série/marcadores opcionais para **`% gordura`**, variação acumulada no período e lista editável/excluível de registros diários.
  - Botão rápido **`+ Registrar peso / % gordura`** (reutilizável em `Histórico` e `Perfil`). Ao salvar para a data mais recente, atualiza `user_profile.weightKg`.
  - **Gatilho de recálculo:** se `useAutoGoal == true` e `abs(novoPeso - pesoAnteriorNoPerfil) >= 1.0`, exibe banner/diálogo opcional sugerindo recalcular a meta diária; ao confirmar, grava novo registro em `goal_history` a partir da data atual (mantendo dias passados comparados às metas históricas vigentes).
- **Filtros por proteína e cardápios prontos (`Receitas` + `Cardapios`):**
  - `ProteinFilterRow` em `Receitas` e na busca TACO: chips para `Todos`, `Bovina`, `Aves`, `Suína`, `Peixe`, `Frutos do mar`, `Ovos`, `Vegetal`, combináveis com filtro de refeição/categoria e favoritos.
  - Tela/aba `Cardapios`: lista os modelos de `builtin_meal_plans_pt_br.json` com resumo diário de kcal/macros, filtro por proteína principal e visualização expansível das 4 refeições. Ao tocar em **Aplicar no dia**, o usuário escolhe a data e, se já existirem lançamentos nela, escolhe entre **Somar ao dia** ou **Substituir refeições do dia** (com diálogo de confirmação).

---

### 5.4 Fluxos de IA e Câmera

- **Pipeline de imagem (`core/media/ImageCompressor`):**
  - Fotos via câmera nativa (`ActivityResultContracts.TakePicture` com `FileProvider`) ou galeria (`PickVisualMedia`).
  - Decodificação com `inSampleSize`, correção de orientação EXIF, redimensionamento proporcional para lado maior `≤ 1280 px` e compressão JPEG (~80%) em `cacheDir`, com limite final de segurança (`RemoteErrorKind.IMAGE_TOO_LARGE` se exceder teto configurado, ex.: `4 MB` em Base64).
  - Arquivo temporário deletado em bloco `finally` após o término da requisição ou cancelamento.
- **Suporte multimodal e novos contratos em `AiNutritionService` / `GeminiAiNutritionService`:**
  - Mantém endpoint `gemini-2.5-flash:generateContent` com `responseMimeType = "application/json"` e `x-goog-api-key`, adicionando suporte a `inlineData` (`mimeType = "image/jpeg"`, `data = base64`).
  - Novos métodos no contrato `AiNutritionService`:
    1. `analyzePlatePhoto(imageBytes: ByteArray, mealHint: MealType?): RemoteResult<AiPlateAnalysisResult>` — identifica itens visíveis no prato, peso estimado (`g`), medida caseira, macros totais do item e nível de confiança (`HIGH`, `MEDIUM`, `LOW`).
    2. `extractNutritionLabel(imageBytes: ByteArray): RemoteResult<AiNutritionLabelResult>` — extrai nome, marca, porção declarada e normaliza kcal, proteína, carboidratos, gordura e fibras **por `100 g/ml`**.
    3. `parseNaturalMealText(text: String): RemoteResult<List<AiParsedMealItem>>` — interpreta frases livres em `pt-BR` (ex.: *"2 ovos mexidos, 1 pão francês e café com leite sem açúcar"*). A voz é capturada via `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (sem enviar áudio ao Gemini), passa primeiro por um **parser local determinístico + `FoodMatcher`** (funciona offline para itens simples) e oferece botão/etapa de refinamento com Gemini quando online.
    4. `suggestForRemainingMacros(remaining: NutritionSummary, mealType: MealType, proteinPreference: String?): RemoteResult<List<AiMealSuggestion>>` — sugere `2–4` opções compatíveis com o saldo restante do dia (com opção de **Registrar no diário** ou **Salvar como receita**).
    5. `suggestRecipesFromFridge(ingredientsText: String, imageBytes: ByteArray?): RemoteResult<List<AiRecipeCandidate>>` — aceita lista digitada/falada e/ou foto da geladeira e retorna `AiRecipeCandidate` no mesmo esquema da busca Gemini já existente.
- **Código de barras (`Google Code Scanner` + `OpenFoodFactsClient`):**
  - Leitura via `GmsBarcodeScanning` (`play-services-code-scanner`) com fallback direto para **digitação manual do EAN** caso o aparelho não possua Google Play Services ou o usuário prefira digitar.
  - Fluxo de resolução:
    1. Busca local em `food_items` pelo `barcode` (instantâneo e offline).
    2. Se ausente e online: `GET https://world.openfoodfacts.org/api/v2/product/{ean}.json` (com `User-Agent` identificando o app e timeout de 10 s), extraindo `product_name` (preferência `pt`), `brands`, `serving_size` e `nutriments` por `100 g` (`energy-kcal_100g`, `proteins_100g`, `carbohydrates_100g`, `fat_100g`, `fiber_100g`).
    3. Se `status == 0`, rede indisponível ou macros essenciais faltantes: retorna `NOT_FOUND` / aviso claro com botão direto para **Fotografar rótulo com Gemini** ou **Cadastrar manualmente**.
  - Ao confirmar na revisão, o produto é salvo em `food_items` com `isCustom = true` e `barcode` preenchido (ficando disponível offline nas próximas bipagens).
- **Hub de Revisão Inteligente (`RegistroInteligente`):**
  - Foto do prato, frase digitada e entrada por voz convergem para a mesma UI de revisão: selo visual de origem (*TACO local* vs. *Estimado por IA* + confiança), edição inline de gramas/medida caseira, botão para substituir qualquer item por um alimento exato da TACO e escolha da refeição/data antes de confirmar o lançamento no diário.

---

### 5.5 Navegação, Modularização de UI, Tratamento de Erros e Testes

#### Navegação (`Screen.kt` e `AbacatudoNavHost.kt`)
- Mantém as **4 abas principais** na barra inferior (`Hoje`, `Receitas`, `Histórico`, `Perfil`).
- Adiciona **5 rotas tipadas `@Serializable`** sem exibir barra inferior nas telas secundárias:
  - `Screen.RegistroInteligente(date: String, mealType: MealType, initialMode: SmartEntryMode)` — abas internas `Foto do prato` e `Texto / Voz` + tela de revisão.
  - `Screen.ScannerProduto(returnToDate: String? = null, returnToMealType: MealType? = null)` — leitura EAN, digitação manual e foto de rótulo com revisão de alimento (`100 g`) e opção de salvar e já registrar.
  - `Screen.SugestoesSaldo(date: String, mealType: MealType)` — acionada pelo botão **"O que posso comer?"** no card de resumo em `Hoje`.
  - `Screen.Geladeira` — acionada na aba `Receitas` (texto/voz + foto opcional), reutilizando o preview/salvamento de `AiRecipeCandidate`.
  - `Screen.Cardapios(targetDate: String? = null)` — acionada em `Receitas` e por atalho em `Hoje`.
- **Pontos de entrada na `Hoje` e `MealQuickPickerSheet`:** barra de ações rápidas compacta (*Foto do prato · Voz/Texto · Código de barras*) evitando sobrecarga visual.

#### Modularização de UI
- Para manter a manutenibilidade e evitar expandir ainda mais os arquivos maiores da `v1.0` (`ReceitasScreen.kt`, `ImportarReceitaScreen.kt`, `DetalheReceitaScreen.kt`, `HojeScreen.kt`), os novos blocos entram em pacotes e arquivos dedicados:
  - `ui/components/WaterTrackerCard.kt`
  - `ui/components/BodyMetricsSection.kt`
  - `ui/components/ProteinFilterRow.kt`
  - `ui/screens/hoje/MealCopyDialogs.kt`
  - `ui/screens/inteligente/` (`RegistroInteligenteScreen` + `ViewModel`)
  - `ui/screens/scanner/` (`ScannerProdutoScreen` + `ViewModel`)
  - `ui/screens/saldo/` (`SugestoesSaldoScreen` + `ViewModel`)
  - `ui/screens/geladeira/` (`GeladeiraScreen` + `ViewModel`)
  - `ui/screens/cardapios/` (`CardapiosScreen` + `ViewModel`)

#### Tratamento de erros e casos de borda
- `RemoteErrorKind` passa a incluir `NOT_FOUND`, `IMAGE_TOO_LARGE` e `INVALID_IMAGE`.
- `RecipeWebScraper.kt`: alinhar validação de URL ao `usesCleartextTraffic="false"` do manifest (converter `http://` para tentativa `https://` ou orientar claramente quando o site exigir HTTP sem TLS).
- Permissões negadas (`CAMERA`, `RECORD_AUDIO` quando aplicável), atividade de voz ausente ou Play Services indisponível: nunca travam; exibem feedback curto em `pt-BR` e direcionam para o fallback imediato (galeria, campo de texto ou digitação manual do EAN).
- Dados parciais preenchidos pelo usuário na tela são sempre preservados quando ocorre falha de rede, timeout ou erro HTTP (`401`/`403`/`429`).

#### Estratégia de testes e verificação
- **Migração e banco:** teste unitário/JVM ou Robolectric/AndroidX Room `MigrationTest` (`v1 → v2`) validando que perfis, histórico de metas, alimentos customizados, receitas, ingredientes e lançamentos do diário da `v1.0` permanecem íntegros após o upgrade.
- **Seed e ativos JSON:** ampliação de `AssetsValidationTest` validando `taco_foods_pt_br.json`, `builtin_recipes_pt_br.json` e `builtin_meal_plans_pt_br.json` (referências válidas, ausência de duplicatas por nome normalizado, `kcal/macros >= 0`, `category` e `proteinType` consistentes) + testes de idempotência do seed incremental `v1 → v2`.
- **Domínio e segurança:** testes unitários para cálculo de meta hídrica, regra de sugestão de recálculo por peso (`≥ 1,0 kg`), parser local de frase natural e `ApiKeyCipher` (com abstração testável na JVM + verificação da migração da chave legada).
- **Rede (`MockWebServer`):** cobertura para os novos métodos multimodais/texto de `GeminiAiNutritionService` (sucesso, código `401`/`429`, JSON inválido, imagem grande) e `OpenFoodFactsClient` (produto encontrado completo, produto incompleto, `status = 0` → `NOT_FOUND`, timeout/offline).
- **ViewModels:** testes unitários cobrindo `HojeViewModel` (água, desfazer, cópia de refeição, padrões), `HistoricoViewModel` (peso, `%` gordura, recálculo de meta), `RegistroInteligenteViewModel`, `ScannerProdutoViewModel`, `SugestoesSaldoViewModel`, `GeladeiraViewModel` e `CardapiosViewModel`.
- **Gate de build:** `.\gradlew.bat testDebugUnitTest`, `.\gradlew.bat assembleDebug` e `.\gradlew.bat assembleRelease` (validando também o `proguard-rules.pro`).

---

## 6. Riscos Conhecidos e Mitigações

| Risco | Impacto | Mitigação |
| :--- | :--- | :--- |
| Falha em `Migration(1, 2)` em aparelhos com a `v1.0` instalada | Perda de dados ou crash na abertura | `Migration(1, 2)` explícita (nunca `fallbackToDestructiveMigration`), schemas versionados em `app/schemas/` e teste automatizado com fixture `v1` |
| Aparelho sem Google Play Services atualizado para `GmsBarcodeScanning` | Scanner de código de barras indisponível | Fallback direto para campo de digitação manual do EAN e foto do rótulo via Gemini |
| Produto brasileiro ausente ou com tabela incompleta no Open Food Facts | Não retorna macros ao bipar EAN | Validação estrita de campos obrigatórios; caso faltem, oferece 1 toque para fotografar o rótulo com Gemini |
| Alucinação de gramatura/macros pelo Gemini em foto de prato | Registro nutricional impreciso | Exibir nível de confiança, selo *"Estimado por IA"*, edição livre e substituição rápida por alimento TACO antes de gravar |
| Estouro de cota gratuita da API Gemini (HTTP `429`) ou JSON truncado | Falha na ação online | Chamadas apenas sob demanda, imagens comprimidas (`≤ 1280 px`), tratamento amigável preservando inputs e cache local quando aplicável |
| Restauração de Keystore após troca de aparelho / Auto Backup | Falha ao decifrar chave antiga restaurada | Excluir `abacatudo_settings.preferences_pb` de `backup_rules.xml` e `data_extraction_rules.xml`; tratar `AEADBadTagException` limpando o valor corrompido com aviso amigável |
| Inconsistência nos novos JSONs ampliados (nomes de ingredientes não casando com a TACO) | Receitas/cardápios com macros zerados | Validação automatizada no `AssetsValidationTest` garantindo 100% de match exato/normalizado |

---

## 7. Rastreabilidade de Skills

- `skill-router`: consultada para orquestração inicial da análise.
- `android-cli`: utilizada para instalar `platforms/android-37.2` e `build-tools/37.0.0` em `E:\Android\Sdk`.
- `brainstorming`: conduzida até o Understanding Lock, exploração de alternativas, detalhamento incremental e geração desta especificação com Decision Log completo.
- *Observação:* a revisão complementar citada na skill (`multi-agent-brainstorming`) não foi executada porque essa skill não está instalada neste ambiente.
