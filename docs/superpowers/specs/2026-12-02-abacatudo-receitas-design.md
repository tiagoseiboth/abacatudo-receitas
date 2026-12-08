# Documento de Design — Abacatudo Receitas (v1)

> **Data:** 2026-12-02  
> **Tamanho do projeto:** Projeto completo (aplicativo Android nativo criado do zero).  
> **Nome do aplicativo:** **Abacatudo Receitas**.

---

## 1. Resumo & Intenção ("Por quê")

O **Abacatudo Receitas** é um aplicativo Android nativo em português (`pt-BR`) criado para apoiar o **emagrecimento** e a construção de uma **rotina alimentar mais saudável** no dia a dia.

O controle nutricional tem como unidade central as **receitas** preparadas ou consumidas a cada refeição — permitindo ver exatamente quantas calorias e macronutrientes (proteínas, carboidratos, gorduras e fibras) existem na receita inteira e em cada porção —, mas **também permite lançar alimentos avulsos** direto da base TACO/customizada nas refeições do dia (por exemplo, uma banana no lanche ou dois ovos cozidos no café da manhã, sem precisar criar uma receita de 1 ingrediente).

O diferencial central na v1 é unir:
1. **Funcionamento híbrido offline-first:** base brasileira de alimentos (tabela TACO) e catálogo inicial salvos no aparelho para cadastrar, calcular e registrar refeições mesmo sem internet.
2. **Inteligência com Gemini quando online:** busca detalhada de receitas, refinamento inteligente na importação de links/textos e um assistente de **dicas e combinações saudáveis** para tornar qualquer prato mais leve e equilibrado.
3. **Experiência limpa e 100% gratuita:** zero anúncios, zero assinaturas e zero recursos bloqueados por pagamento.

---

## 2. Objetivos, Não-Objetivos e Anti-Objetivos

### Objetivos (v1)
- **Diário diário por refeição (receitas + alimentos avulsos):** exibir consumo do dia vs. meta em **Café da Manhã, Almoço, Jantar e Lanches**, permitindo registrar tanto receitas (por porção) quanto alimentos avulsos da base TACO/customizada (em gramas ou medidas caseiras), com barras/indicadores de calorias (kcal), proteínas (g), carboidratos (g) e gorduras (g).
- **Três caminhos de entrada de receitas:**
  1. **Cadastro manual** com seleção de ingredientes da base TACO local (em gramas ou medidas caseiras) e criação de alimentos customizados.
  2. **Importação por link (URL) ou texto colado**, com parser local (funciona offline para texto) e refinamento opcional via Gemini (quando online), sempre passando por tela de revisão antes de salvar.
  3. **Busca híbrida:** filtro instantâneo offline nas receitas salvas + catálogo inicial embutido, e busca online detalhada via **API do Gemini**.
- **Rendimento e fração de porções:** toda receita possui rendimento em porções; ao registrar no diário, o usuário escolhe quantas porções consumiu (ex.: `0.5`, `1.0`, `1.5`, `2.0` ou valor customizado).
- **Metas automáticas pelo perfil + edição livre:** cálculo automático da meta diária de calorias e macros a partir dos dados corporais, nível de atividade e ritmo de emagrecimento, permitindo ajuste manual a qualquer momento.
- **Dicas e combinações saudáveis com Gemini (indispensável na v1):** na tela de detalhe de qualquer receita, quando houver internet disponível, o usuário pode acionar o Gemini para analisar o prato e gerar sugestões práticas de substituições para deixá-lo mais saudável/menos calórico e combinações equilibradas para acompanhar — salvando o resultado em cache local na receita para consulta offline posterior.
- **Histórico de consumo:** visualização dos últimos dias (7 e 30 dias) comparando calorias e macros consumidos com a meta diária, permitindo tocar em qualquer dia anterior para inspecionar as refeições registradas.
- **Resiliência offline total:** nenhum fluxo principal trava ou falha quando não há internet ou quando a chave da API do Gemini não está configurada.

