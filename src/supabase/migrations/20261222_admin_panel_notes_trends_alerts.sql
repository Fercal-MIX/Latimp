-- Aplicată pe 22.12.2026 (migrarea admin_panel_notes_trends_alerts):
-- tipurile de alerte alese din panou, alertă la raport nou, notificare de test, notițele administratorului, tendințe pe 7 zile.
create or replace function private.alert(p_kind text, p_sig text, p_title text, p_body text default ''::text)
 returns boolean language plpgsql security definer set search_path to ''
as $function$
declare a private.alerts; sec text; rid bigint;
begin
  if p_kind <> 'test' and exists (select 1 from admin.settings where k = 'alerts_off' and v::jsonb ? p_kind) then return false; end if;
  select * into a from private.alerts where sig = p_sig and at > now() - interval '1 hour' order by at desc limit 1;
  if found then update private.alerts set n = n + 1, last_at = now() where id = a.id; return false; end if;
  if (select count(*) from private.alerts where at > now() - interval '1 hour') >= 30 then return false; end if;
  insert into private.alerts(kind, sig, title, body) values (p_kind, p_sig, left(p_title, 120), left(coalesce(p_body, ''), 600)) returning * into a;
  select decrypted_secret into sec from vault.decrypted_secrets where name = 'latimp_cron';
  if sec is not null then
    select net.http_post('https://jzcwmucmxxedvwbtzrvp.supabase.co/functions/v1/alert',
      jsonb_build_object('id', a.id, 'kind', a.kind, 'title', a.title, 'body', a.body),
      headers := jsonb_build_object('Content-Type', 'application/json', 'x-cron-secret', sec), timeout_milliseconds := 30000) into rid;
    update private.alerts set sent_at = now(), req = rid where id = a.id;
  end if;
  return true;
exception when others then
  return false;
end $function$;

create or replace function private.report_alert() returns trigger language plpgsql security definer set search_path to ''
as $$
begin
  perform private.alert('report', 'rep:' || new.id::text, 'Raport nou în LaTimp',
    coalesce(new.kind, 'raport') || ': ' || left(coalesce(new.body, ''), 200));
  return null;
exception when others then return null;
end $$;
drop trigger if exists reports_alert on public.reports;
create trigger reports_alert after insert on public.reports for each row execute function private.report_alert();
revoke all on function private.report_alert() from public, anon, authenticated;

create or replace function admin.alerts_info(p_lim integer default 15) returns jsonb language sql stable security definer set search_path to ''
as $$
  select jsonb_build_object(
    'off', coalesce((select v::jsonb from admin.settings where k = 'alerts_off'), '[]'::jsonb),
    'recent', coalesce((select jsonb_agg(x order by x.id desc) from (select id, at, kind, title, body, n, sent_at from private.alerts order by id desc limit least(greatest(p_lim, 1), 50)) x), '[]'::jsonb));
$$;
create or replace function admin.alerts_set(p_off jsonb) returns jsonb language plpgsql security definer set search_path to ''
as $$
begin
  if jsonb_typeof(p_off) <> 'array' or exists (select 1 from jsonb_array_elements_text(p_off) e where e not in ('error','report','errors','reminders','cron','bot','db')) then
    raise exception 'Tip de alertă necunoscut';
  end if;
  insert into admin.settings(k, v, at) values ('alerts_off', p_off::text, now()) on conflict (k) do update set v = excluded.v, at = now();
  return p_off;
end $$;
create or replace function admin.alert_test() returns boolean language sql security definer set search_path to ''
as $$ select private.alert('test', 'test:' || extract(epoch from now())::bigint, 'Test din panoul LaTimp Admin', 'Dacă vezi asta, notificările pentru administratori merg.'); $$;

create or replace function admin.notes_get() returns jsonb language sql stable security definer set search_path to ''
as $$ select coalesce((select jsonb_build_object('v', v, 'at', at) from admin.settings where k = 'notes'), jsonb_build_object('v', '', 'at', null)); $$;
create or replace function admin.notes_set(p_v text) returns timestamptz language plpgsql security definer set search_path to ''
as $$
declare t timestamptz := now();
begin
  if length(coalesce(p_v, '')) > 20000 then raise exception 'Notițele au maximum 20.000 de caractere'; end if;
  insert into admin.settings(k, v, at) values ('notes', coalesce(p_v, ''), t) on conflict (k) do update set v = excluded.v, at = t;
  return t;
end $$;

create or replace function admin.trends() returns jsonb language sql stable security definer set search_path to ''
as $$
  select jsonb_build_object(
    'new7', (select count(*) from auth.users where created_at > now() - interval '7 days'),
    'new_prev7', (select count(*) from auth.users where created_at > now() - interval '14 days' and created_at <= now() - interval '7 days'),
    'reports7', (select count(*) from public.reports where created_at > now() - interval '7 days'),
    'reports_prev7', (select count(*) from public.reports where created_at > now() - interval '14 days' and created_at <= now() - interval '7 days'),
    'errors7', (select count(*) from public.app_errors where at > now() - interval '7 days'),
    'errors_prev7', (select count(*) from public.app_errors where at > now() - interval '14 days' and at <= now() - interval '7 days'));
$$;
revoke all on function admin.alerts_info(integer), admin.alerts_set(jsonb), admin.alert_test(), admin.notes_get(), admin.notes_set(text), admin.trends() from public, anon, authenticated;
