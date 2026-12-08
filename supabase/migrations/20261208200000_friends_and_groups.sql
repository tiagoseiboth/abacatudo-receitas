-- Abacatudo Receitas — Sistema de Amigos, Grupos Privados, Ranking e Notificações
-- Compatível com Supabase Postgres 15+ / PostgREST / Realtime / Storage
-- Aplicar no SQL Editor do projeto Supabase (ou via `npx supabase db push`).

create extension if not exists pgcrypto with schema extensions;

create schema if not exists private;
revoke all on schema private from public, anon;
grant usage on schema private to authenticated;

-- ============================================================================
-- 1. TABELAS PRINCIPAIS (TODAS COM RLS OBRIGATÓRIO)
-- ============================================================================

create table if not exists public.social_profiles (
    user_id uuid primary key references auth.users (id) on delete cascade,
    display_name text not null check (char_length(trim(display_name)) between 2 and 50),
    avatar_url text,
    activity_status text not null default '' check (char_length(activity_status) <= 100),
    invite_code text not null unique,
    share_results_enabled boolean not null default true,
    share_calories boolean not null default true,
    share_macros boolean not null default true,
    share_water boolean not null default true,
    share_body_metrics boolean not null default false,
    share_activity_status boolean not null default true,
    notification_prefs jsonb not null default '{"friend_request":true,"friend_accepted":true,"group_invite":true,"group_member_joined":true,"friend_result":true,"ranking_changed":true}'::jsonb,
    last_active_at timestamptz not null default now(),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists social_profiles_invite_code_idx on public.social_profiles (invite_code);

create table if not exists public.blocked_users (
    blocker_id uuid not null references public.social_profiles (user_id) on delete cascade,
    blocked_id uuid not null references public.social_profiles (user_id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (blocker_id, blocked_id),
    check (blocker_id <> blocked_id)
);

create index if not exists blocked_users_blocked_id_idx on public.blocked_users (blocked_id);

create table if not exists public.friendships (
    id uuid primary key default gen_random_uuid(),
    user_low_id uuid not null references public.social_profiles (user_id) on delete cascade,
    user_high_id uuid not null references public.social_profiles (user_id) on delete cascade,
    created_at timestamptz not null default now(),
    unique (user_low_id, user_high_id),
    check (user_low_id < user_high_id)
);

create index if not exists friendships_user_low_idx on public.friendships (user_low_id);
create index if not exists friendships_user_high_idx on public.friendships (user_high_id);

create table if not exists public.friendship_requests (
    id uuid primary key default gen_random_uuid(),
    sender_id uuid not null references public.social_profiles (user_id) on delete cascade,
    receiver_id uuid not null references public.social_profiles (user_id) on delete cascade,
    source text not null check (source in ('code', 'email')),
    status text not null default 'pending' check (status in ('pending', 'accepted', 'declined', 'canceled')),
    created_at timestamptz not null default now(),
    responded_at timestamptz,
    check (sender_id <> receiver_id)
);

create index if not exists friendship_requests_sender_idx on public.friendship_requests (sender_id, status);
create index if not exists friendship_requests_receiver_idx on public.friendship_requests (receiver_id, status);
create unique index if not exists friendship_requests_pending_pair_uidx
    on public.friendship_requests (least(sender_id, receiver_id), greatest(sender_id, receiver_id))
    where (status = 'pending');

create table if not exists public.user_invites (
    id uuid primary key default gen_random_uuid(),
    inviter_id uuid not null references public.social_profiles (user_id) on delete cascade,
    invited_email_hash text not null,
    invited_email_masked text not null,
    invite_token text not null unique,
    status text not null default 'pending' check (status in ('pending', 'claimed', 'canceled', 'expired')),
    claimed_by uuid references public.social_profiles (user_id) on delete set null,
    created_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '30 days')
);

create index if not exists user_invites_inviter_status_idx on public.user_invites (inviter_id, status);
create index if not exists user_invites_email_hash_status_idx on public.user_invites (invited_email_hash, status);

create table if not exists public.groups (
    id uuid primary key default gen_random_uuid(),
    name text not null check (char_length(trim(name)) between 2 and 60),
    description text not null default '' check (char_length(description) <= 240),
    icon_key text not null default 'avocado' check (char_length(trim(icon_key)) between 1 and 32),
    image_url text,
    invite_code text not null unique,
    is_private boolean not null default true,
    created_by uuid not null references public.social_profiles (user_id) on delete cascade,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists groups_created_by_idx on public.groups (created_by);
create index if not exists groups_invite_code_idx on public.groups (invite_code);

create table if not exists public.group_members (
    group_id uuid not null references public.groups (id) on delete cascade,
    user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    role text not null default 'member' check (role in ('owner', 'admin', 'member')),
    joined_at timestamptz not null default now(),
    primary key (group_id, user_id)
);

create index if not exists group_members_user_group_idx on public.group_members (user_id, group_id);

create table if not exists public.group_invites (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups (id) on delete cascade,
    inviter_id uuid not null references public.social_profiles (user_id) on delete cascade,
    invitee_id uuid not null references public.social_profiles (user_id) on delete cascade,
    status text not null default 'pending' check (status in ('pending', 'accepted', 'declined', 'canceled')),
    created_at timestamptz not null default now(),
    responded_at timestamptz,
    check (inviter_id <> invitee_id)
);

create index if not exists group_invites_invitee_status_idx on public.group_invites (invitee_id, status);
create index if not exists group_invites_group_status_idx on public.group_invites (group_id, status);
create unique index if not exists group_invites_pending_uidx
    on public.group_invites (group_id, invitee_id)
    where (status = 'pending');

create table if not exists public.shared_results (
    user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    result_date date not null check (result_date >= date '2020-01-01' and result_date <= (current_date + 1)),
    kcal_consumed integer check (kcal_consumed is null or (kcal_consumed between 0 and 15000)),
    calorie_goal integer check (calorie_goal is null or (calorie_goal between 500 and 10000)),
    calorie_goal_met boolean,
    protein_consumed_g real check (protein_consumed_g is null or (protein_consumed_g between 0 and 1500)),
    protein_goal_g integer check (protein_goal_g is null or (protein_goal_g between 10 and 1000)),
    protein_goal_met boolean,
    carbs_consumed_g real check (carbs_consumed_g is null or (carbs_consumed_g between 0 and 2000)),
    fat_consumed_g real check (fat_consumed_g is null or (fat_consumed_g between 0 and 1000)),
    fiber_consumed_g real check (fiber_consumed_g is null or (fiber_consumed_g between 0 and 500)),
    water_consumed_ml integer check (water_consumed_ml is null or (water_consumed_ml between 0 and 20000)),
    water_goal_ml integer check (water_goal_ml is null or (water_goal_ml between 500 and 15000)),
    water_goal_met boolean,
    meal_entry_count integer not null default 0 check (meal_entry_count between 0 and 100),
    weight_delta_kg real check (weight_delta_kg is null or (weight_delta_kg between -100 and 100)),
    body_fat_percent real check (body_fat_percent is null or (body_fat_percent between 1 and 75)),
    adherence_percent real check (adherence_percent is null or (adherence_percent between 0 and 100)),
    goals_met_count integer not null default 0 check (goals_met_count between 0 and 3),
    goals_evaluated_count integer not null default 0 check (goals_evaluated_count between 0 and 3),
    updated_at timestamptz not null default now(),
    primary key (user_id, result_date)
);

create index if not exists shared_results_date_user_idx on public.shared_results (result_date desc, user_id);

create table if not exists public.notifications (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    type text not null check (type in (
        'friend_request',
        'friend_accepted',
        'group_invite',
        'group_member_joined',
        'friend_result',
        'ranking_changed'
    )),
    actor_id uuid references public.social_profiles (user_id) on delete set null,
    group_id uuid references public.groups (id) on delete cascade,
    title text not null check (char_length(title) <= 120),
    body text not null check (char_length(body) <= 280),
    metadata jsonb not null default '{}'::jsonb,
    is_read boolean not null default false,
    created_at timestamptz not null default now()
);

create index if not exists notifications_user_unread_created_idx
    on public.notifications (user_id, is_read, created_at desc);

-- ============================================================================
-- 2. FUNÇÕES AUXILIARES EM SCHEMA PRIVADO (NON-EXPOSED)
-- ============================================================================

create or replace function private.generate_code(p_prefix text, p_length integer)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    v_bytes bytea;
    v_idx integer;
    v_out text := '';
    v_pos integer;
begin
    v_bytes := extensions.gen_random_bytes(greatest(p_length, 4));
    for v_idx in 0 .. (greatest(p_length, 4) - 1) loop
        v_pos := (get_byte(v_bytes, v_idx) % length(v_alphabet)) + 1;
        v_out := v_out || substr(v_alphabet, v_pos, 1);
    end loop;
    return p_prefix || '-' || v_out;
end;
$$;

create or replace function private.mask_email(p_email text)
returns text
language plpgsql
immutable
set search_path = ''
as $$
declare
    v_clean text := lower(trim(coalesce(p_email, '')));
    v_local text;
    v_domain text;
    v_at integer;
begin
    v_at := position('@' in v_clean);
    if v_at <= 1 then
        return '***';
    end if;
    v_local := left(v_clean, v_at - 1);
    v_domain := substr(v_clean, v_at + 1);
    return left(v_local, 1) || '***@' || v_domain;
end;
$$;

create or replace function private.is_blocked_between(p_a uuid, p_b uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.blocked_users b
        where (b.blocker_id = p_a and b.blocked_id = p_b)
           or (b.blocker_id = p_b and b.blocked_id = p_a)
    );
$$;

create or replace function private.are_friends(p_target_user_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select (select auth.uid()) is not null
        and p_target_user_id is not null
        and not private.is_blocked_between((select auth.uid()), p_target_user_id)
        and exists (
            select 1 from public.friendships f
            where f.user_low_id = least((select auth.uid()), p_target_user_id)
              and f.user_high_id = greatest((select auth.uid()), p_target_user_id)
        );
$$;

create or replace function private.is_group_member(p_group_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select (select auth.uid()) is not null
        and exists (
            select 1 from public.group_members gm
            where gm.group_id = p_group_id
              and gm.user_id = (select auth.uid())
        );
$$;

create or replace function private.is_group_admin(p_group_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select (select auth.uid()) is not null
        and exists (
            select 1 from public.group_members gm
            where gm.group_id = p_group_id
              and gm.user_id = (select auth.uid())
              and gm.role in ('owner', 'admin')
        );
$$;

create or replace function private.shares_group_with(p_target_user_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select (select auth.uid()) is not null
        and p_target_user_id is not null
        and not private.is_blocked_between((select auth.uid()), p_target_user_id)
        and exists (
            select 1
            from public.group_members gm_me
            join public.group_members gm_other on gm_other.group_id = gm_me.group_id
            where gm_me.user_id = (select auth.uid())
              and gm_other.user_id = p_target_user_id
        );
$$;

create or replace function private.can_view_avatar_path(p_object_name text)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_folder text;
    v_owner_id uuid;
    v_group_id uuid;
begin
    if v_uid is null then
        return false;
    end if;
    v_folder := split_part(coalesce(p_object_name, ''), '/', 1);
    if v_folder = 'users' then
        v_owner_id := nullif(split_part(split_part(p_object_name, '/', 2), '.', 1), '')::uuid;
        return v_owner_id = v_uid
            or private.are_friends(v_owner_id)
            or private.shares_group_with(v_owner_id);
    elsif v_folder = 'groups' then
        v_group_id := nullif(split_part(split_part(p_object_name, '/', 2), '.', 1), '')::uuid;
        return private.is_group_member(v_group_id)
            or exists (
                select 1 from public.group_invites gi
                where gi.group_id = v_group_id
                  and gi.invitee_id = v_uid
                  and gi.status = 'pending'
            );
    end if;
    return false;
exception when invalid_text_representation then
    return false;
end;
$$;

create or replace function private.emit_notification(
    p_user_id uuid,
    p_type text,
    p_actor_id uuid,
    p_group_id uuid,
    p_title text,
    p_body text,
    p_metadata jsonb default '{}'::jsonb
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_enabled boolean := true;
    v_prefs jsonb;
begin
    if p_user_id is null or p_user_id = p_actor_id then
        return;
    end if;
    if p_actor_id is not null and private.is_blocked_between(p_user_id, p_actor_id) then
        return;
    end if;

    select sp.notification_prefs into v_prefs
    from public.social_profiles sp
    where sp.user_id = p_user_id;

    if not found then
        return;
    end if;

    v_enabled := coalesce((v_prefs ->> p_type)::boolean, true);
    if not v_enabled then
        return;
    end if;

    insert into public.notifications (
        user_id, type, actor_id, group_id, title, body, metadata
    ) values (
        p_user_id,
        p_type,
        p_actor_id,
        p_group_id,
        left(coalesce(p_title, ''), 120),
        left(coalesce(p_body, ''), 280),
        coalesce(p_metadata, '{}'::jsonb)
    );
end;
$$;

create or replace function private.claim_pending_email_invites(p_user_id uuid, p_email text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_email_hash text;
    v_invite record;
    v_user_name text;
begin
    if p_user_id is null or coalesce(trim(p_email), '') = '' then
        return;
    end if;
    v_email_hash := encode(extensions.digest(lower(trim(p_email)), 'sha256'), 'hex');
    select display_name into v_user_name from public.social_profiles where user_id = p_user_id;

    for v_invite in
        select ui.*
        from public.user_invites ui
        where ui.invited_email_hash = v_email_hash
          and ui.status = 'pending'
          and ui.expires_at > now()
          and ui.inviter_id <> p_user_id
    loop
        update public.user_invites
        set status = 'claimed', claimed_by = p_user_id
        where id = v_invite.id;

        if not private.is_blocked_between(v_invite.inviter_id, p_user_id)
           and not exists (
               select 1 from public.friendships f
               where f.user_low_id = least(v_invite.inviter_id, p_user_id)
                 and f.user_high_id = greatest(v_invite.inviter_id, p_user_id)
           )
           and not exists (
               select 1 from public.friendship_requests fr
               where least(fr.sender_id, fr.receiver_id) = least(v_invite.inviter_id, p_user_id)
                 and greatest(fr.sender_id, fr.receiver_id) = greatest(v_invite.inviter_id, p_user_id)
                 and fr.status = 'pending'
           ) then
            insert into public.friendship_requests (sender_id, receiver_id, source, status)
            values (v_invite.inviter_id, p_user_id, 'email', 'pending');

            perform private.emit_notification(
                p_user_id,
                'friend_request',
                v_invite.inviter_id,
                null,
                'Convite de amizade pendente',
                coalesce((select display_name from public.social_profiles where user_id = v_invite.inviter_id), 'Um participante') || ' convidou você para acompanhar resultados no Abacatudo.',
                jsonb_build_object('source', 'email_invite', 'new_user_name', coalesce(v_user_name, ''))
            );
        end if;
    end loop;
end;
$$;

create or replace function private.handle_new_auth_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_fallback_name text;
    v_code text;
begin
    v_fallback_name := nullif(trim(coalesce(new.raw_user_meta_data ->> 'display_name', '')), '');
    if v_fallback_name is null then
        v_fallback_name := nullif(split_part(coalesce(new.email, ''), '@', 1), '');
    end if;
    if v_fallback_name is null or char_length(trim(v_fallback_name)) < 2 then
        v_fallback_name := 'Participante';
    end if;
    v_fallback_name := left(trim(v_fallback_name), 50);

    loop
        v_code := private.generate_code('ABAC', 6);
        exit when not exists (select 1 from public.social_profiles where invite_code = v_code);
    end loop;

    insert into public.social_profiles (user_id, display_name, invite_code)
    values (new.id, v_fallback_name, v_code)
    on conflict (user_id) do nothing;

    perform private.claim_pending_email_invites(new.id, new.email);
    return new;
end;
$$;

drop trigger if exists on_auth_user_created_abacatudo on auth.users;
create trigger on_auth_user_created_abacatudo
    after insert on auth.users
    for each row
    execute function private.handle_new_auth_user();

revoke all on function private.generate_code(text, integer) from public, anon, authenticated;
revoke all on function private.mask_email(text) from public, anon;
revoke all on function private.is_blocked_between(uuid, uuid) from public, anon;
revoke all on function private.are_friends(uuid) from public, anon;
revoke all on function private.is_group_member(uuid) from public, anon;
revoke all on function private.is_group_admin(uuid) from public, anon;
revoke all on function private.shares_group_with(uuid) from public, anon;
revoke all on function private.can_view_avatar_path(text) from public, anon;
revoke all on function private.emit_notification(uuid, text, uuid, uuid, text, text, jsonb) from public, anon, authenticated;
revoke all on function private.claim_pending_email_invites(uuid, text) from public, anon, authenticated;
revoke all on function private.handle_new_auth_user() from public, anon, authenticated;

grant execute on function private.is_blocked_between(uuid, uuid) to authenticated;
grant execute on function private.are_friends(uuid) to authenticated;
grant execute on function private.is_group_member(uuid) to authenticated;
grant execute on function private.is_group_admin(uuid) to authenticated;
grant execute on function private.shares_group_with(uuid) to authenticated;
grant execute on function private.can_view_avatar_path(text) to authenticated;

-- ============================================================================
-- 3. ROW LEVEL SECURITY (RLS) E PRIVILÉGIOS EXPLÍCITOS NAS 10 TABELAS
-- ============================================================================

revoke all on table
    public.social_profiles,
    public.blocked_users,
    public.friendships,
    public.friendship_requests,
    public.user_invites,
    public.groups,
    public.group_members,
    public.group_invites,
    public.shared_results,
    public.notifications
from public, anon, authenticated;

grant select, update on public.social_profiles to authenticated;
grant select on public.blocked_users to authenticated;
grant select on public.friendships to authenticated;
grant select on public.friendship_requests to authenticated;
grant select on public.user_invites to authenticated;
grant select on public.groups to authenticated;
grant select on public.group_members to authenticated;
grant select on public.group_invites to authenticated;
grant select, delete on public.shared_results to authenticated;
grant select, update, delete on public.notifications to authenticated;

alter table public.social_profiles enable row level security;
alter table public.blocked_users enable row level security;
alter table public.friendships enable row level security;
alter table public.friendship_requests enable row level security;
alter table public.user_invites enable row level security;
alter table public.groups enable row level security;
alter table public.group_members enable row level security;
alter table public.group_invites enable row level security;
alter table public.shared_results enable row level security;
alter table public.notifications enable row level security;

-- social_profiles
drop policy if exists social_profiles_select_visible on public.social_profiles;
create policy social_profiles_select_visible
    on public.social_profiles for select
    to authenticated
    using (
        user_id = (select auth.uid())
        or (select private.are_friends(user_id))
        or (select private.shares_group_with(user_id))
        or (
            not (select private.is_blocked_between((select auth.uid()), user_id))
            and exists (
                select 1 from public.friendship_requests fr
                where fr.status = 'pending'
                  and (
                      (fr.sender_id = (select auth.uid()) and fr.receiver_id = user_id)
                      or (fr.receiver_id = (select auth.uid()) and fr.sender_id = user_id)
                  )
            )
        )
        or (
            not (select private.is_blocked_between((select auth.uid()), user_id))
            and exists (
                select 1 from public.group_invites gi
                where gi.status = 'pending'
                  and gi.invitee_id = (select auth.uid())
                  and gi.inviter_id = user_id
            )
        )
    );

drop policy if exists social_profiles_update_own on public.social_profiles;
create policy social_profiles_update_own
    on public.social_profiles for update
    to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));

-- blocked_users
drop policy if exists blocked_users_select_own on public.blocked_users;
create policy blocked_users_select_own
    on public.blocked_users for select
    to authenticated
    using (blocker_id = (select auth.uid()));

-- friendships
drop policy if exists friendships_select_participant on public.friendships;
create policy friendships_select_participant
    on public.friendships for select
    to authenticated
    using ((select auth.uid()) in (user_low_id, user_high_id));

-- friendship_requests
drop policy if exists friendship_requests_select_participant on public.friendship_requests;
create policy friendship_requests_select_participant
    on public.friendship_requests for select
    to authenticated
    using ((select auth.uid()) in (sender_id, receiver_id));

-- user_invites
drop policy if exists user_invites_select_own on public.user_invites;
create policy user_invites_select_own
    on public.user_invites for select
    to authenticated
    using (inviter_id = (select auth.uid()));

-- groups (privados por padrão)
drop policy if exists groups_select_member_or_invited on public.groups;
create policy groups_select_member_or_invited
    on public.groups for select
    to authenticated
    using (
        (select private.is_group_member(id))
        or exists (
            select 1 from public.group_invites gi
            where gi.group_id = id
              and gi.invitee_id = (select auth.uid())
              and gi.status = 'pending'
        )
    );

-- group_members
drop policy if exists group_members_select_same_group on public.group_members;
create policy group_members_select_same_group
    on public.group_members for select
    to authenticated
    using ((select private.is_group_member(group_id)));

-- group_invites
drop policy if exists group_invites_select_involved on public.group_invites;
create policy group_invites_select_involved
    on public.group_invites for select
    to authenticated
    using (
        invitee_id = (select auth.uid())
        or inviter_id = (select auth.uid())
        or (select private.is_group_admin(group_id))
    );

-- shared_results (exige consentimento do dono + vínculo não bloqueado)
drop policy if exists shared_results_select_authorized on public.shared_results;
create policy shared_results_select_authorized
    on public.shared_results for select
    to authenticated
    using (
        user_id = (select auth.uid())
        or (
            exists (
                select 1 from public.social_profiles sp
                where sp.user_id = shared_results.user_id
                  and sp.share_results_enabled = true
            )
            and (
                (select private.are_friends(user_id))
                or (select private.shares_group_with(user_id))
            )
        )
    );

drop policy if exists shared_results_delete_own on public.shared_results;
create policy shared_results_delete_own
    on public.shared_results for delete
    to authenticated
    using (user_id = (select auth.uid()));

-- notifications
drop policy if exists notifications_select_own on public.notifications;
create policy notifications_select_own
    on public.notifications for select
    to authenticated
    using (user_id = (select auth.uid()));

drop policy if exists notifications_update_own on public.notifications;
create policy notifications_update_own
    on public.notifications for update
    to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));

drop policy if exists notifications_delete_own on public.notifications;
create policy notifications_delete_own
    on public.notifications for delete
    to authenticated
    using (user_id = (select auth.uid()));

-- ============================================================================
-- 4. FUNÇÕES RPC SEGURAS (SECURITY DEFINER + VALIDAÇÃO DE IDENTIDADE)
-- ============================================================================

create or replace function public.ensure_my_profile(p_display_name text default null)
returns public.social_profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_email text;
    v_name text;
    v_code text;
    v_profile public.social_profiles;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    select email into v_email from auth.users where id = v_uid;
    select * into v_profile from public.social_profiles where user_id = v_uid;

    if not found then
        v_name := nullif(trim(coalesce(p_display_name, '')), '');
        if v_name is null or char_length(v_name) < 2 then
            v_name := coalesce(nullif(split_part(coalesce(v_email, ''), '@', 1), ''), 'Participante');
        end if;
        v_name := left(trim(v_name), 50);

        loop
            v_code := private.generate_code('ABAC', 6);
            exit when not exists (select 1 from public.social_profiles where invite_code = v_code);
        end loop;

        insert into public.social_profiles (user_id, display_name, invite_code)
        values (v_uid, v_name, v_code)
        on conflict (user_id) do nothing;
    elsif p_display_name is not null and char_length(trim(p_display_name)) between 2 and 50 then
        update public.social_profiles
        set display_name = left(trim(p_display_name), 50),
            updated_at = now()
        where user_id = v_uid;
    end if;

    perform private.claim_pending_email_invites(v_uid, v_email);

    select * into v_profile from public.social_profiles where user_id = v_uid;
    return v_profile;
end;
$$;

create or replace function public.update_social_profile(
    p_display_name text,
    p_activity_status text,
    p_avatar_url text,
    p_share_results_enabled boolean,
    p_share_calories boolean,
    p_share_macros boolean,
    p_share_water boolean,
    p_share_body_metrics boolean,
    p_share_activity_status boolean,
    p_notification_prefs jsonb
)
returns public.social_profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_name text := left(trim(coalesce(p_display_name, '')), 50);
    v_clean_status text := left(trim(coalesce(p_activity_status, '')), 100);
    v_profile public.social_profiles;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if char_length(v_clean_name) < 2 then
        raise exception 'INVALID_DISPLAY_NAME' using errcode = '22023';
    end if;

    update public.social_profiles
    set display_name = v_clean_name,
        activity_status = v_clean_status,
        avatar_url = nullif(trim(coalesce(p_avatar_url, '')), ''),
        share_results_enabled = coalesce(p_share_results_enabled, share_results_enabled),
        share_calories = coalesce(p_share_calories, share_calories),
        share_macros = coalesce(p_share_macros, share_macros),
        share_water = coalesce(p_share_water, share_water),
        share_body_metrics = coalesce(p_share_body_metrics, share_body_metrics),
        share_activity_status = coalesce(p_share_activity_status, share_activity_status),
        notification_prefs = coalesce(p_notification_prefs, notification_prefs),
        last_active_at = now(),
        updated_at = now()
    where user_id = v_uid
    returning * into v_profile;

    -- Scrub imediato de resultados já sincronizados caso consentimentos sejam revogados
    update public.shared_results
    set kcal_consumed = case when v_profile.share_calories then kcal_consumed else null end,
        calorie_goal = case when v_profile.share_calories then calorie_goal else null end,
        calorie_goal_met = case when v_profile.share_calories then calorie_goal_met else null end,
        protein_consumed_g = case when v_profile.share_macros then protein_consumed_g else null end,
        protein_goal_g = case when v_profile.share_macros then protein_goal_g else null end,
        protein_goal_met = case when v_profile.share_macros then protein_goal_met else null end,
        carbs_consumed_g = case when v_profile.share_macros then carbs_consumed_g else null end,
        fat_consumed_g = case when v_profile.share_macros then fat_consumed_g else null end,
        fiber_consumed_g = case when v_profile.share_macros then fiber_consumed_g else null end,
        water_consumed_ml = case when v_profile.share_water then water_consumed_ml else null end,
        water_goal_ml = case when v_profile.share_water then water_goal_ml else null end,
        water_goal_met = case when v_profile.share_water then water_goal_met else null end,
        weight_delta_kg = case when v_profile.share_body_metrics then weight_delta_kg else null end,
        body_fat_percent = case when v_profile.share_body_metrics then body_fat_percent else null end,
        updated_at = now()
    where user_id = v_uid;

    return v_profile;
end;
$$;

create or replace function public.preview_invite_code(p_code text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_code text := upper(trim(coalesce(p_code, '')));
    v_target public.social_profiles;
    v_rel text := 'NONE';
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if v_code = '' then
        raise exception 'INVITE_NOT_FOUND' using errcode = 'P0002';
    end if;

    select * into v_target
    from public.social_profiles sp
    where upper(sp.invite_code) = v_code;

    if not found then
        raise exception 'INVITE_NOT_FOUND' using errcode = 'P0002';
    end if;

    if v_target.user_id <> v_uid and private.is_blocked_between(v_uid, v_target.user_id) then
        raise exception 'INVITE_NOT_FOUND' using errcode = 'P0002';
    end if;

    if v_target.user_id = v_uid then
        v_rel := 'SELF';
    elsif exists (
        select 1 from public.friendships f
        where f.user_low_id = least(v_uid, v_target.user_id)
          and f.user_high_id = greatest(v_uid, v_target.user_id)
    ) then
        v_rel := 'ALREADY_FRIENDS';
    elsif exists (
        select 1 from public.friendship_requests fr
        where fr.status = 'pending' and fr.sender_id = v_uid and fr.receiver_id = v_target.user_id
    ) then
        v_rel := 'PENDING_OUTGOING';
    elsif exists (
        select 1 from public.friendship_requests fr
        where fr.status = 'pending' and fr.sender_id = v_target.user_id and fr.receiver_id = v_uid
    ) then
        v_rel := 'PENDING_INCOMING';
    end if;

    return jsonb_build_object(
        'user_id', v_target.user_id,
        'display_name', v_target.display_name,
        'avatar_url', v_target.avatar_url,
        'activity_status', case when v_target.share_activity_status then v_target.activity_status else '' end,
        'relationship_state', v_rel
    );
end;
$$;

create or replace function public.request_friend_by_code(p_code text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_code text := upper(trim(coalesce(p_code, '')));
    v_target public.social_profiles;
    v_my_name text;
    v_inverse public.friendship_requests;
    v_req_id uuid;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    select * into v_target from public.social_profiles where upper(invite_code) = v_code;
    if not found then
        raise exception 'INVITE_NOT_FOUND' using errcode = 'P0002';
    end if;
    if v_target.user_id = v_uid then
        raise exception 'CANNOT_ADD_SELF' using errcode = '22023';
    end if;
    if private.is_blocked_between(v_uid, v_target.user_id) then
        raise exception 'USER_BLOCKED' using errcode = '42501';
    end if;
    if exists (
        select 1 from public.friendships
        where user_low_id = least(v_uid, v_target.user_id)
          and user_high_id = greatest(v_uid, v_target.user_id)
    ) then
        raise exception 'ALREADY_FRIENDS' using errcode = '23505';
    end if;

    select display_name into v_my_name from public.social_profiles where user_id = v_uid;

    -- Se o outro usuário já enviou solicitação, aceita mutuamente
    select * into v_inverse
    from public.friendship_requests
    where sender_id = v_target.user_id and receiver_id = v_uid and status = 'pending';

    if found then
        update public.friendship_requests
        set status = 'accepted', responded_at = now()
        where id = v_inverse.id;

        insert into public.friendships (user_low_id, user_high_id)
        values (least(v_uid, v_target.user_id), greatest(v_uid, v_target.user_id))
        on conflict do nothing;

        perform private.emit_notification(
            v_target.user_id,
            'friend_accepted',
            v_uid,
            null,
            'Solicitação aceita!',
            coalesce(v_my_name, 'Participante') || ' aceitou seu convite de amizade.',
            jsonb_build_object('friend_id', v_uid)
        );
        return jsonb_build_object('status', 'accepted', 'request_id', v_inverse.id);
    end if;

    if exists (
        select 1 from public.friendship_requests
        where sender_id = v_uid and receiver_id = v_target.user_id and status = 'pending'
    ) then
        raise exception 'REQUEST_ALREADY_PENDING' using errcode = '23505';
    end if;

    insert into public.friendship_requests (sender_id, receiver_id, source, status)
    values (v_uid, v_target.user_id, 'code', 'pending')
    returning id into v_req_id;

    perform private.emit_notification(
        v_target.user_id,
        'friend_request',
        v_uid,
        null,
        'Novo convite de amizade',
        coalesce(v_my_name, 'Participante') || ' quer acompanhar seus resultados.',
        jsonb_build_object('request_id', v_req_id, 'source', 'code')
    );

    return jsonb_build_object('status', 'pending', 'request_id', v_req_id);
end;
$$;

create or replace function public.request_or_invite_by_email(p_email text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_email text := lower(trim(coalesce(p_email, '')));
    v_masked text;
    v_hash text;
    v_target_uid uuid;
    v_my_name text;
    v_req_id uuid;
    v_token text;
    v_existing_invite public.user_invites;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if v_email !~* '^[A-Z0-9._%+\-]+@[A-Z0-9.\-]+\.[A-Z]{2,}$' then
        raise exception 'INVALID_EMAIL' using errcode = '22023';
    end if;

    v_masked := private.mask_email(v_email);
    v_hash := encode(extensions.digest(v_email, 'sha256'), 'hex');
    select display_name into v_my_name from public.social_profiles where user_id = v_uid;

    select au.id into v_target_uid
    from auth.users au
    where lower(au.email) = v_email
    limit 1;

    if v_target_uid = v_uid then
        raise exception 'CANNOT_ADD_SELF' using errcode = '22023';
    end if;

    -- Se bloqueado, não revelar status real nem permitir contato
    if v_target_uid is not null and private.is_blocked_between(v_uid, v_target_uid) then
        return jsonb_build_object(
            'outcome', 'invite_recorded',
            'masked_email', v_masked,
            'invite_token', null
        );
    end if;

    if v_target_uid is not null and exists (select 1 from public.social_profiles where user_id = v_target_uid) then
        if exists (
            select 1 from public.friendships
            where user_low_id = least(v_uid, v_target_uid)
              and user_high_id = greatest(v_uid, v_target_uid)
        ) then
            return jsonb_build_object('outcome', 'already_connected', 'masked_email', v_masked, 'invite_token', null);
        end if;

        if exists (
            select 1 from public.friendship_requests fr
            where fr.status = 'pending'
              and least(fr.sender_id, fr.receiver_id) = least(v_uid, v_target_uid)
              and greatest(fr.sender_id, fr.receiver_id) = greatest(v_uid, v_target_uid)
        ) then
            return jsonb_build_object('outcome', 'pending_exists', 'masked_email', v_masked, 'invite_token', null);
        end if;

        insert into public.friendship_requests (sender_id, receiver_id, source, status)
        values (v_uid, v_target_uid, 'email', 'pending')
        returning id into v_req_id;

        perform private.emit_notification(
            v_target_uid,
            'friend_request',
            v_uid,
            null,
            'Novo convite de amizade',
            coalesce(v_my_name, 'Participante') || ' enviou uma solicitação de amizade para você.',
            jsonb_build_object('request_id', v_req_id, 'source', 'email')
        );

        return jsonb_build_object('outcome', 'request_sent', 'masked_email', v_masked, 'invite_token', null);
    end if;

    select * into v_existing_invite
    from public.user_invites ui
    where ui.inviter_id = v_uid
      and ui.invited_email_hash = v_hash
      and ui.status = 'pending'
      and ui.expires_at > now()
    limit 1;

    if found then
        return jsonb_build_object(
            'outcome', 'invite_recorded',
            'masked_email', v_existing_invite.invited_email_masked,
            'invite_token', v_existing_invite.invite_token
        );
    end if;

    loop
        v_token := private.generate_code('CONV', 8);
        exit when not exists (select 1 from public.user_invites where invite_token = v_token);
    end loop;

    insert into public.user_invites (inviter_id, invited_email_hash, invited_email_masked, invite_token, status)
    values (v_uid, v_hash, v_masked, v_token, 'pending');

    return jsonb_build_object(
        'outcome', 'invite_recorded',
        'masked_email', v_masked,
        'invite_token', v_token
    );
end;
$$;

create or replace function public.respond_friend_request(p_request_id uuid, p_accept boolean)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_req public.friendship_requests;
    v_my_name text;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    select * into v_req from public.friendship_requests where id = p_request_id;
    if not found then
        raise exception 'REQUEST_NOT_FOUND' using errcode = 'P0002';
    end if;
    if v_req.status <> 'pending' then
        return;
    end if;

    if v_req.sender_id = v_uid and not p_accept then
        update public.friendship_requests
        set status = 'canceled', responded_at = now()
        where id = p_request_id;
        return;
    end if;

    if v_req.receiver_id <> v_uid then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;

    if p_accept then
        if private.is_blocked_between(v_req.sender_id, v_req.receiver_id) then
            raise exception 'USER_BLOCKED' using errcode = '42501';
        end if;
        update public.friendship_requests
        set status = 'accepted', responded_at = now()
        where id = p_request_id;

        insert into public.friendships (user_low_id, user_high_id)
        values (least(v_req.sender_id, v_req.receiver_id), greatest(v_req.sender_id, v_req.receiver_id))
        on conflict do nothing;

        select display_name into v_my_name from public.social_profiles where user_id = v_uid;
        perform private.emit_notification(
            v_req.sender_id,
            'friend_accepted',
            v_uid,
            null,
            'Amizade confirmada',
            coalesce(v_my_name, 'Participante') || ' aceitou sua solicitação de amizade.',
            jsonb_build_object('friend_id', v_uid)
        );
    else
        update public.friendship_requests
        set status = 'declined', responded_at = now()
        where id = p_request_id;
    end if;
end;
$$;

create or replace function public.remove_friend(p_friend_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    delete from public.friendships
    where user_low_id = least(v_uid, p_friend_user_id)
      and user_high_id = greatest(v_uid, p_friend_user_id);
end;
$$;

create or replace function public.block_user(p_target_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if p_target_user_id = v_uid then
        raise exception 'CANNOT_BLOCK_SELF' using errcode = '22023';
    end if;

    insert into public.blocked_users (blocker_id, blocked_id)
    values (v_uid, p_target_user_id)
    on conflict do nothing;

    delete from public.friendships
    where user_low_id = least(v_uid, p_target_user_id)
      and user_high_id = greatest(v_uid, p_target_user_id);

    update public.friendship_requests
    set status = 'canceled', responded_at = now()
    where status = 'pending'
      and least(sender_id, receiver_id) = least(v_uid, p_target_user_id)
      and greatest(sender_id, receiver_id) = greatest(v_uid, p_target_user_id);

    update public.group_invites
    set status = 'canceled', responded_at = now()
    where status = 'pending'
      and ((inviter_id = v_uid and invitee_id = p_target_user_id)
        or (inviter_id = p_target_user_id and invitee_id = v_uid));
end;
$$;

create or replace function public.unblock_user(p_target_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    delete from public.blocked_users
    where blocker_id = v_uid and blocked_id = p_target_user_id;
end;
$$;

create or replace function public.cancel_user_invite(p_invite_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    update public.user_invites
    set status = 'canceled'
    where id = p_invite_id and inviter_id = v_uid and status = 'pending';
end;
$$;

create or replace function public.create_group(
    p_name text,
    p_description text default '',
    p_icon_key text default 'avocado',
    p_image_url text default null
)
returns public.groups
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_code text;
    v_group public.groups;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    perform public.ensure_my_profile(null);

    loop
        v_code := private.generate_code('GRP', 6);
        exit when not exists (select 1 from public.groups where invite_code = v_code);
    end loop;

    insert into public.groups (name, description, icon_key, image_url, invite_code, is_private, created_by)
    values (
        left(trim(coalesce(p_name, '')), 60),
        left(trim(coalesce(p_description, '')), 240),
        coalesce(nullif(trim(p_icon_key), ''), 'avocado'),
        nullif(trim(coalesce(p_image_url, '')), ''),
        v_code,
        true,
        v_uid
    )
    returning * into v_group;

    insert into public.group_members (group_id, user_id, role)
    values (v_group.id, v_uid, 'owner');

    return v_group;
end;
$$;

create or replace function public.update_group(
    p_group_id uuid,
    p_name text,
    p_description text,
    p_icon_key text,
    p_image_url text
)
returns public.groups
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_group public.groups;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if not private.is_group_admin(p_group_id) then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;

    update public.groups
    set name = left(trim(coalesce(p_name, '')), 60),
        description = left(trim(coalesce(p_description, '')), 240),
        icon_key = coalesce(nullif(trim(p_icon_key), ''), icon_key),
        image_url = nullif(trim(coalesce(p_image_url, '')), ''),
        updated_at = now()
    where id = p_group_id
    returning * into v_group;

    return v_group;
end;
$$;

create or replace function public.join_group_by_code(p_code text)
returns public.groups
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_code text := upper(trim(coalesce(p_code, '')));
    v_group public.groups;
    v_my_name text;
    v_member record;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    perform public.ensure_my_profile(null);

    select * into v_group from public.groups where upper(invite_code) = v_code;
    if not found then
        raise exception 'GROUP_NOT_FOUND' using errcode = 'P0002';
    end if;

    if exists (select 1 from public.group_members where group_id = v_group.id and user_id = v_uid) then
        raise exception 'ALREADY_IN_GROUP' using errcode = '23505';
    end if;

    insert into public.group_members (group_id, user_id, role)
    values (v_group.id, v_uid, 'member');

    update public.group_invites
    set status = 'accepted', responded_at = now()
    where group_id = v_group.id and invitee_id = v_uid and status = 'pending';

    select display_name into v_my_name from public.social_profiles where user_id = v_uid;
    for v_member in
        select user_id from public.group_members where group_id = v_group.id and user_id <> v_uid
    loop
        perform private.emit_notification(
            v_member.user_id,
            'group_member_joined',
            v_uid,
            v_group.id,
            'Novo participante no grupo',
            coalesce(v_my_name, 'Participante') || ' entrou em "' || v_group.name || '".',
            jsonb_build_object('group_id', v_group.id)
        );
    end loop;

    return v_group;
end;
$$;

create or replace function public.invite_friend_to_group(p_group_id uuid, p_friend_user_id uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_name text;
    v_my_name text;
    v_inv_id uuid;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if not private.is_group_admin(p_group_id) then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;
    if not private.are_friends(p_friend_user_id) then
        raise exception 'NOT_FRIENDS' using errcode = '42501';
    end if;
    if exists (select 1 from public.group_members where group_id = p_group_id and user_id = p_friend_user_id) then
        raise exception 'ALREADY_IN_GROUP' using errcode = '23505';
    end if;
    if exists (select 1 from public.group_invites where group_id = p_group_id and invitee_id = p_friend_user_id and status = 'pending') then
        raise exception 'INVITE_ALREADY_PENDING' using errcode = '23505';
    end if;

    select name into v_group_name from public.groups where id = p_group_id;
    select display_name into v_my_name from public.social_profiles where user_id = v_uid;

    insert into public.group_invites (group_id, inviter_id, invitee_id, status)
    values (p_group_id, v_uid, p_friend_user_id, 'pending')
    returning id into v_inv_id;

    perform private.emit_notification(
        p_friend_user_id,
        'group_invite',
        v_uid,
        p_group_id,
        'Convite para grupo privado',
        coalesce(v_my_name, 'Um amigo') || ' convidou você para o grupo "' || coalesce(v_group_name, '') || '".',
        jsonb_build_object('invite_id', v_inv_id, 'group_id', p_group_id)
    );

    return v_inv_id;
end;
$$;

create or replace function public.respond_group_invite(p_invite_id uuid, p_accept boolean)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_inv public.group_invites;
    v_group_name text;
    v_my_name text;
    v_member record;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    select * into v_inv from public.group_invites where id = p_invite_id;
    if not found then
        raise exception 'INVITE_NOT_FOUND' using errcode = 'P0002';
    end if;
    if v_inv.invitee_id <> v_uid then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;
    if v_inv.status <> 'pending' then
        return;
    end if;

    if p_accept then
        update public.group_invites
        set status = 'accepted', responded_at = now()
        where id = p_invite_id;

        insert into public.group_members (group_id, user_id, role)
        values (v_inv.group_id, v_uid, 'member')
        on conflict do nothing;

        select name into v_group_name from public.groups where id = v_inv.group_id;
        select display_name into v_my_name from public.social_profiles where user_id = v_uid;

        for v_member in
            select user_id from public.group_members where group_id = v_inv.group_id and user_id <> v_uid
        loop
            perform private.emit_notification(
                v_member.user_id,
                'group_member_joined',
                v_uid,
                v_inv.group_id,
                'Novo participante no grupo',
                coalesce(v_my_name, 'Participante') || ' aceitou o convite e entrou em "' || coalesce(v_group_name, '') || '".',
                jsonb_build_object('group_id', v_inv.group_id)
            );
        end loop;
    else
        update public.group_invites
        set status = 'declined', responded_at = now()
        where id = p_invite_id;
    end if;
end;
$$;

create or replace function public.update_group_member_role(
    p_group_id uuid,
    p_target_user_id uuid,
    p_role text
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_my_role text;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if p_role not in ('owner', 'admin', 'member') then
        raise exception 'INVALID_ROLE' using errcode = '22023';
    end if;
    if p_target_user_id = v_uid then
        raise exception 'CANNOT_CHANGE_OWN_ROLE' using errcode = '22023';
    end if;

    select role into v_my_role
    from public.group_members
    where group_id = p_group_id and user_id = v_uid;

    if v_my_role <> 'owner' then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;

    if p_role = 'owner' then
        update public.group_members set role = 'admin' where group_id = p_group_id and user_id = v_uid;
    end if;

    update public.group_members
    set role = p_role
    where group_id = p_group_id and user_id = p_target_user_id;
end;
$$;

create or replace function public.remove_group_member(p_group_id uuid, p_target_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_my_role text;
    v_target_role text;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;
    if p_target_user_id = v_uid then
        perform public.leave_group(p_group_id);
        return;
    end if;

    select role into v_my_role from public.group_members where group_id = p_group_id and user_id = v_uid;
    select role into v_target_role from public.group_members where group_id = p_group_id and user_id = p_target_user_id;

    if v_my_role is null or v_target_role is null then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;
    if v_target_role = 'owner' then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;
    if v_my_role = 'member' then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;
    if v_my_role = 'admin' and v_target_role <> 'member' then
        raise exception 'FORBIDDEN' using errcode = '42501';
    end if;

    delete from public.group_members where group_id = p_group_id and user_id = p_target_user_id;
end;
$$;

create or replace function public.leave_group(p_group_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_my_role text;
    v_next_owner uuid;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    select role into v_my_role from public.group_members where group_id = p_group_id and user_id = v_uid;
    if not found then
        return;
    end if;

    delete from public.group_members where group_id = p_group_id and user_id = v_uid;

    if v_my_role = 'owner' then
        select user_id into v_next_owner
        from public.group_members
        where group_id = p_group_id
        order by case when role = 'admin' then 0 else 1 end, joined_at asc
        limit 1;

        if v_next_owner is not null then
            update public.group_members set role = 'owner' where group_id = p_group_id and user_id = v_next_owner;
            update public.groups set created_by = v_next_owner, updated_at = now() where id = p_group_id;
        else
            delete from public.groups where id = p_group_id;
        end if;
    elsif not exists (select 1 from public.group_members where group_id = p_group_id) then
        delete from public.groups where id = p_group_id;
    end if;
end;
$$;

create or replace function public.upsert_shared_result(
    p_result_date date,
    p_kcal_consumed integer,
    p_calorie_goal integer,
    p_protein_consumed_g real,
    p_protein_goal_g integer,
    p_carbs_consumed_g real,
    p_fat_consumed_g real,
    p_fiber_consumed_g real,
    p_water_consumed_ml integer,
    p_water_goal_ml integer,
    p_meal_entry_count integer,
    p_weight_delta_kg real,
    p_body_fat_percent real
)
returns public.shared_results
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_profile public.social_profiles;
    v_cal_met boolean := null;
    v_prot_met boolean := null;
    v_water_met boolean := null;
    v_met_count integer := 0;
    v_eval_count integer := 0;
    v_adherence real := null;
    v_kcal integer;
    v_cal_goal integer;
    v_prot real;
    v_prot_goal integer;
    v_carbs real;
    v_fat real;
    v_fiber real;
    v_water integer;
    v_water_goal integer;
    v_weight_delta real;
    v_body_fat real;
    v_row public.shared_results;
    v_friend record;
    v_grp record;
    v_prev_leader uuid;
    v_new_leader uuid;
    v_new_leader_name text;
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    select * into v_profile from public.social_profiles where user_id = v_uid;
    if not found then
        v_profile := public.ensure_my_profile(null);
    end if;

    if not v_profile.share_results_enabled then
        delete from public.shared_results where user_id = v_uid and result_date = p_result_date;
        return null;
    end if;

    v_kcal := case when v_profile.share_calories then p_kcal_consumed else null end;
    v_cal_goal := case when v_profile.share_calories then p_calorie_goal else null end;
    v_prot := case when v_profile.share_macros then p_protein_consumed_g else null end;
    v_prot_goal := case when v_profile.share_macros then p_protein_goal_g else null end;
    v_carbs := case when v_profile.share_macros then p_carbs_consumed_g else null end;
    v_fat := case when v_profile.share_macros then p_fat_consumed_g else null end;
    v_fiber := case when v_profile.share_macros then p_fiber_consumed_g else null end;
    v_water := case when v_profile.share_water then p_water_consumed_ml else null end;
    v_water_goal := case when v_profile.share_water then p_water_goal_ml else null end;
    v_weight_delta := case when v_profile.share_body_metrics then p_weight_delta_kg else null end;
    v_body_fat := case when v_profile.share_body_metrics then p_body_fat_percent else null end;

    if v_kcal is not null and v_cal_goal is not null and coalesce(p_meal_entry_count, 0) > 0 then
        v_eval_count := v_eval_count + 1;
        v_cal_met := v_kcal between round(v_cal_goal * 0.60)::integer and round(v_cal_goal * 1.05)::integer;
        if v_cal_met then v_met_count := v_met_count + 1; end if;
    end if;

    if v_prot is not null and v_prot_goal is not null and coalesce(p_meal_entry_count, 0) > 0 then
        v_eval_count := v_eval_count + 1;
        v_prot_met := v_prot >= (v_prot_goal * 0.90);
        if v_prot_met then v_met_count := v_met_count + 1; end if;
    end if;

    if v_water is not null and v_water_goal is not null and v_water > 0 then
        v_eval_count := v_eval_count + 1;
        v_water_met := v_water >= v_water_goal;
        if v_water_met then v_met_count := v_met_count + 1; end if;
    end if;

    if v_eval_count > 0 then
        v_adherence := (v_met_count::real * 100.0) / v_eval_count::real;
    end if;

    insert into public.shared_results (
        user_id, result_date,
        kcal_consumed, calorie_goal, calorie_goal_met,
        protein_consumed_g, protein_goal_g, protein_goal_met,
        carbs_consumed_g, fat_consumed_g, fiber_consumed_g,
        water_consumed_ml, water_goal_ml, water_goal_met,
        meal_entry_count, weight_delta_kg, body_fat_percent,
        adherence_percent, goals_met_count, goals_evaluated_count, updated_at
    ) values (
        v_uid, p_result_date,
        v_kcal, v_cal_goal, v_cal_met,
        v_prot, v_prot_goal, v_prot_met,
        v_carbs, v_fat, v_fiber,
        v_water, v_water_goal, v_water_met,
        coalesce(p_meal_entry_count, 0), v_weight_delta, v_body_fat,
        v_adherence, v_met_count, v_eval_count, now()
    )
    on conflict (user_id, result_date) do update set
        kcal_consumed = excluded.kcal_consumed,
        calorie_goal = excluded.calorie_goal,
        calorie_goal_met = excluded.calorie_goal_met,
        protein_consumed_g = excluded.protein_consumed_g,
        protein_goal_g = excluded.protein_goal_g,
        protein_goal_met = excluded.protein_goal_met,
        carbs_consumed_g = excluded.carbs_consumed_g,
        fat_consumed_g = excluded.fat_consumed_g,
        fiber_consumed_g = excluded.fiber_consumed_g,
        water_consumed_ml = excluded.water_consumed_ml,
        water_goal_ml = excluded.water_goal_ml,
        water_goal_met = excluded.water_goal_met,
        meal_entry_count = excluded.meal_entry_count,
        weight_delta_kg = excluded.weight_delta_kg,
        body_fat_percent = excluded.body_fat_percent,
        adherence_percent = excluded.adherence_percent,
        goals_met_count = excluded.goals_met_count,
        goals_evaluated_count = excluded.goals_evaluated_count,
        updated_at = now()
    returning * into v_row;

    -- Atualiza atividade do perfil
    update public.social_profiles set last_active_at = now(), updated_at = now() where user_id = v_uid;

    -- Notifica amigos apenas 1x por dia para resultado do usuário atual (evita spam em múltiplos lançamentos)
    if p_result_date >= current_date - 1 then
        for v_friend in
            select case when f.user_low_id = v_uid then f.user_high_id else f.user_low_id end as friend_id
            from public.friendships f
            where v_uid in (f.user_low_id, f.user_high_id)
        loop
            if not exists (
                select 1 from public.notifications n
                where n.user_id = v_friend.friend_id
                  and n.type = 'friend_result'
                  and n.actor_id = v_uid
                  and (n.metadata ->> 'result_date') = p_result_date::text
            ) then
                perform private.emit_notification(
                    v_friend.friend_id,
                    'friend_result',
                    v_uid,
                    null,
                    v_profile.display_name || ' registrou resultados',
                    'Novo registro atualizado em ' || to_char(p_result_date, 'DD/MM') || '.',
                    jsonb_build_object('result_date', p_result_date::text)
                );
            end if;
        end loop;

        -- Detecta mudança de liderança semanal nos grupos do usuário
        for v_grp in
            select g.id, g.name
            from public.groups g
            join public.group_members gm on gm.group_id = g.id
            where gm.user_id = v_uid
        loop
            select sr.user_id into v_new_leader
            from public.group_members gm
            join public.shared_results sr on sr.user_id = gm.user_id
            where gm.group_id = v_grp.id
              and sr.result_date >= current_date - 6
            group by sr.user_id
            order by sum(sr.goals_met_count) desc, avg(coalesce(sr.adherence_percent, 0)) desc, count(*) desc
            limit 1;

            if v_new_leader = v_uid then
                select (n.metadata ->> 'leader_id')::uuid into v_prev_leader
                from public.notifications n
                where n.group_id = v_grp.id and n.type = 'ranking_changed'
                order by n.created_at desc
                limit 1;

                if v_prev_leader is distinct from v_uid then
                    v_new_leader_name := v_profile.display_name;
                    for v_friend in
                        select user_id from public.group_members where group_id = v_grp.id and user_id <> v_uid
                    loop
                        perform private.emit_notification(
                            v_friend.user_id,
                            'ranking_changed',
                            v_uid,
                            v_grp.id,
                            'Ranking atualizado em "' || v_grp.name || '"',
                            v_new_leader_name || ' assumiu a liderança semanal do grupo.',
                            jsonb_build_object('leader_id', v_uid, 'group_id', v_grp.id)
                        );
                    end loop;
                end if;
            end if;
        end loop;
    end if;

    return v_row;
end;
$$;

create or replace function public.mark_notifications_read(p_notification_ids uuid[] default null)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'NOT_AUTHENTICATED' using errcode = '42501';
    end if;

    if p_notification_ids is null then
        update public.notifications
        set is_read = true
        where user_id = v_uid and is_read = false;
    else
        update public.notifications
        set is_read = true
        where user_id = v_uid and id = any(p_notification_ids);
    end if;
end;
$$;

revoke all on function public.ensure_my_profile(text) from public, anon;
revoke all on function public.update_social_profile(text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, jsonb) from public, anon;
revoke all on function public.preview_invite_code(text) from public, anon;
revoke all on function public.request_friend_by_code(text) from public, anon;
revoke all on function public.request_or_invite_by_email(text) from public, anon;
revoke all on function public.respond_friend_request(uuid, boolean) from public, anon;
revoke all on function public.remove_friend(uuid) from public, anon;
revoke all on function public.block_user(uuid) from public, anon;
revoke all on function public.unblock_user(uuid) from public, anon;
revoke all on function public.cancel_user_invite(uuid) from public, anon;
revoke all on function public.create_group(text, text, text, text) from public, anon;
revoke all on function public.update_group(uuid, text, text, text, text) from public, anon;
revoke all on function public.join_group_by_code(text) from public, anon;
revoke all on function public.invite_friend_to_group(uuid, uuid) from public, anon;
revoke all on function public.respond_group_invite(uuid, boolean) from public, anon;
revoke all on function public.update_group_member_role(uuid, uuid, text) from public, anon;
revoke all on function public.remove_group_member(uuid, uuid) from public, anon;
revoke all on function public.leave_group(uuid) from public, anon;
revoke all on function public.upsert_shared_result(date, integer, integer, real, integer, real, real, real, integer, integer, integer, real, real) from public, anon;
revoke all on function public.mark_notifications_read(uuid[]) from public, anon;

grant execute on function public.ensure_my_profile(text) to authenticated;
grant execute on function public.update_social_profile(text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, jsonb) to authenticated;
grant execute on function public.preview_invite_code(text) to authenticated;
grant execute on function public.request_friend_by_code(text) to authenticated;
grant execute on function public.request_or_invite_by_email(text) to authenticated;
grant execute on function public.respond_friend_request(uuid, boolean) to authenticated;
grant execute on function public.remove_friend(uuid) to authenticated;
grant execute on function public.block_user(uuid) to authenticated;
grant execute on function public.unblock_user(uuid) to authenticated;
grant execute on function public.cancel_user_invite(uuid) to authenticated;
grant execute on function public.create_group(text, text, text, text) to authenticated;
grant execute on function public.update_group(uuid, text, text, text, text) to authenticated;
grant execute on function public.join_group_by_code(text) to authenticated;
grant execute on function public.invite_friend_to_group(uuid, uuid) to authenticated;
grant execute on function public.respond_group_invite(uuid, boolean) to authenticated;
grant execute on function public.update_group_member_role(uuid, uuid, text) to authenticated;
grant execute on function public.remove_group_member(uuid, uuid) to authenticated;
grant execute on function public.leave_group(uuid) to authenticated;
grant execute on function public.upsert_shared_result(date, integer, integer, real, integer, real, real, real, integer, integer, integer, real, real) to authenticated;
grant execute on function public.mark_notifications_read(uuid[]) to authenticated;

-- ============================================================================
-- 5. SUPABASE REALTIME PUBLICATION
-- ============================================================================

do $$
declare
    v_table text;
begin
    foreach v_table in array array[
        'social_profiles',
        'friendships',
        'friendship_requests',
        'groups',
        'group_members',
        'group_invites',
        'shared_results',
        'notifications'
    ] loop
        begin
            execute format('alter publication supabase_realtime add table public.%I', v_table);
        exception
            when duplicate_object then null;
            when undefined_object then null;
        end;
    end loop;
end;
$$;

-- ============================================================================
-- 6. STORAGE BUCKET PRIVADO PARA AVATARES DE USUÁRIOS E GRUPOS
-- ============================================================================

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
    'avatars',
    'avatars',
    false,
    2097152,
    array['image/jpeg', 'image/png', 'image/webp']
)
on conflict (id) do update set
    public = excluded.public,
    file_size_limit = excluded.file_size_limit,
    allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists avatars_select_authorized on storage.objects;
create policy avatars_select_authorized
    on storage.objects for select
    to authenticated
    using (
        bucket_id = 'avatars'
        and (select private.can_view_avatar_path(name))
    );

drop policy if exists avatars_insert_owner_or_admin on storage.objects;
create policy avatars_insert_owner_or_admin
    on storage.objects for insert
    to authenticated
    with check (
        bucket_id = 'avatars'
        and (
            name = ('users/' || (select auth.uid())::text || '.jpg')
            or (
                split_part(name, '/', 1) = 'groups'
                and (select private.is_group_admin(nullif(split_part(split_part(name, '/', 2), '.', 1), '')::uuid))
            )
        )
    );

drop policy if exists avatars_update_owner_or_admin on storage.objects;
create policy avatars_update_owner_or_admin
    on storage.objects for update
    to authenticated
    using (
        bucket_id = 'avatars'
        and (
            name = ('users/' || (select auth.uid())::text || '.jpg')
            or (
                split_part(name, '/', 1) = 'groups'
                and (select private.is_group_admin(nullif(split_part(split_part(name, '/', 2), '.', 1), '')::uuid))
            )
        )
    )
    with check (
        bucket_id = 'avatars'
        and (
            name = ('users/' || (select auth.uid())::text || '.jpg')
            or (
                split_part(name, '/', 1) = 'groups'
                and (select private.is_group_admin(nullif(split_part(split_part(name, '/', 2), '.', 1), '')::uuid))
            )
        )
    );

drop policy if exists avatars_delete_owner_or_admin on storage.objects;
create policy avatars_delete_owner_or_admin
    on storage.objects for delete
    to authenticated
    using (
        bucket_id = 'avatars'
        and (
            name = ('users/' || (select auth.uid())::text || '.jpg')
            or (
                split_part(name, '/', 1) = 'groups'
                and (select private.is_group_admin(nullif(split_part(split_part(name, '/', 2), '.', 1), '')::uuid))
            )
        )
    );