### Não-Objetivos (fora da v1)
- Login, criação de conta ou sincronização em nuvem entre dispositivos.
- Servidor intermediário próprio (backend proxy).
- Leitor de código de barras ou reconhecimento de pratos por foto/câmera.
- Integração com Health Connect, Google Fit ou relógios/smartwatches.
- Rede social, feed público ou exportação de receitas/relatórios em PDF/arquivo.

### Anti-Objetivos
- Qualquer forma de paywall, assinatura, plano "Pro" ou recurso travado por pagamento.
- Qualquer tipo de propaganda ou banner de anúncio.
- Depender de internet para abrir o diário, cadastrar receita manual ou calcular macros de ingredientes comuns.
- Catálogo apenas em inglês ou obrigar o usuário a fazer contas nutricionais fora do aplicativo.

---

## 3. Restrições Técnicas e de Ambiente

- **Plataforma:** Android nativo em **Kotlin + Jetpack Compose + Material 3** *(decisão proposta pelo agente)*.
- **Persistência local:** **Room (SQLite)** para receitas, alimentos, ingredientes e diário; **Jetpack DataStore (Preferences)** para preferências e chave da API do Gemini *(decisão proposta pelo agente)*.
- **Ambiente de build já instalado na máquina:**
  - Android CLI `1.1.16919734`
  - Eclipse Temurin JDK `21.0.13.1+2-LTS`
  - Gradle `9.9.3`
  - Android SDK Platform `37.2` e Build-Tools `37.0.0`
- **Compatibilidade SDK:** `minSdk = 26` (Android 8.0) *(decisão proposta pelo agente)*; `compileSdk` e `targetSdk` alinhados ao AGP estável e ao SDK instalado (`36`/`37`).
- **Comunicação com IA:** chamadas HTTPS diretas do aplicativo para a Gemini REST API (`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent`) usando saída JSON estruturada (`responseMimeType: "application/json"`).
- **Chave da API do Gemini:**
  - Configurável pelo próprio usuário na tela de **Perfil / Configurações** (armazenada localmente no DataStore via `EncryptedSharedPreferences` ou armazenamento privado do app — *detalhe de implementação ao construtor*, nunca enviada para terceiros).
  - Fallback opcional em desenvolvimento via `local.properties` (`GEMINI_API_KEY=...`, fora do Git via `.gitignore`, exposto como `BuildConfig` apenas se presente no build local) *(decisão proposta pelo agente)*.
  - Se não houver chave configurada, todos os recursos offline continuam funcionando; ações online de IA exibem aviso amigável orientando onde inserir uma chave gratuita do Google AI Studio na tela de Perfil.
- **Idioma:** 100% em português brasileiro (`pt-BR`) — interface, catálogo TACO inicial, receitas embutidas e prompts/respostas do Gemini.

---

## 4. Abordagens Consideradas

### Abordagem 1 — App Nativo Offline-First com Gemini direto no aparelho *(Escolhida)*
- **Como funciona:** Toda a persistência e cálculo nutricional rodam localmente (Room + JSON TACO embutido). Importação de links faz download HTML direto no aparelho, extrai `JSON-LD` ou texto legível e combina parser local com refinamento opcional do Gemini. Busca detalhada e dicas saudáveis chamam a API REST do Gemini diretamente por meio de uma interface de serviço isolada (`AiNutritionService`).
- **Trocas (trade-offs):** Zero custo operacional de servidor, zero login, funcionamento rápido em qualquer celular/emulador e facilidade para evoluir. Se no futuro o usuário decidir publicar na Play Store para o público geral sem exigir chave própria de cada pessoa, bastará implementar `AiNutritionService` apontando para um backend proxy.

### Abordagem 2 — App Nativo Offline-First + Backend Proxy na nuvem *(Descartada)*
- **Motivo do descarte:** Exigiria criar, hospedar e manter infraestrutura em nuvem (Cloud Run/Firebase), gerenciar autenticação/rate-limit de servidor e custos recorrentes antes mesmo de validar a v1 no uso diário.

### Abordagem 3 — IA Híbrida com Gemini Nano no aparelho + Nuvem *(Descartada)*
- **Motivo do descarte:** O Gemini Nano on-device só está disponível em poucos modelos físicos recentes e não roda em emuladores padrão, adicionando complexidade e fallback extra sem atender à maioria dos aparelhos.

