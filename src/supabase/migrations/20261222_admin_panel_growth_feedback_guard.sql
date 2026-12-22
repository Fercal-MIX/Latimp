-- STARE: NEAPLICATĂ încă în Supabase (22.12.2026): confirmarea cerută de Supabase nu a putut fi afișată. Panoul merge și fără ea (arată ce pornește după activare).
-- Panoul: retenție, activare, utilizatori fără erori, păreri (raport separat), alertă la schimbarea setărilor,
-- buton roșu cu repornire la oră, oprirea automată a lansărilor treptate, rezumat săptămânal, istoricul unui utilizator,
-- răspunsuri gata scrise păstrate pe server.

-- 1. zilele active (pentru retenție): o zi pe utilizator când sincronizează sau se conectează
create table if not exists private.active_days(user_id uuid not null, d date not null, primary key (user_id, d));
alter table private.active_days enable row level security;
revoke all on private.active_days from public, anon, authenticated;
insert into private.active_days select user_id, updated_at::date from public.user_state where updated_at is not null on conflict do nothing;
insert into private.active_days select id, created_at::date from auth.users on conflict do nothing;
insert into private.active_days select id, last_sign_in_at::date from auth.users where last_sign_in_at is not null on conflict do nothing;
create or replace function private.mark_active() returns trigger language plpgsql security definer set search_path to ''
as $$ begin
  insert into private.active_days(user_id, d) values (case when tg_table_name = 'users' then new.id else new.user_id end, current_date) on conflict do nothing;
  return null;
exception when others then return null; end $$;
drop trigger if exists user_state_active on public.user_state;
create trigger user_state_active after insert or update on public.user_state for each row execute function private.mark_active();
drop trigger if exists users_active on auth.users;
create trigger users_active after update of last_sign_in_at on auth.users for each row execute function private.mark_active();
revoke all on function private.mark_active() from public, anon, authenticated;

-- 2. retenție pe grupe, activare, utilizatori fără erori
create or replace function admin.growth() returns jsonb language sql stable security definer set search_path to ''
as $$
  with u as (select id, created_at::date d0 from auth.users),
  c as (
    select date_trunc('week', u.d0)::date wk, count(*) size,
      count(*) filter (where u.d0 <= current_date - 1) e1, count(*) filter (where u.d0 <= current_date - 1 and exists (select 1 from private.active_days a where a.user_id = u.id and a.d >= u.d0 + 1)) r1,
      count(*) filter (where u.d0 <= current_date - 7) e7, count(*) filter (where u.d0 <= current_date - 7 and exists (select 1 from private.active_days a where a.user_id = u.id and a.d >= u.d0 + 7)) r7,
      count(*) filter (where u.d0 <= current_date - 30) e30, count(*) filter (where u.d0 <= current_date - 30 and exists (select 1 from private.active_days a where a.user_id = u.id and a.d >= u.d0 + 30)) r30
    from u where u.d0 > current_date - 63 group by 1)
  select jsonb_build_object(
    'cohorts', coalesce((select jsonb_agg(jsonb_build_object('week', wk, 'size', size, 'e1', e1, 'r1', r1, 'e7', e7, 'r7', r7, 'e30', e30, 'r30', r30) order by wk desc) from c), '[]'::jsonb),
    'all', (select jsonb_build_object('e1', sum(e1), 'r1', sum(r1), 'e7', sum(e7), 'r7', sum(r7), 'e30', sum(e30), 'r30', sum(r30)) from c),
    'users', (select count(*) from auth.users),
    'activated', (select count(*) from public.user_state where jsonb_typeof(state->'items') = 'array' and jsonb_array_length(state->'items') > 0),
    'active1', (select count(distinct user_id) from private.active_days where d = current_date),
    'active7', (select count(distinct user_id) from private.active_days where d > current_date - 7),
    'active30', (select count(distinct user_id) from private.active_days where d > current_date - 30),
    'err_users7', (select count(distinct user_id) from public.app_errors where at > now() - interval '7 days' and user_id is not null),
    'new_today', (select count(*) from auth.users where created_at::date = current_date));
$$;

