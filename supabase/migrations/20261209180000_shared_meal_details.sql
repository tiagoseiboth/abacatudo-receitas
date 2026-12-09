-- Abacatudo Receitas — Compartilhamento granular de refeições ingeridas na aba Amigos
-- Migration aditiva sobre 20261208200000_friends_and_groups.sql
-- Aplicar no SQL Editor do projeto Supabase após a migration principal.

alter table public.social_profiles
    add column if not exists share_meals boolean not null default true;

alter table public.shared_results
    add column if not exists meals_json jsonb not null default '[]'::jsonb;

do $$
begin
    alter table public.shared_results
        drop constraint if exists shared_results_meals_json_valid;
    alter table public.shared_results
        add constraint shared_results_meals_json_valid
        check (
            jsonb_typeof(meals_json) = 'array'
            and jsonb_array_length(meals_json) <= 100
            and octet_length(meals_json::text) <= 65536
        );
end;
$$;

create or replace function private.sanitize_shared_meals(
    p_meals jsonb,
    p_include_kcal boolean,
    p_include_macros boolean
)
returns jsonb
language plpgsql
immutable
set search_path = ''
as $$
declare
    v_result jsonb := '[]'::jsonb;
    v_elem jsonb;
    v_ord bigint;
    v_meal_type text;
    v_entry_type text;
    v_title text;
    v_qty_label text;
    v_kcal integer;
    v_prot numeric;
    v_carbs numeric;
    v_fat numeric;
    v_fiber numeric;
    v_logged_at bigint;
    v_item jsonb;
    v_candidate jsonb;
begin
    if p_meals is null or jsonb_typeof(p_meals) <> 'array' then
        return '[]'::jsonb;
    end if;

    for v_elem, v_ord in
        select elem, ord
        from jsonb_array_elements(p_meals) with ordinality as t(elem, ord)
        where ord <= 100
    loop
        continue when v_elem is null or jsonb_typeof(v_elem) <> 'object';

        v_meal_type := upper(trim(coalesce(v_elem ->> 'meal_type', '')));
        continue when v_meal_type not in ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACKS');

        v_title := left(trim(coalesce(v_elem ->> 'title', '')), 120);
        continue when v_title = '';

        v_entry_type := case
            when upper(trim(coalesce(v_elem ->> 'entry_type', ''))) = 'RECIPE' then 'RECIPE'
            else 'FOOD'
        end;
        v_qty_label := left(trim(coalesce(v_elem ->> 'quantity_label', '')), 60);

        v_kcal := null;
        if coalesce(p_include_kcal, false) and (v_elem ->> 'kcal') is not null then
            begin
                v_kcal := round((v_elem ->> 'kcal')::numeric)::integer;
                if v_kcal < 0 or v_kcal > 15000 then
                    v_kcal := null;
                end if;
            exception when others then
                v_kcal := null;
            end;
        end if;

        v_prot := null;
        v_carbs := null;
        v_fat := null;
        v_fiber := null;
        if coalesce(p_include_macros, false) then
            if (v_elem ->> 'protein_g') is not null then
                begin
                    v_prot := round((v_elem ->> 'protein_g')::numeric, 1);
                    if v_prot < 0 or v_prot > 1500 then v_prot := null; end if;
                exception when others then
                    v_prot := null;
                end;
            end if;
            if (v_elem ->> 'carbs_g') is not null then
                begin
                    v_carbs := round((v_elem ->> 'carbs_g')::numeric, 1);
                    if v_carbs < 0 or v_carbs > 2000 then v_carbs := null; end if;
                exception when others then
                    v_carbs := null;
                end;
            end if;
            if (v_elem ->> 'fat_g') is not null then
                begin
                    v_fat := round((v_elem ->> 'fat_g')::numeric, 1);
                    if v_fat < 0 or v_fat > 1000 then v_fat := null; end if;
                exception when others then
                    v_fat := null;
                end;
            end if;
            if (v_elem ->> 'fiber_g') is not null then
                begin
                    v_fiber := round((v_elem ->> 'fiber_g')::numeric, 1);
                    if v_fiber < 0 or v_fiber > 500 then v_fiber := null; end if;
                exception when others then
                    v_fiber := null;
                end;
            end if;
        end if;

        v_logged_at := 0;
        if (v_elem ->> 'logged_at_ms') is not null then
            begin
                v_logged_at := greatest(0::bigint, (v_elem ->> 'logged_at_ms')::bigint);
            exception when others then
                v_logged_at := 0;
            end;
        end if;

        v_item := jsonb_build_object(
            'meal_type', v_meal_type,
            'entry_type', v_entry_type,
            'title', v_title,
            'quantity_label', v_qty_label,
            'kcal', v_kcal,
            'protein_g', v_prot,
            'carbs_g', v_carbs,
            'fat_g', v_fat,
            'fiber_g', v_fiber,
            'logged_at_ms', v_logged_at
        );

        v_candidate := v_result || jsonb_build_array(v_item);
        exit when octet_length(v_candidate::text) > 65536;
        v_result := v_candidate;
    end loop;

    return v_result;