---

## 5. Decisões de Produto, Fluxos e Arquitetura

### 5.1 Onboarding, Perfil Corporal e Cálculo de Metas

No primeiro acesso, o app exibe um onboarding rápido (que pode ser pulado com uma meta padrão de 2000 kcal e editado depois a qualquer momento na aba **Perfil**):

- **Entradas do perfil:**
  - Sexo biológico (`Masculino` / `Feminino`)
  - Idade (anos)
  - Altura (cm)
  - Peso atual (kg)
  - Nível de atividade física *(decisão proposta pelo agente)*:
    - Sedentário (`1.20`)
    - Levemente ativo (`1.375`)
    - Moderadamente ativo (`1.55`)
    - Muito ativo (`1.725`)
  - Ritmo de objetivo *(decisão proposta pelo agente)*:
    - Manter peso (`0 kcal`)
    - Emagrecimento leve (`-250 kcal/dia`)
    - Emagrecimento moderado (`-500 kcal/dia`)
    - Emagrecimento intenso (`-750 kcal/dia`)

- **Fórmula de cálculo *(decisão proposta pelo agente)*:**
  - Taxa Metabólica Basal (Mifflin-St Jeor):
    - Masculino: `TMB = 10 × peso(kg) + 6,25 × altura(cm) − 5 × idade + 5`
    - Feminino: `TMB = 10 × peso(kg) + 6,25 × altura(cm) − 5 × idade − 161`
  - Gasto energético total: `GET = TMB × fator_atividade`
  - Meta calórica diária: `max(piso_seguro, GET − deficit)`, onde `piso_seguro = 1200 kcal` (feminino) ou `1500 kcal` (masculino), exibindo aviso informativo caso o déficit sugerido atinja o piso.
- **Distribuição padrão de macronutrientes para emagrecimento *(decisão proposta pelo agente)*:**
  - **30% Proteínas** (`(meta_kcal × 0,30) / 4` g)
  - **40% Carboidratos** (`(meta_kcal × 0,40) / 4` g)
  - **30% Gorduras** (`(meta_kcal × 0,30) / 9` g)
- **Edição livre:** Na tela de **Perfil**, o usuário pode alternar entre **"Calcular automaticamente"** e **"Editar metas manualmente"** (alterando kcal e gramas de proteína, carboidrato e gordura livremente; ao editar macros manualmente, o app opcionalmente recalcula as kcal totais ou mantém a meta de kcal informada, deixando claro na UI).

---

### 5.2 Mapa de Telas e Esboços em Texto

Navegação inferior (*Bottom Navigation Bar*) com 4 abas principais + telas de fluxo secundário:

#### Aba 1: Hoje (Diário)
```text
+------------------------------------------+
| <   Hoje, 02 Dez   >      [Offline/Online]|
+------------------------------------------+
|  Calorias: 1.180 / 1.750 kcal   (rest. 570)|
|  [=================-----------]  67%     |
|  Prot: 88/131g   Carb: 112/175g  Gord: 42/58g |
+------------------------------------------+
|  Café da Manhã  (340 kcal)          [+]  |
|   - Omelete de Aveia (1 porção)  340 kcal|
+------------------------------------------+
|  Almoço  (620 kcal)                 [+]  |
|   - Frango Grelhado c/ Legumes (1,5p) 620|
+------------------------------------------+
|  Jantar  (0 kcal)                   [+]  |
|   Toque em + para registrar uma receita  |
+------------------------------------------+
|  Lanches (318 kcal)                 [+]  |
|   - Vitamina de Banana (1 porção) 220kcal|
|   - Banana prata (1 unid. / 86g)   98kcal|
+------------------------------------------+
```
- Tocar em **`+`** em qualquer refeição abre um seletor rápido com **duas abas (`Receitas` e `Alimentos`)**:
  - Na aba **Receitas**: favoritas, recentes, busca local ou criar na hora (informa quantas porções consumiu).
  - Na aba **Alimentos**: busca na base TACO + alimentos customizados, ou cadastrar um alimento na hora (informa peso em `g`/`ml` ou medida caseira).