-- 3. păreri din aplicație (raport separat)
create table if not exists public.feedback(
  id bigint generated always as identity primary key, at timestamptz not null default now(), user_id uuid,
  likes text, improve text, ver text, platform text, read_at timestamptz);
alter table public.feedback enable row level security;
revoke all on public.feedback from public, anon, authenticated;
create or replace function public.send_feedback(p_likes text, p_improve text, p_ver text default null, p_platform text default null)
returns boolean language plpgsql security definer set search_path to ''
as $$
declare l text := nullif(btrim(coalesce(p_likes, '')), ''); i text := nullif(btrim(coalesce(p_improve, '')), '');
begin
  if l is null and i is null then raise exception 'Scrie măcar un rând.'; end if;
  if length(coalesce(l, '')) > 1000 or length(coalesce(i, '')) > 1000 then raise exception 'Maximum 1.000 de caractere pe câmp.'; end if;
  if auth.uid() is not null and exists (select 1 from public.feedback where user_id = auth.uid() and at > now() - interval '1 day') then
    raise exception 'Ai trimis deja părerea azi. Mulțumim!';
  end if;
  insert into public.feedback(user_id, likes, improve, ver, platform) values (auth.uid(), l, i, left(p_ver, 20), left(p_platform, 20));
  return true;
end $$;
revoke all on function public.send_feedback(text, text, text, text) from public;
grant execute on function public.send_feedback(text, text, text, text) to anon, authenticated;
insert into private.rl_rules(path, max_auth, max_anon, win, note) values ('/rpc/send_feedback', 5, 3, 3600, 'păreri, pe oră') on conflict do nothing;
create or replace function private.feedback_alert() returns trigger language plpgsql security definer set search_path to ''
as $$ begin
  perform private.alert('feedback', 'fb:' || new.id, 'Părere nouă despre LaTimp',
    coalesce('Îi place: ' || left(new.likes, 140), '') || case when new.likes is not null and new.improve is not null then ' · ' else '' end || coalesce('De îmbunătățit: ' || left(new.improve, 140), ''));
  return null;
exception when others then return null; end $$;
drop trigger if exists feedback_alert on public.feedback;
create trigger feedback_alert after insert on public.feedback for each row execute function private.feedback_alert();
revoke all on function private.feedback_alert() from public, anon, authenticated;

create or replace function admin.feedback_list(p_unread boolean default false, p_lim integer default 100) returns jsonb language sql stable security definer set search_path to ''
as $$ select coalesce(jsonb_agg(x order by x.id desc), '[]'::jsonb) from (
  select f.id, f.at, f.likes, f.improve, f.ver, f.platform, f.read_at, u.email from public.feedback f left join auth.users u on u.id = f.user_id
  where not p_unread or f.read_at is null order by f.id desc limit least(greatest(p_lim, 1), 500)) x; $$;
create or replace function admin.feedback_read(p_ids jsonb, p_on boolean) returns integer language plpgsql security definer set search_path to ''
as $$ declare n int; begin
  update public.feedback set read_at = case when p_on then now() else null end where id in (select (e)::bigint from jsonb_array_elements_text(p_ids) e);
  get diagnostics n = row_count; return n; end $$;
create or replace function admin.feedback_stats() returns jsonb language sql stable security definer set search_path to ''
as $$
  with w as (select col, lower(t) t from public.feedback f,
     lateral (values ('likes', f.likes), ('improve', f.improve)) v(col, txt), regexp_split_to_table(coalesce(txt, ''), '[^[:alpha:]ăâîșşțţ]+') t
     where length(t) >= 4 and lower(t) not in ('este','sunt','care','pentru','foarte','mult','mai','doar','când','cand','dacă','daca','aplicatia','aplicația','acum','prea','fiecare','poate','toate','orice','nimic','asta','acest','aceasta','bine','fără','fara'))
  select jsonb_build_object('total', (select count(*) from public.feedback), 'unread', (select count(*) from public.feedback where read_at is null),
    'last7', (select count(*) from public.feedback where at > now() - interval '7 days'),
    'likes', coalesce((select jsonb_agg(jsonb_build_object('w', t, 'n', n)) from (select t, count(*) n from w where col = 'likes' group by t order by 2 desc, 1 limit 8) a), '[]'::jsonb),
    'improve', coalesce((select jsonb_agg(jsonb_build_object('w', t, 'n', n)) from (select t, count(*) n from w where col = 'improve' group by t order by 2 desc, 1 limit 8) b), '[]'::jsonb));