end;
$$;

revoke all on function private.sanitize_shared_meals(jsonb, boolean, boolean) from public, anon, authenticated;

drop function if exists public.update_social_profile(
    text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, jsonb
);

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
    p_notification_prefs jsonb,
    p_share_meals boolean default null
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
        share_meals = coalesce(p_share_meals, share_meals),
        notification_prefs = coalesce(p_notification_prefs, notification_prefs),
        last_active_at = now(),
        updated_at = now()
    where user_id = v_uid
    returning * into v_profile;

    -- Scrub imediato de resultados e refeições já sincronizados caso consentimentos sejam revogados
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
        meals_json = case
            when v_profile.share_results_enabled and v_profile.share_meals
                then private.sanitize_shared_meals(meals_json, v_profile.share_calories, v_profile.share_macros)
            else '[]'::jsonb
        end,
        meal_entry_count = case
            when v_profile.share_calories or v_profile.share_macros or v_profile.share_meals
                then meal_entry_count
            else 0
        end,
        updated_at = now()
    where user_id = v_uid;

    return v_profile;
end;
$$;

revoke all on function public.update_social_profile(
    text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, jsonb, boolean
) from public, anon;

grant execute on function public.update_social_profile(
    text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, jsonb, boolean
) to authenticated;

drop function if exists public.upsert_shared_result(
    date, integer, integer, real, integer, real, real, real, integer, integer, integer, real, real
);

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
    p_body_fat_percent real,
    p_meals_json jsonb default '[]'::jsonb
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
    v_meals jsonb;
    v_meal_count integer;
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

    v_meals := case
        when v_profile.share_meals
            then private.sanitize_shared_meals(p_meals_json, v_profile.share_calories, v_profile.share_macros)
        else '[]'::jsonb
    end;
    v_meal_count := case
        when v_profile.share_calories or v_profile.share_macros or v_profile.share_meals
            then least(100, greatest(0, coalesce(p_meal_entry_count, jsonb_array_length(v_meals))))
        else 0
    end;

    if v_kcal is not null and v_cal_goal is not null and v_meal_count > 0 then
        v_eval_count := v_eval_count + 1;
        v_cal_met := v_kcal between round(v_cal_goal * 0.60)::integer and round(v_cal_goal * 1.05)::integer;
        if v_cal_met then v_met_count := v_met_count + 1; end if;
    end if;

    if v_prot is not null and v_prot_goal is not null and v_meal_count > 0 then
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
        adherence_percent, goals_met_count, goals_evaluated_count, meals_json, updated_at
    ) values (
        v_uid, p_result_date,
        v_kcal, v_cal_goal, v_cal_met,
        v_prot, v_prot_goal, v_prot_met,
        v_carbs, v_fat, v_fiber,
        v_water, v_water_goal, v_water_met,
        v_meal_count, v_weight_delta, v_body_fat,
        v_adherence, v_met_count, v_eval_count, v_meals, now()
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
        meals_json = excluded.meals_json,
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

revoke all on function public.upsert_shared_result(
    date, integer, integer, real, integer, real, real, real, integer, integer, integer, real, real, jsonb
) from public, anon;

grant execute on function public.upsert_shared_result(
    date, integer, integer, real, integer, real, real, real, integer, integer, integer, real, real, jsonb
) to authenticated;

notify pgrst, 'reload schema';