- Tocar em um item já registrado abre a edição correspondente: para **receitas**, permite ajustar a quantidade de porções (ex.: `0.5` → `1.0`), abrir o detalhe da receita ou remover o registro; para **alimentos avulsos**, permite ajustar o peso/medida caseira ou remover o registro.

#### Aba 2: Receitas
```text
+------------------------------------------+
|  [ Buscar receita ou prato...     ] [IA] |
|  (Todas) (Favoritas) (Minhas) (Catálogo) |
+------------------------------------------+
|  Frango Grelhado com Legumes         [*] |
|  413 kcal/porção • Rende 2 porções       |
|  P: 42g | C: 28g | G: 12g                |
+------------------------------------------+
|  Panqueca de Banana e Aveia              |
|  245 kcal/porção • Rende 1 porção        |
|  P: 14g | C: 34g | G: 6g                 |
+------------------------------------------+
|                      [ + Nova Receita ]  |
+------------------------------------------+
```
- O botão **`[IA]`** (ou ação `"Buscar com Gemini"` quando o filtro local tem poucos resultados ou quando o usuário quer explorar) consulta a API do Gemini com a consulta digitada.
- O botão **`+ Nova Receita`** oferece duas opções claras: **Digitar manualmente** ou **Importar por link / texto**.

#### Tela de Detalhe da Receita
```text
+------------------------------------------+
| <-  Frango Grelhado com Legumes   [*][⋮] |
+------------------------------------------+
|  [ Por Porção ]  |  Receita Inteira      |
|  413 kcal • P: 42g | C: 28g | G: 12g     |
|  Rendimento: 2 porções                   |
+------------------------------------------+
|  [   Registrar em uma Refeição   ]       |
+------------------------------------------+
|  Ingredientes (por receita / porção)     |
|  - Peito de frango: 300g (495 kcal...)   |
|  - Batata doce: 200g (154 kcal...)       |
|  Modo de Preparo                         |
|  1. Tempere o frango...                  |
|                                          |
|      +---------------------------------+ |
|      | Dicas Saudáveis • Gemini        | |
|      | • Mais leve: troque azeite por  | |
|      |   spray ou caldo (-85 kcal)     | |
|      | • Combinação: salada + 70g de   | |
|      |   arroz integral                | |
|      | [Atualizar]                 [x] | |
|      +----------------------------- \/-+ |
|                             ( Abacate )  |
+------------------------------------------+
```
- Menu `[⋮]`: Editar receita, Duplicar, Excluir (para receitas do usuário; receitas do catálogo podem ser duplicadas/editadas como nova cópia).
- **Abacate Flutuante (canto inferior direito):** fica visível como mascote flutuante na tela de detalhe; ao tocar nele, abre ou recolhe o **balão de fala** com as dicas e combinações saudáveis do Gemini sem atrapalhar a leitura dos ingredientes.

#### Aba 3: Histórico
```text
+------------------------------------------+
|  Histórico     [ 7 dias ]  [ 30 dias ]   |
+------------------------------------------+
|  Média diária: 1.690 kcal (Meta: 1.750)  |
|  Média macros: P 124g | C 168g | G 54g   |
+------------------------------------------+
|  [ Gráfico de barras: kcal x meta ]      |
|  Seg  Ter  Qua  Qui  Sex  Sáb  Dom       |
+------------------------------------------+
|  02/12 (Hoje)     1.180 / 1.750 kcal  >  |
|  01/12            1.710 / 1.750 kcal  >  |
|  30/11            1.820 / 1.750 kcal  >  |
+------------------------------------------+
```
- Tocar em qualquer dia abre o diário daquela data na aba **Hoje** (ou visão detalhada do dia).
- Cada dia passado é comparado com a **meta que estava vigente naquela data** (mantida por histórico leve de alterações de meta, para que mudanças futuras no perfil não distorçam dias anteriores) *(decisão proposta pelo agente)*.

