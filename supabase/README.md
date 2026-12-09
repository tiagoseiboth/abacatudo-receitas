# Backend Supabase — Abacatudo Receitas (Amigos & Grupos)

Este diretório contém a migration SQL completa usada pela aba **Amigos** do aplicativo Android:

- **Migration principal (Amigos & Grupos):** [20261208200000_friends_and_groups.sql](migrations/20261208200000_friends_and_groups.sql)
- **Migration aditiva (Agenda de Treinos & Check-in por Foto):** [20261209120000_gym_agenda_checkins.sql](migrations/20261209120000_gym_agenda_checkins.sql) — executar **após** a migration principal no **SQL Editor** do Supabase (ou via `npx supabase db push`).
- **Migration aditiva (Detalhes de Refeições Compartilhadas):** [20261209180000_shared_meal_details.sql](migrations/20261209180000_shared_meal_details.sql) — executar **após** a migration principal no **SQL Editor** do Supabase (adiciona `share_meals`, `meals_json` e sanitização no servidor).

## Como ativar em um projeto Supabase

1. Crie um projeto gratuito em [supabase.com/dashboard](https://supabase.com/dashboard) (região recomendada: `South America (São Paulo)`).
2. Abra **SQL Editor → New query**, cole integralmente o conteúdo de [20261208200000_friends_and_groups.sql](migrations/20261208200000_friends_and_groups.sql) e execute (**Run**).
   - *(Opcional via CLI):* `npx supabase link --project-ref <SEU_REF>` seguido de `npx supabase db push` e `npx supabase db advisors`.
3. Em **Authentication → Providers → Email**, confirme que o provedor **Email** está habilitado.
   - Dica para testes rápidos: se quiser cadastro imediato sem confirmação prévia de e-mail, desative *"Confirm email"* nas opções do provedor Email (em produção, recomenda-se manter ativado ou configurar URL de retorno).
4. Em **Project Settings → API** (ou *API Keys*), copie:
   - **Project URL** (`https://<seu-ref>.supabase.co`)
   - **Publishable key** (`sb_publishable_...`) ou **anon public key**.
   - **Nunca** copie nem coloque a chave `secret` / `service_role` no app ou no repositório!
5. Conecte o app por um dos dois modos:
   - **No build do APK (recomendado):** adicione ao `local.properties` (arquivo local ignorado pelo Git):
     ```properties
     SUPABASE_URL=https://SEU_REF.supabase.co
     SUPABASE_ANON_KEY=sb_publishable_SUA_CHAVE
     ```
     e publique uma nova versão com `.\scripts\publish-release.ps1`.
   - **Direto no celular:** abra a aba **Amigos**, toque em **Configurar conexão Supabase** e informe a URL + chave pública (armazenada com criptografia Android Keystore local).
