# Design Técnico — Agenda de Treinos e Check-in por Foto (Estilo GymBro / GymRats)

**Data:** 2026-12-09  
**Aplicativo:** Abacatudo Receitas (Android Nativo — Kotlin + Jetpack Compose + Material 3)  
**Versão alvo:** `v2.3.0` (`versionCode = 10`, Room DB `v4`)  
**Status:** Design validado (brainstorming concluído)

---

## 1. Resumo de Entendimento (Understanding Summary)

- **O que será construído:** módulo integrado de **Agenda de Treinos e Check-in por Foto (estilo GymRats / GymBro)** dentro do Abacatudo Receitas, conectado aos grupos privados já existentes no Supabase e ao acompanhamento nutricional diário.
- **Por que existe:** unificar em um único aplicativo o **registro da dieta** e o **registro de constância nos treinos**, usando comprovação por foto, agenda flexível e responsabilidade social em grupos privados.
- **Público-alvo:** usuários do Abacatudo que organizam sua rotina semanal de treinos localmente ou participam de grupos privados de amigos com desafios, ranking e metas compartilhadas.
- **Escopo do MVP aprovado:**
  - **Núcleo:** agenda/calendário visual mensal (dias fixos/planejados, dias de descanso com escudo e treinos confirmados), check-in por foto (**câmera ou galeria**, datas atuais, agendadas ou retroativas) com modalidade, duração opcional e legenda, **selos transparentes** (`Ao vivo`, `Galeria`, `Retroativo`), cálculo de *streak* respeitando descansos planejados, **1 único check-in/foto publicável em N grupos marcados**, feed privado por grupo e ranking de constância/streak.
  - **Navegação:** card de treino do dia em `Hoje`, tela dedicada `Screen.AgendaTreino` e seções integradas em `GrupoDetalheScreen` (mantendo intactas as **5 abas inferiores**).
  - **5 extras incluídos no MVP:** (1) **Desafios em grupo** com meta numérica e prazo; (2) **Lembrete local** nos dias/horários agendados; (3) **Cobrança amigável (*Nudge* / Cutucar)** para amigos com treino agendado hoje sem check-in; (4) **Chamar GymBro** (*meetups* com data, hora, local e confirmação `Vou` / `Não posso`); (5) **Correlação Treino × Dieta × Evolução** na aba `Histórico`.