$$;

-- 4. alertă când se schimbă setările aplicației (cel mult una pe oră pentru aceeași persoană)
create or replace function private.config_alert() returns trigger language plpgsql security definer set search_path to ''
as $$ declare ks text; who text; begin
  if new.key <> 'app' or old.value is not distinct from new.value then return null; end if;
  select string_agg(k, ', ' order by k) into ks from (select jsonb_object_keys(coalesce(old.value, '{}'::jsonb)) k union select jsonb_object_keys(new.value)) a where (old.value->k) is distinct from (new.value->k);
  select email into who from auth.users where id = auth.uid();
  perform private.alert('config', 'cfg:' || coalesce(who, 'server') || ':' || to_char(now(), 'YYYYMMDDHH24'), 'Setările LaTimp s-au schimbat',
    coalesce(who, 'Serverul (programare automată)') || ' a schimbat: ' || coalesce(ks, '?'));
  return null;
exception when others then return null; end $$;
drop trigger if exists app_config_alert on public.app_config;
create trigger app_config_alert after update on public.app_config for each row execute function private.config_alert();
revoke all on function private.config_alert() from public, anon, authenticated;

-- 5. buton roșu (funcție oprită cu repornire la oră) și oprirea automată a lansărilor treptate
create or replace function admin.feature_kill(p_key text, p_minutes integer, p_reason text) returns jsonb language plpgsql security definer set search_path to ''
as $$ declare cur jsonb; f jsonb; ks jsonb; begin
  select value into cur from public.app_config where key = 'app';
  f := cur->'plans'->'features'->p_key;
  if f is null then raise exception 'Funcție necunoscută'; end if;
  if f->>'tier' = 'off' then raise exception 'Funcția e deja oprită'; end if;
  perform admin.set_config(jsonb_set(cur, array['plans','features',p_key,'tier'], '"off"'::jsonb));
  select coalesce(v::jsonb, '[]'::jsonb) into ks from admin.settings where k = 'kills';
  ks := coalesce(ks, '[]'::jsonb) || jsonb_build_array(jsonb_build_object('k', p_key, 'name', f->>'name', 'prev', f->>'tier', 'reason', left(coalesce(p_reason, ''), 200), 'at', now(),
     'until', case when p_minutes > 0 then now() + make_interval(mins => least(p_minutes, 43200)) end));
  insert into admin.settings(k, v, at) values ('kills', ks::text, now()) on conflict (k) do update set v = excluded.v, at = now();
  perform admin.note('feature_kill', f->>'name', jsonb_build_object('key', p_key, 'reason', p_reason, 'minutes', p_minutes));
  return ks;
end $$;
create or replace function admin.feature_restore(p_key text) returns jsonb language plpgsql security definer set search_path to ''
as $$ declare cur jsonb; ks jsonb; e jsonb; begin
  select coalesce(v::jsonb, '[]'::jsonb) into ks from admin.settings where k = 'kills';
  select x into e from jsonb_array_elements(coalesce(ks, '[]'::jsonb)) x where x->>'k' = p_key limit 1;
  if e is null then raise exception 'Funcția nu e oprită de butonul roșu'; end if;
  select value into cur from public.app_config where key = 'app';
  if (cur->'plans'->'features'->p_key->>'tier') = 'off' then
    perform admin.set_config(jsonb_set(cur, array['plans','features',p_key,'tier'], to_jsonb(coalesce(e->>'prev', 'free'))));
  end if;
  ks := coalesce((select jsonb_agg(x) from jsonb_array_elements(ks) x where x->>'k' <> p_key), '[]'::jsonb);
  update admin.settings set v = ks::text, at = now() where k = 'kills';
  perform admin.note('feature_restore', e->>'name', jsonb_build_object('key', p_key));
  return ks;
end $$;
create or replace function admin.guard_info() returns jsonb language sql stable security definer set search_path to ''
as $$ select jsonb_build_object('kills', coalesce((select v::jsonb from admin.settings where k = 'kills'), '[]'::jsonb),
  'guard', coalesce((select v from admin.settings where k = 'rollout_guard'), 'on') = 'on',
  'errors15', (select count(*) from public.app_errors where at > now() - interval '15 minutes')); $$;