#### Aba 4: Perfil
```text
+------------------------------------------+
|  Seu Perfil & Metas                      |
+------------------------------------------+
|  Dados: 78 kg • 1,72 m • Moderado (-500) |
|  Meta Calculada: 1.750 kcal              |
|  P: 131g | C: 175g | G: 58g              |
|  [ Recalcular ]   [ Editar Manualmente ] |
+------------------------------------------+
|  Assistente Gemini (Online)              |
|  Chave API: [ •••••••••••••••• ] [Testar]|
|  Status: Configurada e pronta            |
+------------------------------------------+
|  Dados Locais                            |
|  42 alimentos TACO • 25 receitas salvas  |
|  [ + Cadastrar Alimento Customizado ]    |
+------------------------------------------+
```

---

### 5.3 Os 3 Fluxos de Entrada de Receitas

#### Fluxo A — Cadastro Manual
1. Usuário informa **nome da receita**, **rendimento em porções** (padrão `1`) e, opcionalmente, **modo de preparo**.
2. Adiciona ingredientes buscando pelo nome na base local (TACO + alimentos customizados do usuário):
   - Escolhe a unidade: **gramas (`g`) / mililitros (`ml`)** ou **medida caseira brasileira** (ex.: `colher de sopa`, `colher de chá`, `xícara`, `unidade média`) convertida automaticamente para gramas pelo fator cadastrado no alimento *(decisão proposta pelo agente: sempre armazenar também o equivalente em gramas para cálculo uniforme)*.
   - Se o alimento não existir na base local, o usuário pode criá-lo na hora via modal rápido (**Alimento Customizado**: nome, porção base em `g` ou `100g`, kcal, proteína, carboidrato, gordura e fibra) — ficando salvo no Room para futuras receitas.
3. Os totais da receita e os valores **por porção** são recalculados em tempo real a cada ingrediente adicionado/alterado.

#### Fluxo B — Importação por Link (URL) ou Texto Colado
1. O usuário escolhe entre colar um **link (`https://...`)** ou **texto livre da receita** (título, lista de ingredientes, preparo).
2. **Se for Link (requer internet):**
   - O app faz requisição HTTP GET (via OkHttp, com User-Agent padrão de navegador mobile e timeout de 15s).
   - Extrai primeiro blocos estruturados `application/ld+json` (`@type: "Recipe"` — padrão da maioria dos sites de receita brasileiros).
   - Se não houver JSON-LD, extrai o conteúdo textual principal do HTML removendo menus/scripts/tags.
   - Se o site bloquear leitura direta (ex.: HTTP 403, anti-bot ou SPA vazio), o app exibe instrução clara para o usuário copiar e colar o texto da receita direto na aba **Texto Colado** (sem travar).
3. **Extração e Casamento Nutricional (Híbrido):**
   - **Etapa local (funciona até offline para texto colado):** parser de linhas separa quantidade, unidade caseira/gramas e nome do ingrediente, normaliza acentos/sinônimos e busca correspondência na tabela TACO local.
   - **Refinamento com Gemini (quando online e com chave configurada):** interpreta linhas ambíguas (ex.: *"1 lata de milho escorrida"*, *"2 filés médios"*), converte para gramas estimadas e fornece valores nutricionais estimados para ingredientes que não estejam na base TACO local.
4. **Tela de Revisão Obrigatória antes de Salvar:**
   - Exibe cada ingrediente com status visual claro: **Encontrado na base TACO**, **Estimado pelo Gemini** ou **Não identificado (precisa ajuste)**.
   - Usuário ajusta quantidades, troca qualquer ingrediente ou adiciona itens antes de confirmar o salvamento.

#### Fluxo C — Busca Híbrida (Local + Gemini)
1. **Busca Local (Instantânea, 100% Offline e Online):**
   - Pesquisa por nome e ingredientes nas receitas criadas/importadas pelo usuário e no catálogo inicial embutido (~25 receitas brasileiras saudáveis).
   - Permite filtrar por **Todas**, **Favoritas**, **Minhas Receitas** e **Catálogo**.