- **Restrições-chave ([GEMINI.md](file:///e:/projetos/abacatudo-receitas/GEMINI.md)):**
  - Preservar exatamente as **5 abas inferiores** (`Hoje`, `Receitas`, `Amigos`, `Histórico`, `Perfil`).
  - Room sem `fallbackToDestructiveMigration()` (migração explícita `3 → 4` + schema exportado `4.json`).
  - Utilizar exclusivamente **dados reais** registrados no app (zero números/check-ins fictícios).
  - Segurança Supabase: RLS obrigatório em todas as tabelas, funções `SECURITY DEFINER` com `SET search_path = ''`, `REVOKE FROM PUBLIC, anon`, bucket privado no Storage e proibição de `service_role`/`SUPABASE_SECRET_KEY` no cliente.
- **Não-objetivos explícitos (backlog futuro):**
  - Reações rápidas (🔥 💪 👏 🥑) e comentários curtos no feed do grupo.
  - Ficha detalhada de exercícios (séries, repetições e cargas).
  - Ajuste automático de calorias/proteína/água em dia de treino confirmado.
  - Card gráfico exportável para WhatsApp / Stories.
  - Classificação ou validação automática da foto por IA (Gemini).
  - Notificações push remotas via FCM com o app completamente fechado.

---

## 2. Requisitos Não-Funcionais e Premissas

- **Desempenho e Armazenamento:** cada foto é redimensionada/comprimida localmente pelo `ImageCompressor` para JPEG **≤ 300 KB** (`307_200` bytes, máx. `1080 px` no maior lado); o bucket privado `checkin-photos` no Supabase Storage define `file_size_limit = 358400` (350 KB de margem); as imagens visualizadas ficam em cache local em disco (`filesDir/checkin_photos/`) para abertura rápida do calendário e feed.
- **Escala:** projetado para grupos privados pequenos e médios (~2 a 30 participantes). Múltiplos check-ins no mesmo dia são permitidos; desafios respeitam `count_mode` (`unique_days` vs. `total_checkins`) e o *streak* considera dias únicos.
- **Segurança e Privacidade:** bucket privado `checkin-photos` protegido por políticas de Storage restritas a membros ativos dos grupos vinculados ao check-in e ao próprio autor. O timestamp EXIF `TAG_DATETIME_ORIGINAL` é lido *antes* da recodificação JPEG (para transparência do selo `Galeria`/`Retroativo`), e metadados EXIF de **GPS/localização são descartados** antes do upload. Fotos permanecem armazenadas até que o autor ou grupo as exclua. Ao sair de um grupo, os vínculos `workout_checkin_groups` daquele grupo são removidos, mantendo o check-in na agenda pessoal e nos demais grupos.
- **Confiabilidade Offline-first:** agenda, marcações de descanso e check-ins são gravados imediatamente no **Room v4** mesmo sem conexão (ou sem grupo), usando `workout_sync_queue` para upload idempotente (`x-upsert: true`) quando a rede retornar.
- **Notificações:**
  - **Lembretes locais:** `AlarmManager.setAndAllowWhileIdle` + `BroadcastReceiver` + `BOOT_COMPLETED`, com solicitação de `POST_NOTIFICATIONS` apenas no Android 13+ ao ativar o lembrete. Pula automaticamente se já houver check-in na data ou se a data estiver marcada como descanso.
  - **Interações sociais (*Nudge* e *Chamar GymBro*):** entregues via tabela `notifications` + Supabase Realtime WebSocket, respeitando as preferências do usuário e limite anti-spam (1 cutucada por amigo por dia).
- **Uso sem grupo / sem login:** usuários que ainda não entraram em grupo (ou não autenticados) utilizam normalmente a agenda pessoal, lembretes locais, registro de fotos no calendário e correlação no `Histórico`, podendo publicar check-ins locais em grupo(s) posteriormente com 1 toque.

---

## 3. Decision Log

| Decisão | Escolha aprovada | Alternativas descartadas | Motivo |
| :--- | :--- | :--- | :--- |
| **Foco principal** | Aplicativo unificado de **dieta + registro de treino** | Apenas dieta ou apenas rede social de treino | Diferencial central do Abacatudo integrando constância física e metas nutricionais. |
| **Modelo social** | Focado em **grupos privados estilo GymRats**, permitindo agenda/lembretes/check-ins locais sem grupo | Exigir entrada prévia em grupo ou modo 100% local | Preserva o funcionamento offline-first sem conta ao mesmo tempo em que impulsiona adesão em grupo. |
| **Regra de foto e datas** | **Câmera ou galeria**, datas atuais/agendadas/retroativas com **selos transparentes** (`Ao vivo`, `Galeria`, `Retroativo`) | Apenas câmera ao vivo no dia ou sem distinção visual | Equilibra flexibilidade no uso real (academias sem sinal/esquecimento) com transparência no grupo. |
| **Múltiplos grupos** | **1 único check-in e 1 único upload de foto** vinculado a N grupos marcados (`workout_checkin_groups`) | Criar N cópias da foto ou obrigar N check-ins separados | Reduz atrito de UX e economiza tráfego/cota do Supabase Storage. |
| **Tamanho e retenção da foto** | Compressão JPEG **≤ 300 KB** sem EXIF GPS; retenção indefinida até exclusão pelo autor/grupo | Alta resolução sem compressão ou expiração automática | Garante histórico completo no calendário dentro da cota gratuita do Storage e protege privacidade de localização. |
| **Navegação** | Preservar **5 abas inferiores**; card em `Hoje` + tela `Screen.AgendaTreino` + abas internas em `GrupoDetalheScreen` | Criar 6ª aba inferior para Treino | Cumpre o invariante de navegação definido em `GEMINI.md`. |
| **Extras do MVP** | Desafios em grupo, Lembrete local, *Nudge*, *Chamar GymBro* e Correlação no `Histórico` | Incluir reações, comentários, ficha de treino, ajuste calórico e IA já na `v2.3.0` | Entrega pacote GymBro completo mantendo escopo viável e testável. |
| **Arquitetura e entrega** | **Abordagem A:** módulo dedicado (`WorkoutRepository`, `SupabaseWorkoutClient`, `WorkoutDao`) em release única `v2.3.0` | Acoplar em `shared_results`/`SocialRepository` (B) ou fatiar em 2 releases (C) | Mantém baixo acoplamento com nutrição (`shared_results`), facilita testes JVM e evita inflar classes já extensas. |
| **Agendamento de lembrete** | `AlarmManager.setAndAllowWhileIdle` (inexato) + `BroadcastReceiver` + `BOOT_COMPLETED` | WorkManager ou alarme exato (`SCHEDULE_EXACT_ALARM`) | Evita novas dependências no Gradle e evita permissões especiais restritas no Android 14+. |
| **Saída de grupo** | Desvincular linhas de `workout_checkin_groups` daquele grupo, preservando check-in pessoal e nos demais grupos | Excluir o check-in por completo ao sair de 1 grupo | Evita perda acidental do histórico pessoal ou da presença em outros grupos ativos. |

---

## 4. Design Final

### 4.1 Modelo de Dados (Supabase + Room v4 + Storage)

**Supabase — nova migration aditiva (`supabase/migrations/20261209..._gym_agenda_checkins.sql`):**
1. `public.workout_schedules`: agenda semanal do usuário (`user_id` PK, bitmask/array `planned_weekdays` `1..7`, `weekly_goal` `1..7`, `reminder_enabled`, `reminder_time`, `share_schedule_with_groups`).
2. `public.workout_schedule_overrides`: exceções por data (`user_id`, `target_date`, `status` em `planned | rest | skipped`).
3. `public.workout_checkins`: `id (uuid)` PK, `user_id`, `workout_date (date)` (bloqueado para datas futuras via constraint/RPC), `category` (`strength | cardio | running | sport | mobility | other`), `duration_min`, `caption`, `photo_path`, `photo_source` (`camera | gallery`), `exif_taken_at`, `is_retroactive`, `created_at`.
4. `public.workout_checkin_groups`: tabela ponte `N:N` (`checkin_id`, `group_id`) para vincular 1 foto/check-in a N grupos ativos.
5. `public.group_challenges`: desafios do grupo (`id`, `group_id`, `created_by`, `title`, `target_count`, `count_mode` em `unique_days | total_checkins`, `start_date`, `end_date`, `status`).
6. `public.workout_meetups` e `public.workout_meetup_rsvps`: agendamentos *Chamar GymBro* (`id`, `group_id`, `creator_id`, `title`, `scheduled_date`, `scheduled_time`, `location_note`) e respostas (`pending | going | declined`).
7. `public.workout_nudges`: log de cutucadas com restrição `UNIQUE (sender_id, target_user_id, group_id, nudge_date)` garantindo máximo de 1 cutucada diária por par no grupo.
8. `public.notifications` *(alteração aditiva)*: ampliar o `CHECK (type in (...))` para incluir `workout_checkin`, `workout_nudge`, `meetup_invite`, `meetup_response` e `challenge_created`.
9. **Bucket privado Storage (`checkin-photos`):** `public = false`, `file_size_limit = 358400`, `allowed_mime_types = ['image/jpeg']`, caminho `{user_id}/{checkin_id}.jpg`.

**Room local (`v3 → v4`, `MIGRATION_3_4` + `app/schemas/.../4.json`):**
- Espelho offline-first de agenda, overrides, check-ins (com `localPhotoPath`), vínculos com grupos, desafios, *meetups*/RSVPs e `workout_sync_queue` para operações pendentes.

### 4.2 Arquitetura, Pipeline de Fotos e Lembretes Locais

- **Camadas dedicadas (sem inflar `SocialRepository` / `SupabaseSocialClient`):**
  - `WorkoutDao` e `WorkoutEntities` no pacote local.
  - `WorkoutBackendClient` / `SupabaseWorkoutClient`: cliente HTTP reutilizando sessão, header `apikey: sb_publishable_...` e refresh de JWT com `Mutex` em `401`.
  - `WorkoutRepository`: fonte única de verdade (`Flow` reativo do Room + sincronização por fila).
  - Calculadoras puras JVM: `WorkoutStreakCalculator` (constância, descanso com escudo, `unique_days` vs. `total_checkins`) e `WorkoutCorrelationCalculator` (dieta × treino × medidas reais).
  - `SupabaseRealtimeClient`: ampliar `WATCHED_TABLES` com `workout_checkins`, `workout_checkin_groups`, `group_challenges`, `workout_meetups`, `workout_meetup_rsvps` e `workout_nudges`.
- **Pipeline de Foto (≤ 300 KB + Selos):**
  1. Seleção via **Câmera** (`TakePicture` com `FileProvider`) ou **Galeria** (`PickVisualMedia`).
  2. Leitura isolada de `ExifInterface.TAG_DATETIME_ORIGINAL` *antes* da compressão (sem armazenar GPS).
  3. Novo método `ImageCompressor.compressToMaxBytes(maxDimensionPx = 1080, maxBytes = 307_200)`: reduz qualidade JPEG progressivamente (`85 → 75 → 65 → 55 → 45`) e dimensão (`1080 → 840 → 640`) até **≤ 300 KB**, removendo EXIF GPS na recompressão.
  4. Selos calculados de forma determinística:
     - `Ao vivo`: `photo_source == camera` e `workout_date == hoje`.
     - `Galeria`: `photo_source == gallery` (sinaliza data divergente se `exif_taken_at` indicar outro dia).
     - `Retroativo`: `workout_date < hoje` (independente da origem).
  5. Gravação local imediata em `filesDir/checkin_photos/{id}.jpg` + Room; havendo grupos selecionados e sessão ativa, enfileira upload único em `checkin-photos/{user_id}/{id}.jpg` + chamada à RPC `create_workout_checkin(p_group_ids uuid[])`.
- **Lembrete Local:** `WorkoutReminderScheduler` (`AlarmManager.setAndAllowWhileIdle`) + `WorkoutReminderReceiver` + receiver `BOOT_COMPLETED`, solicitando `POST_NOTIFICATIONS` somente quando ativado no Android 13+ e suprimindo alerta caso o dia já esteja concluído ou marcado como descanso.

### 4.3 Experiência de Uso e Navegação

- **Aba `Hoje`:** card de treino do dia exibindo status (`Agendado`, `Confirmado ✓`, `Descanso`, `Livre`), meta semanal (`x/y`), *streak* atual e botões **Confirmar com foto** e **Ver agenda**.
- **Tela `Screen.AgendaTreino`:** calendário mensal visual com miniaturas das fotos nos dias concluídos, indicação de dias agendados, dias de descanso e alertas passados; ao tocar em um dia, abre painel da data (visualizar check-ins em tela cheia, publicar check-in local em grupos, registrar retroativo ou marcar descanso). Inclui bottom sheet de configuração da agenda semanal, lembrete e privacidade (`share_schedule_with_groups`).
- **`GrupoDetalheScreen` (aba `Amigos`):** organiza abas internas em **Feed**, **Desafios**, **Ranking** e **Treinos Juntos**, preservando integralmente os indicadores nutricionais já existentes. Inclui listagem de amigos com treino hoje sem check-in e botão **Cutucar**, criação/acompanhamento de desafios e fluxo *Chamar GymBro* (`Vou` / `Não posso`).
- **Aba `Histórico`:** novo card **Treino × Dieta × Evolução** comparando médias reais de calorias, proteína, água e aderência entre dias com e sem treino, além de correlação semanal com peso/% gordura quando houver registros suficientes.

### 4.4 Segurança RLS, Erros, Casos de Borda e Riscos

- Todas as novas tabelas com **RLS ativo** (`TO authenticated`), `(select auth.uid())`, `REVOKE ALL FROM PUBLIC, anon` e escritas mediadas por RPCs `SECURITY DEFINER` com `SET search_path = ''`.
- Bucket `checkin-photos`: escrita restrita ao caminho cujo primeiro segmento corresponde a `auth.uid()`; leitura autorizada via helper `private.can_view_checkin_photo(name)` apenas para o autor ou membro ativo de grupo ligado ao check-in.
- Bloqueio entre usuários (`private.is_blocked_between`) aplicado a *nudges*, *meetups* e visualização; `workout_schedules` só é exposta ao grupo quando `share_schedule_with_groups = true`.
- **Casos de borda:** operação offline com `sync_status = PENDING` e reenvio idempotente (`x-upsert: true`); múltiplos treinos no mesmo dia suportados; proteção contra `workout_date` futuro em check-ins; imagem corrompida rejeitada com mensagem em `pt-BR` sem gravar órfãos; negativa de `POST_NOTIFICATIONS` não bloqueia uso da agenda/check-ins; ausência temporária da nova migration no servidor (`404`/`PGRST202`) degrada de forma amigável mantendo o funcionamento local.

### 4.5 Estratégia de Testes

Suítes unitárias JVM previstas para a implementação:
1. `SupabaseWorkoutMigrationSecurityTest` (RLS, `search_path = ''`, `WITH CHECK`, bucket `checkin-photos`, `file_size_limit`, `notifications` types e constraint diária de `workout_nudges`).
2. `Migration3To4Test` (preservação de dados v3, constraints v4 e paridade com `4.json`).
3. `ImageCompressorTest` (saída ≤ 307.200 bytes e remoção de EXIF GPS).
4. `WorkoutStreakCalculatorTest` (*streak* com descanso, retroativos, `unique_days` vs. `total_checkins`).
5. `WorkoutCorrelationCalculatorTest` (médias dieta × treino sem inventar registros).
6. `SupabaseWorkoutClientTest` (`MockWebServer`: `apikey`, refresh JWT em `401`, upload único com `x-upsert`, offline).
7. `WorkoutRepositoryTest` (agenda local sem grupo, `1 → N` grupos, fila offline/idempotência, desafios, *Chamar GymBro*, *Nudge* 1x/dia, exclusão).
8. `AgendaTreinoViewModelTest` (calendário, selos `Ao vivo` / `Galeria` / `Retroativo`, toggles de lembrete e privacidade).

---

*Nota de processo: a skill `multi-agent-brainstorming` mencionada como hand-off opcional no template de brainstorming não está disponível neste ambiente; o fluxo segue diretamente para o plano de implementação quando aprovado.*