create or replace function admin.guard_set(p_on boolean) returns boolean language plpgsql security definer set search_path to ''
as $$ begin
  insert into admin.settings(k, v, at) values ('rollout_guard', case when p_on then 'on' else 'off' end, now()) on conflict (k) do update set v = excluded.v, at = now();
  return p_on; end $$;
create or replace function private.rollout_guard() returns void language plpgsql security definer set search_path to ''
as $$ declare cur jsonb; nxt jsonb; paused text[] := '{}'; k text; f jsonb; e jsonb; begin
  -- repornește funcțiile oprite cu butonul roșu, la ora aleasă
  for e in select x from jsonb_array_elements(coalesce((select v::jsonb from admin.settings where k = 'kills'), '[]'::jsonb)) x where (x->>'until') is not null and (x->>'until')::timestamptz <= now() loop
    perform admin.feature_restore(e->>'k');
    perform private.alert('rollout', 'kill_end:' || (e->>'k'), 'Funcție repornită', coalesce(e->>'name', e->>'k') || ' a pornit la loc, la ora aleasă.');
  end loop;
  -- val de erori: lansările treptate trec pe „doar testeri”
  if coalesce((select v from admin.settings where k = 'rollout_guard'), 'on') <> 'on' then return; end if;
  if (select count(*) from public.app_errors where at > now() - interval '15 minutes') < 10 then return; end if;
  select value into cur from public.app_config where key = 'app'; nxt := cur;
  for k, f in select key, value from jsonb_each(coalesce(cur->'plans'->'features', '{}'::jsonb)) loop
    if jsonb_typeof(f->'rollout') = 'number' and (f->>'rollout')::numeric > 0 and (f->>'rollout')::numeric < 100 then
      nxt := jsonb_set(nxt, array['plans','features',k], (f - 'rollout') || '{"beta":true}'::jsonb);
      paused := paused || coalesce(f->>'name', k);
    end if;
  end loop;
  if array_length(paused, 1) > 0 then
    perform admin.set_config(nxt);
    perform admin.note('rollout_pause', null, jsonb_build_object('features', to_jsonb(paused)));
    perform private.alert('rollout', 'pause:' || to_char(now(), 'YYYYMMDDHH24'), 'Lansări oprite automat',
      'Multe erori în 15 minute. Am trecut pe „doar testeri”: ' || array_to_string(paused, ', ') || '. Le pornești la loc din Lansări sau anulezi din Istoric.');
  end if;
exception when others then null; end $$;
revoke all on function private.rollout_guard() from public, anon, authenticated;
select cron.schedule('latimp_rollout_guard', '*/5 * * * *', 'select private.rollout_guard()');

-- 6. rezumatul săptămânal, luni la 8:12 (ora României), ca notificare
create or replace function private.weekly_alert() returns void language plpgsql security definer set search_path to ''
as $$ declare t jsonb := admin.trends(); g jsonb := admin.growth(); fb int; begin
  select count(*) into fb from public.feedback where at > now() - interval '7 days';
  perform private.alert('weekly', 'week:' || to_char(now(), 'IYYY-IW'), 'Săptămâna în LaTimp',
    'Conturi noi: ' || (t->>'new7') || ' (săptămâna trecută ' || (t->>'new_prev7') || ') · activi: ' || (g->>'active7') ||
    ' · rapoarte: ' || (t->>'reports7') || ' · erori: ' || (t->>'errors7') || ' · păreri: ' || fb);
exception when others then null; end $$;
revoke all on function private.weekly_alert() from public, anon, authenticated;
select cron.schedule('latimp_weekly', '12 6 * * 1', 'select private.weekly_alert()');