2. **Busca Detalhada com Gemini (Online):**
   - Usuário digita uma busca em linguagem natural (ex.: *"jantar leve com atum até 400 kcal"*, *"panqueca proteica sem açúcar"*, *"receita com abobrinha e frango"*).
   - A API do Gemini retorna de 1 a 3 receitas estruturadas em JSON (nome, rendimento em porções, lista de ingredientes com pesos em gramas e macros por ingrediente, modo de preparo e totais estimados).
   - O usuário visualiza o preview da receita retornada com selo *"Valores estimados por IA — revise antes de salvar"*, pode ajustar ingredientes/porções e escolher **Salvar na biblioteca** ou **Registrar direto na refeição** (quando registrada direto sem salvar na biblioteca, ela ainda é gravada internamente como receita oculta da lista principal — `isInLibrary = false` — para que tocar nela na aba **Hoje** permita ver ingredientes, preparo e gerar dicas no Gemini sem poluir a biblioteca) *(decisão proposta pelo agente)*.

---

### 5.4 Recurso Indispensável v1: Dicas e Combinações Saudáveis (Abacate Flutuante + Gemini)

Disponível na tela de **Detalhe da Receita** por meio do **Abacate Flutuante** com **Balão de Fala**:
- **Mascote flutuante e acionamento:** o personagem abacate fica ancorado no canto inferior direito da tela (com animação leve de flutuação e selo discreto indicando quando já há dicas salvas ou quando está online). Ao tocar no abacate, abre-se um **balão de fala** apontando para o mascote *(geração sob demanda ao tocar em `Gerar Dicas com Gemini` para preservar a cota gratuita da API — decisão proposta pelo agente)*.
- **Estados do balão de fala:**
  1. **Sem dicas salvas (online):** saudação curta do abacate + botão **`Gerar Dicas com Gemini`**.
  2. **Carregando:** indicador discreto *"Analisando sua receita..."* dentro do próprio balão.
  3. **Dicas prontas / em cache (online ou offline):** exibe `resumoEquilibrio`, `sugestoesMaisSaudavel` e `combinacoesSaudaveis`, data/hora do cache, botão **`Atualizar`** (quando online) e botão **`×`** (ou toque fora) para recolher o balão de volta para apenas o abacate.
  4. **Offline sem cache ou sem chave API:** aviso amigável dentro do balão explicando que as dicas serão geradas quando houver internet (ou orientando como inserir a chave gratuita na aba **Perfil**).
- **Ergonomia na rolagem *(decisão proposta pelo agente)*:** a lista de ingredientes e o modo de preparo recebem espaçamento inferior extra (`bottom padding`) para que o abacate flutuante nunca cubra o último item ao rolar até o fim da tela, nem sobreponha o botão principal `Registrar em uma Refeição`.
- **Contexto enviado ao Gemini:** nome da receita, rendimento, ingredientes com quantidades, calorias e macros por porção, e a **meta diária atual do usuário** (calorias e macros restantes/alvo do perfil) para que a recomendação faça sentido para o objetivo de emagrecimento.
- **Formato estruturado retornado pelo Gemini (JSON):**
  1. **`sugestoesMaisSaudavel` (2 a 4 itens):** substituições ou ajustes práticos na própria receita — ex.: *"Trocar creme de leite tradicional por iogurte natural desnatado (-140 kcal por porção)"*, informando o impacto aproximado em calorias/macros.
  2. **`combinacoesSaudaveis` (2 a 3 itens):** acompanhamentos ou combinações equilibradas para montar uma refeição completa — ex.: *"Acompanhar com salada de folhas + 80g de arroz integral para somar fibras e saciedade"*.
  3. **`resumoEquilibrio`:** leitura rápida de 1–2 frases avaliando se o prato está mais rico em carboidrato, gordura ou proteína.
- **Cache Offline:** assim que gerado, o JSON das dicas e o timestamp são salvos na coluna da receita no Room (`cachedTipsJson`, `cachedTipsUpdatedAt`), permitindo consultar as dicas offline a qualquer momento no balão de fala e atualizar quando quiser.

---

### 5.5 Modelo de Dados Local (Room) e Base TACO

