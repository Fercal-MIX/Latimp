-- Alerte pentru administratori (12–14 decembrie 2026; migrațiile alerts, alerts_bot_detection, alerts_bot_single).
-- Orice eroare nouă din aplicație, memento-uri care nu pleacă, joburi eșuate, roboți opriți de limitator,
-- baza de date aproape plină. Fiecare cauză (sig) trimite cel mult o alertă pe oră, prin funcția „alert”
-- (telefon prin FCM, browser, e-mail dacă sunt setate SMTP_USER/SMTP_PASS). Cel mult 30 de alerte pe oră în total.
create table if not exists private.alerts (
  id bigint generated always as identity primary key,
  at timestamptz not null default now(),
  kind text not null, sig text not null, title text not null, body text not null default '',
  n int not null default 1, last_at timestamptz not null default now(), sent_at timestamptz, req bigint);
alter table private.alerts enable row level security;
create index if not exists alerts_sig_at on private.alerts(sig, at desc);

create or replace function private.alert(p_kind text, p_sig text, p_title text, p_body text default '')
returns boolean language plpgsql security definer set search_path = '' as $$
declare a private.alerts; sec text; rid bigint;
begin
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
  return false; -- alertele nu au voie să strice nimic
end $$;
revoke all on function private.alert(text, text, text, text) from public, anon, authenticated;

-- orice eroare nouă din aplicație (amprentă nevăzută în ultimele 24 de ore) -> alertă imediat
create or replace function private.error_alert() returns trigger language plpgsql security definer set search_path = '' as $$
begin
  if not exists (select 1 from public.app_errors e where e.fp = new.fp and e.id <> new.id and e.at > now() - interval '24 hours') then
    perform private.alert('error', 'err:' || coalesce(new.fp, md5(coalesce(new.message, ''))),
      'Eroare nouă în aplicație',
      left(coalesce(new.message, '?'), 200) || ' · ' || coalesce(new.platform, '?') || ' · v' || coalesce(new.ver, '?') || coalesce(' · ' || new.screen, ''));
  end if;
  return null;
exception when others then return null;
end $$;
drop trigger if exists app_errors_alert on public.app_errors;
create trigger app_errors_alert after insert on public.app_errors for each row execute function private.error_alert();

-- verificarea la 5 minute. O cerere refuzată (429) anulează tot ce a scris, deci roboții se recunosc
-- după contoarele ajunse la limită (cererile permise se salvează).
create or replace function private.monitor() returns jsonb language plpgsql security definer set search_path = '' as $$
declare r record; c int; s bigint; out jsonb := '{}'::jsonb; bots text; nsrc int;
begin
  select count(*) into c from public.reminders where sent_at is null and at < now() - interval '15 minutes' and at > now() - interval '1 day';
  if c > 0 then perform private.alert('reminders', 'rem:late', 'Memento-urile nu pleacă', c || ' memento-uri așteaptă de peste 15 minute. Verifică funcția send-reminders.'); end if;
  out := out || jsonb_build_object('late_reminders', c);
  for r in select j.jobname, d.return_message from cron.job_run_details d join cron.job j on j.jobid = d.jobid
           where d.status = 'failed' and d.end_time > now() - interval '10 minutes' loop
    perform private.alert('cron', 'cron:' || r.jobname, 'Job programat eșuat: ' || r.jobname, left(coalesce(r.return_message, ''), 300));
  end loop;
  select count(*) into c from public.app_errors where at > now() - interval '10 minutes';
  if c >= 20 then perform private.alert('errors', 'err:spike', 'Multe erori în aplicație', c || ' erori în ultimele 10 minute.'); end if;
  out := out || jsonb_build_object('errors_10m', c);
  select string_agg(scope || ' (limita ' || lim || ')', ', ' order by scope), count(distinct who)
    into bots, nsrc
  from (select split_part(h.k, '|', 1) scope, split_part(h.k, '|', 2) who,
               case when split_part(h.k, '|', 2) like 'ip:%' then l.max_anon else l.max_auth end lim
        from private.rl_hits h join private.rl_rules l on l.path = split_part(h.k, '|', 1)
        where h.w > now() - interval '10 minutes' - make_interval(secs => l.win)
          and h.n >= case when split_part(h.k, '|', 2) like 'ip:%' then l.max_anon else l.max_auth end) x;
  if bots is not null then
    perform private.alert('bot', 'bot', 'Cereri blocate (posibil robot)',
      nsrc || ' surse au atins limita la: ' || bots || '. Cererile în plus au primit „Prea multe cereri”.');
  end if;
  s := pg_database_size(current_database());
  if s > 400 * 1024 * 1024 then perform private.alert('db', 'db:size', 'Baza de date aproape plină', pg_size_pretty(s) || ' din 500 MB.'); end if;
  out := out || jsonb_build_object('db_bytes', s);
  return out;
end $$;
revoke all on function private.monitor() from public, anon, authenticated;

select cron.unschedule('latimp_monitor') where exists (select 1 from cron.job where jobname = 'latimp_monitor');
select cron.schedule('latimp_monitor', '*/5 * * * *', 'select private.monitor()');