-- 7. istoricul unui utilizator
create or replace function admin.user_timeline(p_user uuid) returns jsonb language sql stable security definer set search_path to ''
as $$
  with u as (select id, email, created_at, last_sign_in_at from auth.users where id = p_user),
  ev as (
    select created_at at, 'signup' k, 'S-a înscris' t from u
    union all select last_sign_in_at, 'signin', 'Ultima conectare' from u where last_sign_in_at is not null
    union all select r.created_at, 'report', 'Raport (' || coalesce(r.kind, '?') || '): ' || left(coalesce(r.body, ''), 120) from public.reports r where r.user_id = p_user
    union all select e.at, 'error', 'Eroare: ' || left(coalesce(e.message, ''), 120) || coalesce(' · v' || e.ver, '') from public.app_errors e where e.user_id = p_user
    union all select f.at, 'feedback', 'Părere: ' || left(coalesce(f.likes, f.improve, ''), 120) from public.feedback f where f.user_id = p_user
    union all select l.at, 'admin', 'Din panou: ' || l.action from admin.log l, u where l.target = u.email)
  select jsonb_build_object('events', coalesce((select jsonb_agg(jsonb_build_object('at', at, 'k', k, 't', t) order by at desc) from (select * from ev order by at desc limit 60) x), '[]'::jsonb),
    'active_days', (select count(*) from private.active_days where user_id = p_user),
    'active_30', (select count(*) from private.active_days where user_id = p_user and d > current_date - 30),
    'items', (select case when jsonb_typeof(state->'items') = 'array' then jsonb_array_length(state->'items') end from public.user_state where user_id = p_user));
$$;

-- 8. preferințe ale panoului păstrate pe server (răspunsuri gata scrise)
create or replace function admin.pref_get(p_k text) returns jsonb language sql stable security definer set search_path to ''
as $$ select (select v::jsonb from admin.settings where k = 'pref:' || p_k); $$;
create or replace function admin.pref_set(p_k text, p_v jsonb) returns jsonb language plpgsql security definer set search_path to ''
as $$ begin
  if p_k not in ('reply_templates') then raise exception 'Preferință necunoscută'; end if;
  if length(p_v::text) > 20000 then raise exception 'Prea mare'; end if;
  insert into admin.settings(k, v, at) values ('pref:' || p_k, p_v::text, now()) on conflict (k) do update set v = excluded.v, at = now();
  return p_v; end $$;

-- 9. alerte: tipurile noi
create or replace function admin.alerts_set(p_off jsonb) returns jsonb language plpgsql security definer set search_path to ''
as $$
begin
  if jsonb_typeof(p_off) <> 'array' or exists (select 1 from jsonb_array_elements_text(p_off) e where e not in ('error','report','errors','reminders','cron','bot','db','feedback','config','rollout','weekly')) then
    raise exception 'Tip de alertă necunoscut';
  end if;
  insert into admin.settings(k, v, at) values ('alerts_off', p_off::text, now()) on conflict (k) do update set v = excluded.v, at = now();
  return p_off;
end $$;

revoke all on function admin.growth(), admin.feedback_list(boolean, integer), admin.feedback_read(jsonb, boolean), admin.feedback_stats(),
  admin.feature_kill(text, integer, text), admin.feature_restore(text), admin.guard_info(), admin.guard_set(boolean),
  admin.user_timeline(uuid), admin.pref_get(text), admin.pref_set(text, jsonb), admin.alerts_set(jsonb) from public, anon, authenticated;

-- 10. Rezumatul panoului dintr-o singură cerere (în loc de 8); o parte care eșuează nu strică restul
create or replace function admin.dashboard() returns jsonb language plpgsql stable security definer set search_path to ''
as $$
declare r jsonb := jsonb_build_object('ov', admin.overview()); x jsonb;
begin
  begin x := admin.growth(); r := r || jsonb_build_object('growth', x); exception when others then null; end;
  begin x := admin.trends(); r := r || jsonb_build_object('trends', x); exception when others then null; end;
  begin x := admin.feedback_stats(); r := r || jsonb_build_object('fb', x); exception when others then null; end;
  begin x := admin.ai_overview(); r := r || jsonb_build_object('ai', x); exception when others then null; end;
  begin x := admin.health(); r := r || jsonb_build_object('health', x); exception when others then null; end;
  begin x := admin.errors(true); r := r || jsonb_build_object('errors', x); exception when others then null; end;
  begin x := admin.suspicious(); r := r || jsonb_build_object('sus', x); exception when others then null; end;
  return r;
end $$;
revoke all on function admin.dashboard() from public, anon, authenticated;