#### Arquivos Embutidos (`src/main/assets/`)
- `taco_foods_pt_br.json`: catálogo inicial com **~200 a 300 alimentos brasileiros cotidianos** (baseado nos dados públicos da Tabela TACO/UNICAMP), contendo por 100g: `kcal`, `proteinG`, `carbsG`, `fatG`, `fiberG`, categoria e medidas caseiras comuns em gramas (ex.: 1 colher de sopa de arroz cozido = 25g; 1 ovo médio = 50g).
- `builtin_recipes_pt_br.json`: **~20 a 30 receitas brasileiras saudáveis** prontas para uso imediato já na primeira abertura (café da manhã, almoço, jantar e lanches).

> Na inicialização do banco Room (`RoomDatabase.Callback` ou seed versionado idempotente), os alimentos TACO e as receitas do catálogo são carregados de forma assíncrona sem travar a UI.

#### Entidades Principais (Room)
1. **`UserProfileEntity`** (linha única): `sex`, `age`, `heightCm`, `weightKg`, `activityLevel`, `goalPace`, `useAutoGoal`, `calorieGoal`, `proteinGoalG`, `carbsGoalG`, `fatGoalG`, `onboardingCompleted`.
2. **`GoalHistoryEntity`**: `effectiveDate` (`YYYY-MM-DD`, PK), `calorieGoal`, `proteinGoalG`, `carbsGoalG`, `fatGoalG` — registra cada alteração de meta do perfil para que **Hoje** (em datas passadas) e **Histórico** comparem cada dia com a meta que estava ativa naquela data *(decisão proposta pelo agente)*.
3. **`FoodItemEntity`**: `id`, `name`, `normalizedName` (sem acentos, minúsculo, para busca rápida), `kcalPer100g`, `proteinPer100g`, `carbsPer100g`, `fatPer100g`, `fiberPer100g`, `householdMeasuresJson` (lista nome → gramas), `isCustom`, `createdAt`.
4. **`RecipeEntity`**: `id`, `title`, `normalizedTitle`, `servingsYield`, `prepInstructions`, `source` (`MANUAL`, `IMPORTED_URL`, `IMPORTED_TEXT`, `GEMINI_SEARCH`, `BUILTIN`), `sourceUrl`, `isInLibrary` (booleano; `false` para receitas do Gemini registradas direto sem salvar na biblioteca), `isFavorite`, `cachedTipsJson`, `cachedTipsUpdatedAt`, `createdAt`, `updatedAt`.
5. **`RecipeIngredientEntity`**: `id`, `recipeId` (FK cascade), `foodItemId` (FK nullable, `SET_NULL`), `displayName`, `amountInGrams`, `displayUnit`, `displayQuantity`, `kcalTotal`, `proteinTotalG`, `carbsTotalG`, `fatTotalG`, `fiberTotalG`, `resolutionStatus` (`MATCHED_TACO`, `CUSTOM_FOOD`, `GEMINI_ESTIMATED`, `UNRESOLVED`).  
   *(Guardar o snapshot nutricional no ingrediente evita que a edição futura de um alimento altere receitas antigas inesperadamente — decisão proposta pelo agente).*
6. **`MealLogEntryEntity`**: `id`, `date` (`YYYY-MM-DD`), `mealType` (`BREAKFAST`, `LUNCH`, `DINNER`, `SNACKS`), `entryType` (`RECIPE`, `FOOD`), `recipeId` (nullable, usado quando `entryType == RECIPE`), `foodItemId` (nullable, usado quando `entryType == FOOD`), `titleSnapshot` (nome da receita ou alimento no momento do registro), `servingsConsumed` (nullable, usado para receitas), `amountInGrams` (nullable, usado para alimentos avulsos), `displayUnit` (nullable, ex.: `"unid."`, `"g"`), `displayQuantity` (nullable), `kcalConsumed`, `proteinConsumedG`, `carbsConsumedG`, `fatConsumedG`, `fiberConsumedG`, `loggedAt`.  
   *(Guardar snapshot dos valores no momento do registro preserva o histórico passado intacto mesmo se a receita ou o alimento for editado ou excluído depois — decisão proposta pelo agente).*

---

### 5.6 Identidade Visual — Tema Abacate (Fresco & Orgânico)

Baseado na direção **Opção A (Fresco & Orgânico)**, com identidade visual construída em torno da paleta verde-claro do abacate e dos elementos do mascote:

- **Assets de referência salvos no projeto (`docs/superpowers/specs/assets/`):**
  - `assets/icone-abacate.jpg` — referência para o ícone do aplicativo (`ic_launcher`) em formato arredondado com o abacate e a fita métrica.
  - `assets/mascote-abacate.jpg` — referência para o personagem mascote usado no **Abacate Flutuante** das dicas Gemini, na tela de boas-vindas (onboarding) e em estados vazios amigáveis.
- **Paleta Material 3 — Modo Claro (padrão):**
  - Fundo da tela (`background` / `surface`): verde-creme bem claro (`#F5FBE9`, inspirado na polpa suave e no fundo das ilustrações)
  - Cartões elevados (`surfaceContainerLowest` / `card`): branco puro (`#FFFFFF`) com borda verde-claro suave (`#DCEBC7`)
  - Cor primária (`primary`): verde abacate vivo (`#568F2D`) e variante escura (`#3A661C`), com texto sobre primária em branco (`#FFFFFF`)
  - Container primário (`primaryContainer`): verde polpa de abacate (`#DFF2B8`) com texto escuro legível (`#1C2E14`)
  - Texto principal (`onSurface`): verde-musgo bem escuro (`#1C2E14`) e texto secundário (`onSurfaceVariant`): `#4B6440`
  - Acentos inspirados no mascote *(para gráficos e chips de macros)*:
    - Proteínas: verde-folha profundo (`#2B8A6E`)
    - Carboidratos: dourado fita métrica (`#E5A91A`)
    - Gorduras: coral faixa esportiva (`#DF4E42`)
    - Acentos secundários / detalhes quentes: marrom caroço (`#8C4B1E`)
- **Paleta Material 3 — Modo Escuro (suporte completo):**
  - Fundo (`background`): verde-casca escuro (`#121A10`), cartões elevados (`#1A2617`), borda (`#2A3C24`)
  - Primária (`primary`): verde polpa luminoso (`#A7D96C`) com texto escuro (`#14240D`) para manter alto contraste.

---

### 5.7 Arquitetura em Camadas e Tratamento de Erros / Offline

- **Camadas:**
  - `ui/` — Telas Jetpack Compose + StateFlow ViewModels (`HojeViewModel`, `ReceitasViewModel`, `DetalheReceitaViewModel`, `CriarEditarReceitaViewModel`, `ImportarReceitaViewModel`, `HistoricoViewModel`, `PerfilViewModel`).
  - `domain/` — Casos de uso e calculadoras puras (`GoalCalculator`, `RecipeNutritionCalculator`, `LocalRecipeTextParser`, `FoodMatcher`) com testes unitários determinísticos.
  - `data/local/` — Room DAOs, Database, Seeders e `SettingsDataStore`.
  - `data/remote/` — `AiNutritionService` (interface) + `GeminiAiNutritionService` (implementação REST) + `RecipeWebScraper` (OkHttp + extrator JSON-LD/HTML).
- **Tratamento de falhas de rede / API:**
  - Verificação de conectividade antes de chamadas externas (com fallback imediato e mensagem amigável em português).
  - Mapeamento explícito de erros HTTP: chave ausente, chave inválida (`401`/`403`), limite de requisições do plano gratuito (`429`), timeout ou resposta JSON malformada — sempre preservando os dados já digitados pelo usuário na tela.

---

## 6. Decisões Deixadas ao Construtor

Ficam a critério do engenheiro/plano de implementação, respeitando as restrições e a paleta Abacate acima:
- Tipografia exata em Material 3, espaçamentos e curvas finas de animação (como a flutuação suave do mascote).
- Escolha das bibliotecas concretas de rede, parsing HTML e serialização (ex.: `OkHttp` + `Kotlinx Serialization` + `Jsoup` para extração HTML/JSON-LD).
- Estratégia de injeção de dependência (container manual `AppContainer` ou Hilt — considerando simplicidade e tempo de build com AGP/JDK 21).
- Estrutura exata de pacotes e organização dos testes unitários e de UI/Compose.
- Curadoria exata dos ~200–300 itens da tabela TACO e das ~20–30 receitas iniciais embutidas em JSON.
