# Design Técnico — Sistema de Acompanhamento Social: Amigos e Grupos Privados (Supabase + Offline-first)

**Data:** 2026-12-08  
**Aplicativo:** Abacatudo Receitas (Android Nativo — Kotlin + Jetpack Compose + Material 3)  
**Versão alvo:** `v2.2.0` (`versionCode = 8`, Room DB `v3`)

---

## 1. Resumo de Entendimento e Decision Log

| Decisão | Escolha aprovada | Alternativas descartadas | Motivo |
| :--- | :--- | :--- | :--- |
| **Backend & Tempo Real** | Supabase (PostgreSQL + Auth + RLS + RPC + Realtime WebSocket + Storage privado) | Cloudflare Workers+D1, Firebase, Backend Node customizado | Oferta gratuita nativa com RLS declarativo no Postgres, Auth por e-mail/senha, WebSocket Realtime e Storage sem servidor próprio. |
| **Navegação** | 5ª aba inferior **`Amigos`** (`Hoje`, `Receitas`, `Amigos`, `Histórico`, `Perfil`) | Atalho apenas dentro de Hoje/Perfil | Dá visibilidade direta à seção social, badges de convites/alertas e navegação padronizada. |
| **Indicadores & Ranking** | Aderência diária real às metas (`%` calorias, proteína, água) + evolução corporal (`weight_delta_kg`, `body_fat_percent`) opcional com consentimento explícito | Apenas contagem de refeições ou apenas calorias | Reaproveita 100% dos registros reais do diário (`meal_log_entries`, `goal_history`, `water_logs`, `body_metrics`) sem fórmulas arbitrárias nem exposição indevida. |
| **Login & Convite por E-mail** | Login opcional na aba `Amigos` + registro pendente em `user_invites` (vinculado automaticamente no cadastro) + disparo via app de e-mail / compartilhamento Android | Login obrigatório na abertura ou envio SMTP por backend terceiro | Mantém o app 100% funcional offline sem exigir conta de quem só usa localmente e evita necessidade de chave SMTP privada. |

---

## 2. Arquitetura Híbrida (Offline-first + Supabase)

1. **Camada de Segurança & Banco Remoto (`supabase/migrations/20261208200000_friends_and_groups.sql`):**
   - Schema privado não exposto (`private`) para helpers de autorização (`is_blocked_between`, `are_friends`, `is_group_member`, `is_group_admin`, `shares_group_with`, `emit_notification`, `handle_new_auth_user`), evitando exposição de funções auxiliares no PostgREST e evitando chamadas recursivas por linha via `(select ...)`.
   - 10 tabelas em `public` protegidas por RLS (`TO authenticated` + `(select auth.uid())`, zero `auth.role()` ou `user_metadata`): `social_profiles`, `blocked_users`, `friendships`, `friendship_requests`, `user_invites`, `groups`, `group_members`, `group_invites`, `shared_results`, `notifications`.
   - Escritas sensíveis (aceite/recusa, bloqueio, convites por código/e-mail sem vazar PII, criação/remoção/saída de grupos, promoção de admin, upsert com cálculo servidor-side de metas batidas e scrub de consentimento) passam exclusivamente por RPCs `SECURITY DEFINER` com `SET search_path = ''` e checagem imediata de `auth.uid()`.
   - Bucket privado `avatars` com policies `SELECT`, `INSERT`, `UPDATE`, `DELETE` restritas a usuários autenticados (amigos/colegas podem baixar avatares autenticados; somente o dono/admin do grupo altera seus caminhos).

2. **Autenticação & Chaves no Cliente (`SupabaseSocialClient` + `SettingsDataStore`):**
   - Suporte nativo a chaves `sb_publishable_...` e `anon` legadas enviadas exclusivamente no header `apikey`, nunca em `Authorization: Bearer`.
   - Somente o JWT `access_token` do usuário autenticado vai em `Authorization: Bearer`, com refresh automático em HTTP `401` protegido por `Mutex`.
   - Sessão e eventual override de chave/URL em runtime cifrados via `AndroidKeyStoreApiKeyCipher` no `SettingsDataStore` (excluído do backup em nuvem).

3. **Persistência Local (`Room v2 → v3`) & Sincronização Automática (`SocialSyncCoordinator`):**
   - 11 novas tabelas Room em `SocialEntities.kt` (cache completo das 10 tabelas sociais + fila resiliente `pending_result_sync`) com `Migration(2, 3)` explícita e schema exportado `3.json`.
   - Hooks não-intrusivos em `DiaryRepository`, `WaterRepository`, `BodyMetricsRepository` e `ProfileRepository` enfileiram a data alterada e disparam publicação com debounce (~1,5s). Falhas offline ficam na fila para envio automático ao reconectar ou reabrir o app.
   - `SupabaseRealtimeClient` assina `postgres_changes` via WebSocket ao entrar em foreground (`MainActivity.onStart()`) e fecha ao ir para background (`onStop()`).

4. **Cálculo Transparente de Aderência e Ranking (`DailySharedResultBuilder` + `GroupRankingCalculator`):**
   - **Sem dados simulados:** dias sem registros locais não geram `shared_results`; participantes sem registros no período permanecem listados ao final como *"Sem registros no período"*.
   - **Critérios diários idênticos no servidor e cliente:**
     - Calorias na faixa saudável da meta: `60%` a `105%` de `calorie_goal`
     - Proteína: `>= 90%` de `protein_goal_g`
     - Água: `>= 100%` de `water_goal_ml`
     - Aderência do dia (`%`) = `(metas batidas / metas avaliadas) * 100`.
   - **Filtros de período:** Hoje (`DAILY`), 7 dias (`WEEKLY`), 30 dias (`MONTHLY`), Histórico completo (`ALL_TIME`).
   - **Critérios de ordenação:** Melhor resultado (`bestStreakDays` / melhor aderência diária), Desempenho acumulado (média ponderada de metas batidas e aderência), Evolução (diferença vs. janela anterior equivalente) e Número de registros (dias com registro real no período).
