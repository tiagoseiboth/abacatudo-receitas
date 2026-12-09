-- =============================================================================
-- Abacatudo Receitas - Agenda de Treinos, Check-in por Foto e Desafios GymBro
-- Migration aditiva sobre 20261208200000_friends_and_groups.sql
-- =============================================================================

-- ---------------------------------------------------------------------------
-- 1. Tabelas Principais + Índices
-- ---------------------------------------------------------------------------

create table if not exists public.workout_schedules (
    user_id uuid primary key references public.social_profiles (user_id) on delete cascade,
    planned_weekdays integer[] not null default array[1, 3, 5],
    weekly_goal integer not null default 3 check (weekly_goal between 1 and 7),
    reminder_enabled boolean not null default false,
    reminder_time text not null default '18:00' check (reminder_time ~ '^\d{2}:\d{2}$'),
    share_schedule_with_groups boolean not null default true,
    updated_at timestamptz not null default now()
);

create table if not exists public.workout_schedule_overrides (
    user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    target_date date not null,
    status text not null check (status in ('planned', 'rest', 'skipped')),
    updated_at timestamptz not null default now(),
    primary key (user_id, target_date)
);

create index if not exists idx_workout_schedule_overrides_date
    on public.workout_schedule_overrides (target_date);

create table if not exists public.workout_checkins (
    id uuid primary key,
    user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    workout_date date not null,
    category text not null check (category in ('strength', 'cardio', 'running', 'sport', 'mobility', 'other')),
    duration_min integer check (duration_min is null or (duration_min between 1 and 600)),
    caption text not null default '' check (char_length(caption) <= 240),
    photo_path text not null,
    photo_source text not null check (photo_source in ('camera', 'gallery')),
    exif_taken_at text,
    is_retroactive boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists idx_workout_checkins_user_date
    on public.workout_checkins (user_id, workout_date desc);

create table if not exists public.workout_checkin_groups (
    checkin_id uuid not null references public.workout_checkins (id) on delete cascade,
    group_id uuid not null references public.groups (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (checkin_id, group_id)
);

create index if not exists idx_workout_checkin_groups_group
    on public.workout_checkin_groups (group_id, created_at desc);

create table if not exists public.group_challenges (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups (id) on delete cascade,
    created_by uuid not null references public.social_profiles (user_id) on delete cascade,
    title text not null check (char_length(trim(title)) between 2 and 80),
    target_count integer not null check (target_count between 1 and 365),
    count_mode text not null default 'unique_days' check (count_mode in ('unique_days', 'total_checkins')),
    start_date date not null,
    end_date date not null,
    status text not null default 'active' check (status in ('active', 'completed', 'cancelled')),
    created_at timestamptz not null default now(),
    check (end_date >= start_date)
);

create index if not exists idx_group_challenges_group
    on public.group_challenges (group_id, created_at desc);

create table if not exists public.workout_meetups (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups (id) on delete cascade,
    creator_id uuid not null references public.social_profiles (user_id) on delete cascade,
    title text not null check (char_length(trim(title)) between 2 and 80),
    scheduled_date date not null,
    scheduled_time text not null check (scheduled_time ~ '^\d{2}:\d{2}$'),
    location_note text not null default '' check (char_length(location_note) <= 120),
    created_at timestamptz not null default now()
);

create index if not exists idx_workout_meetups_group_date
    on public.workout_meetups (group_id, scheduled_date asc);

create table if not exists public.workout_meetup_rsvps (
    meetup_id uuid not null references public.workout_meetups (id) on delete cascade,
    user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    status text not null default 'pending' check (status in ('pending', 'going', 'declined')),
    responded_at timestamptz not null default now(),
    primary key (meetup_id, user_id)
);

create index if not exists idx_workout_meetup_rsvps_user
    on public.workout_meetup_rsvps (user_id);

create table if not exists public.workout_nudges (
    id uuid primary key default gen_random_uuid(),
    sender_id uuid not null references public.social_profiles (user_id) on delete cascade,
    target_user_id uuid not null references public.social_profiles (user_id) on delete cascade,
    group_id uuid not null references public.groups (id) on delete cascade,
    nudge_date date not null,
    created_at timestamptz not null default now(),
    check (sender_id <> target_user_id),
    unique (sender_id, target_user_id, group_id, nudge_date)
);

create index if not exists idx_workout_nudges_group_date
    on public.workout_nudges (group_id, nudge_date desc);

-- Ampliar constraint de tipos em public.notifications de forma idempotente
do $$
declare
    v_constraint record;
begin
    for v_constraint in
        select c.conname
        from pg_constraint c
        join pg_class t on t.oid = c.conrelid
        join pg_namespace n on n.oid = t.relnamespace
        where n.nspname = 'public'
          and t.relname = 'notifications'
          and c.contype = 'c'
          and pg_get_constraintdef(c.oid) ilike '%type%'
    loop
        execute format('alter table public.notifications drop constraint if exists %I', v_constraint.conname);
    end loop;

    alter table public.notifications
        add constraint notifications_type_check check (type in (
            'friend_request',
            'friend_accepted',
            'group_invite',
            'group_member_joined',
            'friend_result',
            'ranking_changed',
            'workout_checkin',
            'workout_nudge',
            'meetup_invite',
            'meetup_response',
            'challenge_created'
        ));
end;
$$;

-- ---------------------------------------------------------------------------
-- 2. Helpers Privados (schema private) + Trigger de Saída de Grupo
-- ---------------------------------------------------------------------------

create or replace function private.can_view_checkin(p_checkin_id uuid)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_owner uuid;
begin
    if v_uid is null or p_checkin_id is null then
        return false;
    end if;

    select wc.user_id into v_owner
    from public.workout_checkins wc
    where wc.id = p_checkin_id;

    if v_owner is null then
        return false;
    end if;

    if v_owner = v_uid then
        return true;
    end if;

    if private.is_blocked_between(v_uid, v_owner) then
        return false;
    end if;

    return exists (
        select 1
        from public.workout_checkin_groups wcg
        where wcg.checkin_id = p_checkin_id
          and private.is_group_member(wcg.group_id)
    );
end;
$$;

create or replace function private.can_view_checkin_photo(p_object_name text)
returns boolean
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_owner_part text;
    v_file_part text;
    v_checkin_part text;
    v_owner_id uuid;
    v_checkin_id uuid;
begin
    if v_uid is null or p_object_name is null then
        return false;
    end if;

    v_owner_part := split_part(p_object_name, '/', 1);
    v_file_part := split_part(p_object_name, '/', 2);
    if v_owner_part = '' or v_file_part = '' or split_part(p_object_name, '/', 3) <> '' then
        return false;
    end if;
    if v_file_part !~* '\.jpg$' then
        return false;
    end if;

    v_checkin_part := regexp_replace(v_file_part, '\.jpg$', '', 'i');

    begin
        v_owner_id := v_owner_part::uuid;
        v_checkin_id := v_checkin_part::uuid;
    exception when invalid_text_representation then
        return false;
    end;

    if v_owner_id = v_uid then
        return true;
    end if;

    return private.can_view_checkin(v_checkin_id);
end;
$$;

create or replace function private.unlink_departed_member_checkins()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    delete from public.workout_checkin_groups wcg
    using public.workout_checkins wc
    where wcg.checkin_id = wc.id
      and wcg.group_id = old.group_id
      and wc.user_id = old.user_id;
    return old;
end;
$$;

drop trigger if exists trg_unlink_departed_member_checkins on public.group_members;
create trigger trg_unlink_departed_member_checkins
    after delete on public.group_members
    for each row
    execute function private.unlink_departed_member_checkins();

-- ---------------------------------------------------------------------------
-- 3. Row Level Security & Privilégios
-- ---------------------------------------------------------------------------

alter table public.workout_schedules enable row level security;
alter table public.workout_schedule_overrides enable row level security;
alter table public.workout_checkins enable row level security;
alter table public.workout_checkin_groups enable row level security;
alter table public.group_challenges enable row level security;
alter table public.workout_meetups enable row level security;
alter table public.workout_meetup_rsvps enable row level security;
alter table public.workout_nudges enable row level security;

revoke all on public.workout_schedules from public, anon;
revoke all on public.workout_schedule_overrides from public, anon;
revoke all on public.workout_checkins from public, anon;
revoke all on public.workout_checkin_groups from public, anon;
revoke all on public.group_challenges from public, anon;
revoke all on public.workout_meetups from public, anon;
revoke all on public.workout_meetup_rsvps from public, anon;
revoke all on public.workout_nudges from public, anon;

grant select on public.workout_schedules to authenticated;
grant select on public.workout_schedule_overrides to authenticated;
grant select on public.workout_checkins to authenticated;
grant select on public.workout_checkin_groups to authenticated;
grant select on public.group_challenges to authenticated;
grant select on public.workout_meetups to authenticated;
grant select on public.workout_meetup_rsvps to authenticated;
grant select on public.workout_nudges to authenticated;

drop policy if exists workout_schedules_select on public.workout_schedules;
create policy workout_schedules_select
    on public.workout_schedules for select
    to authenticated
    using (
        user_id = (select auth.uid())
        or (
            share_schedule_with_groups = true
            and (select private.shares_group_with(user_id))
        )
    );

drop policy if exists workout_schedule_overrides_select on public.workout_schedule_overrides;
create policy workout_schedule_overrides_select
    on public.workout_schedule_overrides for select
    to authenticated
    using (
        user_id = (select auth.uid())
        or (
            (select private.shares_group_with(user_id))
            and exists (
                select 1 from public.workout_schedules ws
                where ws.user_id = workout_schedule_overrides.user_id
                  and ws.share_schedule_with_groups = true
            )
        )
    );

drop policy if exists workout_checkins_select on public.workout_checkins;
create policy workout_checkins_select
    on public.workout_checkins for select
    to authenticated
    using ((select private.can_view_checkin(id)));

drop policy if exists workout_checkin_groups_select on public.workout_checkin_groups;
create policy workout_checkin_groups_select
    on public.workout_checkin_groups for select
    to authenticated
    using (
        (select private.is_group_member(group_id))
        or exists (
            select 1 from public.workout_checkins wc
            where wc.id = checkin_id
              and wc.user_id = (select auth.uid())
        )
    );

drop policy if exists group_challenges_select on public.group_challenges;
create policy group_challenges_select
    on public.group_challenges for select
    to authenticated
    using ((select private.is_group_member(group_id)));

drop policy if exists workout_meetups_select on public.workout_meetups;
create policy workout_meetups_select
    on public.workout_meetups for select
    to authenticated
    using ((select private.is_group_member(group_id)));

drop policy if exists workout_meetup_rsvps_select on public.workout_meetup_rsvps;
create policy workout_meetup_rsvps_select
    on public.workout_meetup_rsvps for select
    to authenticated
    using (
        exists (
            select 1 from public.workout_meetups wm
            where wm.id = meetup_id
              and (select private.is_group_member(wm.group_id))
        )
    );

drop policy if exists workout_nudges_select on public.workout_nudges;
create policy workout_nudges_select
    on public.workout_nudges for select
    to authenticated
    using (
        (select private.is_group_member(group_id))
        and (
            sender_id = (select auth.uid())
            or target_user_id = (select auth.uid())
        )
    );

-- ---------------------------------------------------------------------------
-- 4. RPCs SECURITY DEFINER
-- ---------------------------------------------------------------------------

create or replace function public.upsert_workout_schedule(
    p_planned_weekdays integer[],
    p_weekly_goal integer,
    p_reminder_enabled boolean,
    p_reminder_time text,
    p_share_schedule_with_groups boolean
)
returns public.workout_schedules
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_weekdays integer[];
    v_goal integer;
    v_time text;
    v_row public.workout_schedules;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;

    v_weekdays := coalesce(
        (select array_agg(distinct d order by d) from unnest(coalesce(p_planned_weekdays, array[]::integer[])) d where d between 1 and 7),
        array[]::integer[]
    );
    v_goal := greatest(1, least(7, coalesce(p_weekly_goal, 3)));
    v_time := case
        when coalesce(trim(p_reminder_time), '') ~ '^\d{2}:\d{2}$' then trim(p_reminder_time)
        else '18:00'
    end;

    insert into public.workout_schedules (
        user_id, planned_weekdays, weekly_goal, reminder_enabled, reminder_time, share_schedule_with_groups, updated_at
    ) values (
        v_uid, v_weekdays, v_goal, coalesce(p_reminder_enabled, false), v_time, coalesce(p_share_schedule_with_groups, true), now()
    )
    on conflict (user_id) do update set
        planned_weekdays = excluded.planned_weekdays,
        weekly_goal = excluded.weekly_goal,
        reminder_enabled = excluded.reminder_enabled,
        reminder_time = excluded.reminder_time,
        share_schedule_with_groups = excluded.share_schedule_with_groups,
        updated_at = now()
    returning * into v_row;

    return v_row;
end;
$$;

create or replace function public.upsert_workout_schedule_override(
    p_target_date date,
    p_status text
)
returns public.workout_schedule_overrides
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_status text := lower(trim(coalesce(p_status, '')));
    v_row public.workout_schedule_overrides;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    if p_target_date is null or v_status not in ('planned', 'rest', 'skipped') then
        raise exception 'INVALID_OVERRIDE';
    end if;

    insert into public.workout_schedule_overrides (
        user_id, target_date, status, updated_at
    ) values (
        v_uid, p_target_date, v_status, now()
    )
    on conflict (user_id, target_date) do update set
        status = excluded.status,
        updated_at = now()
    returning * into v_row;

    return v_row;
end;
$$;

create or replace function public.delete_workout_schedule_override(p_target_date date)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    delete from public.workout_schedule_overrides
    where user_id = v_uid and target_date = p_target_date;
end;
$$;

create or replace function public.create_workout_checkin(
    p_id uuid,
    p_workout_date date,
    p_category text,
    p_duration_min integer,
    p_caption text,
    p_photo_path text,
    p_photo_source text,
    p_exif_taken_at text,
    p_is_retroactive boolean,
    p_group_ids uuid[]
)
returns public.workout_checkins
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_expected_path text;
    v_category text := lower(trim(coalesce(p_category, 'strength')));
    v_source text := lower(trim(coalesce(p_photo_source, 'camera')));
    v_row public.workout_checkins;
    v_gid uuid;
    v_existing_groups uuid[];
    v_actor_name text;
    v_group_name text;
    v_member_id uuid;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    if p_id is null or p_workout_date is null then
        raise exception 'INVALID_CHECKIN';
    end if;
    if p_workout_date > ((now() at time zone 'utc')::date + 1) then
        raise exception 'FUTURE_WORKOUT_DATE_NOT_ALLOWED';
    end if;
    if v_category not in ('strength', 'cardio', 'running', 'sport', 'mobility', 'other') then
        raise exception 'INVALID_CATEGORY';
    end if;
    if v_source not in ('camera', 'gallery') then
        raise exception 'INVALID_PHOTO_SOURCE';
    end if;

    v_expected_path := v_uid::text || '/' || p_id::text || '.jpg';
    if trim(coalesce(p_photo_path, '')) <> v_expected_path then
        raise exception 'INVALID_PHOTO_PATH';
    end if;

    select coalesce(array_agg(wcg.group_id), array[]::uuid[]) into v_existing_groups
    from public.workout_checkin_groups wcg
    where wcg.checkin_id = p_id;

    insert into public.workout_checkins (
        id, user_id, workout_date, category, duration_min, caption,
        photo_path, photo_source, exif_taken_at, is_retroactive, updated_at
    ) values (
        p_id, v_uid, p_workout_date, v_category,
        case when p_duration_min is not null and p_duration_min between 1 and 600 then p_duration_min else null end,
        left(trim(coalesce(p_caption, '')), 240),
        v_expected_path,
        v_source,
        nullif(trim(coalesce(p_exif_taken_at, '')), ''),
        coalesce(p_is_retroactive, false),
        now()
    )
    on conflict (id) do update set
        workout_date = excluded.workout_date,
        category = excluded.category,
        duration_min = excluded.duration_min,
        caption = excluded.caption,
        photo_path = excluded.photo_path,
        photo_source = excluded.photo_source,
        exif_taken_at = excluded.exif_taken_at,
        is_retroactive = excluded.is_retroactive,
        updated_at = now()
    where public.workout_checkins.user_id = v_uid
    returning * into v_row;

    if not found then
        raise exception 'FORBIDDEN';
    end if;

    select coalesce(sp.display_name, 'Amigo') into v_actor_name
    from public.social_profiles sp
    where sp.user_id = v_uid;

    foreach v_gid in array coalesce(p_group_ids, array[]::uuid[])
    loop
        if not private.is_group_member(v_gid) then
            raise exception 'FORBIDDEN_GROUP';
        end if;
        insert into public.workout_checkin_groups (checkin_id, group_id)
        values (p_id, v_gid)
        on conflict (checkin_id, group_id) do nothing;

        if not (v_gid = any(v_existing_groups)) then
            select g.name into v_group_name from public.groups g where g.id = v_gid;
            for v_member_id in
                select gm.user_id from public.group_members gm
                where gm.group_id = v_gid and gm.user_id <> v_uid
            loop
                perform private.emit_notification(
                    v_member_id,
                    'workout_checkin',
                    v_uid,
                    v_gid,
                    coalesce(v_group_name, 'Grupo'),
                    v_actor_name || ' registrou um check-in de treino!',
                    jsonb_build_object('checkin_id', p_id, 'workout_date', p_workout_date)
                );
            end loop;
        end if;
    end loop;

    delete from public.workout_checkin_groups
    where checkin_id = p_id
      and not (group_id = any(coalesce(p_group_ids, array[]::uuid[])));

    return v_row;
end;
$$;

create or replace function public.update_workout_checkin_groups(
    p_checkin_id uuid,
    p_group_ids uuid[]
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_owner uuid;
    v_workout_date date;
    v_existing_groups uuid[];
    v_gid uuid;
    v_actor_name text;
    v_group_name text;
    v_member_id uuid;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;

    select wc.user_id, wc.workout_date into v_owner, v_workout_date
    from public.workout_checkins wc
    where wc.id = p_checkin_id;

    if v_owner is null or v_owner <> v_uid then
        raise exception 'FORBIDDEN';
    end if;

    select coalesce(array_agg(wcg.group_id), array[]::uuid[]) into v_existing_groups
    from public.workout_checkin_groups wcg
    where wcg.checkin_id = p_checkin_id;

    select coalesce(sp.display_name, 'Amigo') into v_actor_name
    from public.social_profiles sp
    where sp.user_id = v_uid;

    foreach v_gid in array coalesce(p_group_ids, array[]::uuid[])
    loop
        if not private.is_group_member(v_gid) then
            raise exception 'FORBIDDEN_GROUP';
        end if;
        insert into public.workout_checkin_groups (checkin_id, group_id)
        values (p_checkin_id, v_gid)
        on conflict (checkin_id, group_id) do nothing;

        if not (v_gid = any(v_existing_groups)) then
            select g.name into v_group_name from public.groups g where g.id = v_gid;
            for v_member_id in
                select gm.user_id from public.group_members gm
                where gm.group_id = v_gid and gm.user_id <> v_uid
            loop
                perform private.emit_notification(
                    v_member_id,
                    'workout_checkin',
                    v_uid,
                    v_gid,
                    coalesce(v_group_name, 'Grupo'),
                    v_actor_name || ' compartilhou um check-in de treino!',
                    jsonb_build_object('checkin_id', p_checkin_id, 'workout_date', v_workout_date)
                );
            end loop;
        end if;
    end loop;

    delete from public.workout_checkin_groups
    where checkin_id = p_checkin_id
      and not (group_id = any(coalesce(p_group_ids, array[]::uuid[])));
end;
$$;

create or replace function public.delete_workout_checkin(p_checkin_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_deleted integer;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    delete from public.workout_checkins
    where id = p_checkin_id and user_id = v_uid;
    get diagnostics v_deleted = row_count;
    if v_deleted = 0 then
        raise exception 'FORBIDDEN';
    end if;
end;
$$;

create or replace function public.create_group_challenge(
    p_group_id uuid,
    p_title text,
    p_target_count integer,
    p_count_mode text,
    p_start_date date,
    p_end_date date
)
returns public.group_challenges
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_mode text := lower(trim(coalesce(p_count_mode, 'unique_days')));
    v_title text := trim(coalesce(p_title, ''));
    v_row public.group_challenges;
    v_group_name text;
    v_actor_name text;
    v_member_id uuid;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    if not private.is_group_member(p_group_id) then
        raise exception 'FORBIDDEN';
    end if;
    if char_length(v_title) < 2 or char_length(v_title) > 80 then
        raise exception 'INVALID_TITLE';
    end if;
    if p_target_count is null or p_target_count < 1 or p_target_count > 365 then
        raise exception 'INVALID_TARGET';
    end if;
    if v_mode not in ('unique_days', 'total_checkins') then
        raise exception 'INVALID_COUNT_MODE';
    end if;
    if p_start_date is null or p_end_date is null or p_end_date < p_start_date then
        raise exception 'INVALID_DATE_RANGE';
    end if;

    insert into public.group_challenges (
        group_id, created_by, title, target_count, count_mode, start_date, end_date
    ) values (
        p_group_id, v_uid, v_title, p_target_count, v_mode, p_start_date, p_end_date
    )
    returning * into v_row;

    select g.name into v_group_name from public.groups g where g.id = p_group_id;
    select coalesce(sp.display_name, 'Amigo') into v_actor_name from public.social_profiles sp where sp.user_id = v_uid;

    for v_member_id in
        select gm.user_id from public.group_members gm
        where gm.group_id = p_group_id and gm.user_id <> v_uid
    loop
        perform private.emit_notification(
            v_member_id,
            'challenge_created',
            v_uid,
            p_group_id,
            coalesce(v_group_name, 'Desafio no grupo'),
            v_actor_name || ' lançou o desafio "' || v_title || '".',
            jsonb_build_object('challenge_id', v_row.id)
        );
    end loop;

    return v_row;
end;
$$;

create or replace function public.delete_group_challenge(p_challenge_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_id uuid;
    v_creator uuid;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    select gc.group_id, gc.created_by into v_group_id, v_creator
    from public.group_challenges gc
    where gc.id = p_challenge_id;

    if v_group_id is null then
        raise exception 'NOT_FOUND';
    end if;
    if v_creator <> v_uid and not private.is_group_admin(v_group_id) then
        raise exception 'FORBIDDEN';
    end if;

    delete from public.group_challenges where id = p_challenge_id;
end;
$$;

create or replace function public.create_workout_meetup(
    p_group_id uuid,
    p_title text,
    p_scheduled_date date,
    p_scheduled_time text,
    p_location_note text,
    p_invitee_ids uuid[]
)
returns public.workout_meetups
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_title text := trim(coalesce(p_title, ''));
    v_time text := trim(coalesce(p_scheduled_time, ''));
    v_row public.workout_meetups;
    v_invitee uuid;
    v_group_name text;
    v_actor_name text;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    if not private.is_group_member(p_group_id) then
        raise exception 'FORBIDDEN';
    end if;
    if char_length(v_title) < 2 or char_length(v_title) > 80 then
        raise exception 'INVALID_TITLE';
    end if;
    if p_scheduled_date is null or v_time !~ '^\d{2}:\d{2}$' then
        raise exception 'INVALID_SCHEDULE';
    end if;

    insert into public.workout_meetups (
        group_id, creator_id, title, scheduled_date, scheduled_time, location_note
    ) values (
        p_group_id, v_uid, v_title, p_scheduled_date, v_time, left(trim(coalesce(p_location_note, '')), 120)
    )
    returning * into v_row;

    insert into public.workout_meetup_rsvps (meetup_id, user_id, status)
    values (v_row.id, v_uid, 'going');

    select g.name into v_group_name from public.groups g where g.id = p_group_id;
    select coalesce(sp.display_name, 'Amigo') into v_actor_name from public.social_profiles sp where sp.user_id = v_uid;

    foreach v_invitee in array coalesce(p_invitee_ids, array[]::uuid[])
    loop
        if v_invitee is not null
           and v_invitee <> v_uid
           and not private.is_blocked_between(v_uid, v_invitee)
           and exists (
               select 1 from public.group_members gm
               where gm.group_id = p_group_id and gm.user_id = v_invitee
           )
        then
            insert into public.workout_meetup_rsvps (meetup_id, user_id, status)
            values (v_row.id, v_invitee, 'pending')
            on conflict (meetup_id, user_id) do nothing;

            perform private.emit_notification(
                v_invitee,
                'meetup_invite',
                v_uid,
                p_group_id,
                coalesce(v_group_name, 'Chamar GymBro'),
                v_actor_name || ' chamou você para treinar: "' || v_title || '".',
                jsonb_build_object('meetup_id', v_row.id, 'scheduled_date', p_scheduled_date)
            );
        end if;
    end loop;

    return v_row;
end;
$$;

create or replace function public.respond_workout_meetup(
    p_meetup_id uuid,
    p_status text
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_status text := lower(trim(coalesce(p_status, '')));
    v_group_id uuid;
    v_creator_id uuid;
    v_title text;
    v_actor_name text;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    if v_status not in ('going', 'declined') then
        raise exception 'INVALID_RSVP_STATUS';
    end if;

    select wm.group_id, wm.creator_id, wm.title
    into v_group_id, v_creator_id, v_title
    from public.workout_meetups wm
    where wm.id = p_meetup_id;

    if v_group_id is null or not private.is_group_member(v_group_id) then
        raise exception 'FORBIDDEN';
    end if;

    insert into public.workout_meetup_rsvps (meetup_id, user_id, status, responded_at)
    values (p_meetup_id, v_uid, v_status, now())
    on conflict (meetup_id, user_id) do update set
        status = excluded.status,
        responded_at = now();

    if v_creator_id <> v_uid then
        select coalesce(sp.display_name, 'Amigo') into v_actor_name from public.social_profiles sp where sp.user_id = v_uid;
        perform private.emit_notification(
            v_creator_id,
            'meetup_response',
            v_uid,
            v_group_id,
            coalesce(v_title, 'Treino junto'),
            v_actor_name || case when v_status = 'going' then ' confirmou presença!' else ' não poderá ir.' end,
            jsonb_build_object('meetup_id', p_meetup_id, 'status', v_status)
        );
    end if;
end;
$$;

create or replace function public.delete_workout_meetup(p_meetup_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_id uuid;
    v_creator uuid;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    select wm.group_id, wm.creator_id into v_group_id, v_creator
    from public.workout_meetups wm
    where wm.id = p_meetup_id;

    if v_group_id is null then
        raise exception 'NOT_FOUND';
    end if;
    if v_creator <> v_uid and not private.is_group_admin(v_group_id) then
        raise exception 'FORBIDDEN';
    end if;

    delete from public.workout_meetups where id = p_meetup_id;
end;
$$;

create or replace function public.send_workout_nudge(
    p_group_id uuid,
    p_target_user_id uuid,
    p_nudge_date date
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_shares_schedule boolean := false;
    v_actor_name text;
    v_group_name text;
begin
    if v_uid is null then
        raise exception 'UNAUTHENTICATED';
    end if;
    if p_target_user_id is null or p_target_user_id = v_uid or p_nudge_date is null then
        raise exception 'INVALID_NUDGE';
    end if;
    if not private.is_group_member(p_group_id) then
        raise exception 'FORBIDDEN';
    end if;
    if not exists (
        select 1 from public.group_members gm
        where gm.group_id = p_group_id and gm.user_id = p_target_user_id
    ) then
        raise exception 'TARGET_NOT_IN_GROUP';
    end if;
    if private.is_blocked_between(v_uid, p_target_user_id) then
        raise exception 'BLOCKED';
    end if;

    select coalesce(ws.share_schedule_with_groups, false) into v_shares_schedule
    from public.workout_schedules ws
    where ws.user_id = p_target_user_id;

    if not coalesce(v_shares_schedule, false) then
        raise exception 'TARGET_SCHEDULE_PRIVATE';
    end if;

    begin
        insert into public.workout_nudges (sender_id, target_user_id, group_id, nudge_date)
        values (v_uid, p_target_user_id, p_group_id, p_nudge_date);
    exception when unique_violation then
        raise exception 'ALREADY_NUDGED_TODAY';
    end;

    select coalesce(sp.display_name, 'Amigo') into v_actor_name from public.social_profiles sp where sp.user_id = v_uid;
    select g.name into v_group_name from public.groups g where g.id = p_group_id;

    perform private.emit_notification(
        p_target_user_id,
        'workout_nudge',
        v_uid,
        p_group_id,
        coalesce(v_group_name, 'Hora do treino!'),
        v_actor_name || ' mandou uma cutucada: bora confirmar o treino de hoje com foto!',
        jsonb_build_object('nudge_date', p_nudge_date)
    );
end;
$$;

-- Revogar acesso anônimo e liberar apenas authenticated nos RPCs
revoke all on function public.upsert_workout_schedule(integer[], integer, boolean, text, boolean) from public, anon;
revoke all on function public.upsert_workout_schedule_override(date, text) from public, anon;
revoke all on function public.delete_workout_schedule_override(date) from public, anon;
revoke all on function public.create_workout_checkin(uuid, date, text, integer, text, text, text, text, boolean, uuid[]) from public, anon;
revoke all on function public.update_workout_checkin_groups(uuid, uuid[]) from public, anon;
revoke all on function public.delete_workout_checkin(uuid) from public, anon;
revoke all on function public.create_group_challenge(uuid, text, integer, text, date, date) from public, anon;
revoke all on function public.delete_group_challenge(uuid) from public, anon;
revoke all on function public.create_workout_meetup(uuid, text, date, text, text, uuid[]) from public, anon;
revoke all on function public.respond_workout_meetup(uuid, text) from public, anon;
revoke all on function public.delete_workout_meetup(uuid) from public, anon;
revoke all on function public.send_workout_nudge(uuid, uuid, date) from public, anon;

grant execute on function public.upsert_workout_schedule(integer[], integer, boolean, text, boolean) to authenticated;
grant execute on function public.upsert_workout_schedule_override(date, text) to authenticated;
grant execute on function public.delete_workout_schedule_override(date) to authenticated;
grant execute on function public.create_workout_checkin(uuid, date, text, integer, text, text, text, text, boolean, uuid[]) to authenticated;
grant execute on function public.update_workout_checkin_groups(uuid, uuid[]) to authenticated;
grant execute on function public.delete_workout_checkin(uuid) to authenticated;
grant execute on function public.create_group_challenge(uuid, text, integer, text, date, date) to authenticated;
grant execute on function public.delete_group_challenge(uuid) to authenticated;
grant execute on function public.create_workout_meetup(uuid, text, date, text, text, uuid[]) to authenticated;
grant execute on function public.respond_workout_meetup(uuid, text) to authenticated;
grant execute on function public.delete_workout_meetup(uuid) to authenticated;
grant execute on function public.send_workout_nudge(uuid, uuid, date) to authenticated;

-- ---------------------------------------------------------------------------
-- 5. Publicação Realtime + Bucket Privado checkin-photos (≤ 350 KB, JPEG)
-- ---------------------------------------------------------------------------

do $$
declare
    v_table text;
    v_tables text[] := array[
        'workout_schedules',
        'workout_schedule_overrides',
        'workout_checkins',
        'workout_checkin_groups',
        'group_challenges',
        'workout_meetups',
        'workout_meetup_rsvps',
        'workout_nudges'
    ];
begin
    foreach v_table in array v_tables
    loop
        begin
            execute format('alter publication supabase_realtime add table public.%I', v_table);
        exception
            when duplicate_object then null;
            when undefined_object then null;
        end;
    end loop;
end;
$$;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
    'checkin-photos',
    'checkin-photos',
    false,
    358400,
    array['image/jpeg']
)
on conflict (id) do update set
    public = excluded.public,
    file_size_limit = excluded.file_size_limit,
    allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists checkin_photos_select_authorized on storage.objects;
create policy checkin_photos_select_authorized
    on storage.objects for select
    to authenticated
    using (
        bucket_id = 'checkin-photos'
        and (select private.can_view_checkin_photo(name))
    );

drop policy if exists checkin_photos_insert_owner on storage.objects;
create policy checkin_photos_insert_owner
    on storage.objects for insert
    to authenticated
    with check (
        bucket_id = 'checkin-photos'
        and split_part(name, '/', 1) = (select auth.uid())::text
        and split_part(name, '/', 2) <> ''
        and split_part(name, '/', 3) = ''
    );

drop policy if exists checkin_photos_update_owner on storage.objects;
create policy checkin_photos_update_owner
    on storage.objects for update
    to authenticated
    using (
        bucket_id = 'checkin-photos'
        and split_part(name, '/', 1) = (select auth.uid())::text
    )
    with check (
        bucket_id = 'checkin-photos'
        and split_part(name, '/', 1) = (select auth.uid())::text
    );

drop policy if exists checkin_photos_delete_owner on storage.objects;
create policy checkin_photos_delete_owner
    on storage.objects for delete
    to authenticated
    using (
        bucket_id = 'checkin-photos'
        and split_part(name, '/', 1) = (select auth.uid())::text
    );
