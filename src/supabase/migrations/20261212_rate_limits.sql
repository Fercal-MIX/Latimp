-- Limitarea cererilor (anti-robot), varianta finală aplicată pe 12–14 decembrie 2026
-- (migrațiile rate_limits + rate_limits_fix_take). Fiecare scriere trece prin public.rl_guard,
-- pornită de PostgREST înaintea cererii (pgrst.db_pre_request). Citirile nu se numără.
-- Cheia: contul (dacă e conectat) sau adresa IP. Peste limită: HTTP 429 cu mesaj în română.
-- Limitele se schimbă din tabelul private.rl_rules, fără cod.
create unlogged table if not exists private.rl_hits (k text not null, w timestamptz not null, n int not null default 0, primary key (k, w));
alter table private.rl_hits enable row level security;
create table if not exists private.rl_blocked (k text not null, w timestamptz not null, first_at timestamptz not null default now(), n int not null default 1, alerted boolean not null default false, primary key (k, w));
alter table private.rl_blocked enable row level security;
create table if not exists private.rl_rules (path text primary key, max_auth int not null, max_anon int not null, win int not null, note text);
alter table private.rl_rules enable row level security;

insert into private.rl_rules(path, max_auth, max_anon, win, note) values
 ('*', 300, 120, 60, 'orice scriere, pe minut'),
 ('/user_state', 40, 0, 60, 'salvarea agendei, pe minut'),
 ('/rpc/set_reminders', 30, 0, 60, 'memento-uri, pe minut'),
 ('/rpc/redeem_invite', 10, 0, 3600, 'coduri de invitație: împotriva ghicirii, pe oră'),
 ('/rpc/redeem_referral', 10, 0, 3600, 'coduri de recomandare, pe oră'),
 ('/rpc/register_fcm', 20, 0, 3600, 'notificări, pe oră'),
 ('/rpc/find_poll', 30, 30, 60, 'căutarea unui vot, pe minut'),
 ('/rpc/find_poll_guest', 30, 30, 60, 'căutarea unui vot fără cont, pe minut'),
 ('/rpc/vote_poll', 30, 0, 60, 'voturi, pe minut'),
 ('/rpc/vote_poll_guest', 20, 20, 60, 'voturi fără cont, pe minut'),
 ('/rpc/open_poll', 20, 0, 3600, 'voturi noi, pe oră'),
 ('/polls', 20, 0, 3600, 'voturi noi, pe oră'),
 ('/poll_votes', 60, 0, 60, 'voturi, pe minut'),
 ('/family_blobs', 30, 0, 60, 'familie, pe minut'),
 ('/push_subs', 20, 0, 3600, 'notificări web, pe oră'),
 ('/calendar_feeds', 20, 0, 3600, 'calendar, pe oră'),
 ('/usage_stats', 60, 0, 3600, 'statistici, pe oră'),
 ('/app_errors', 30, 30, 3600, 'rapoarte automate de erori, pe oră'),
 ('/reports', 10, 0, 3600, 'rapoarte, pe oră'),
 ('/rpc/start_trial', 10, 10, 3600, 'perioada de probă, pe oră'),
 ('/rpc/request_withdrawal', 10, 10, 3600, 'retragere, pe oră'),
 ('/rpc/wx_start', 60, 30, 3600, 'vremea, pe oră'),
 ('/rpc/near_start', 60, 30, 3600, 'locuri din apropiere, pe oră'),
 ('/rpc/admin_call', 240, 0, 60, 'panoul de administrare, pe minut')
on conflict (path) do update set max_auth = excluded.max_auth, max_anon = excluded.max_anon, win = excluded.win, note = excluded.note;

create or replace function private.client_ip() returns text language sql stable set search_path = '' as $$
  select coalesce(
    nullif(btrim(split_part(coalesce((current_setting('request.headers', true)::json)->>'cf-connecting-ip', ''), ',', 1)), ''),
    nullif(btrim(split_part(coalesce((current_setting('request.headers', true)::json)->>'x-forwarded-for', ''), ',', 1)), ''),
    nullif(btrim(coalesce((current_setting('request.headers', true)::json)->>'x-real-ip', '')), ''),
    'necunoscut') $$;

-- numără o cerere în fereastra curentă; false = peste limită
create or replace function private.rl_take(p_key text, p_max int, p_win int) returns boolean
language plpgsql security definer set search_path = '' as $$
declare v_w timestamptz := to_timestamp(floor(extract(epoch from clock_timestamp()) / p_win) * p_win); c int;
begin
  if p_max is null then return true; end if;
  if p_max > 0 then
    insert into private.rl_hits as h (k, w, n) values (p_key, v_w, 1)
    on conflict (k, w) do update set n = h.n + 1 returning h.n into c;
    if c <= p_max then return true; end if;
  end if;
  insert into private.rl_blocked as b (k, w) values (p_key, v_w) on conflict (k, w) do update set n = b.n + 1;
  return false;
end $$;
revoke all on function private.rl_take(text, int, int) from public, anon, authenticated;

create or replace function public.rl_guard() returns void
language plpgsql security definer set search_path = '' as $$
declare
  m text := coalesce(current_setting('request.method', true), '');
  p text := coalesce(current_setting('request.path', true), '');
  role text := coalesce((nullif(current_setting('request.jwt.claims', true), '')::json)->>'role', '');
  u uuid; who text; r private.rl_rules; ok boolean := true; why text;
begin
  -- citirile și serverul (cheia de serviciu) nu se limitează
  if current_setting('transaction_read_only', true) = 'on' or m in ('GET', 'HEAD', 'OPTIONS') or role = 'service_role' then return; end if;
  begin
    u := (select auth.uid());
    who := coalesce(u::text, 'ip:' || private.client_ip());
    p := regexp_replace(p, '/+$', '');
    select * into r from private.rl_rules where path = '*';
    if found and not private.rl_take('*|' || who, case when u is null then r.max_anon else r.max_auth end, r.win) then ok := false; why := '*'; end if;
    if ok then
      select * into r from private.rl_rules where path = p;
      if found and not private.rl_take(p || '|' || who, case when u is null then r.max_anon else r.max_auth end, r.win) then ok := false; why := p; end if;
    end if;
  exception when others then
    return; -- o problemă a limitatorului nu blochează aplicația
  end;
  if not ok then
    raise exception 'Prea multe cereri într-un timp scurt. Încearcă din nou peste un minut.'
      using errcode = 'PT429', hint = 'rate_limited:' || why;
  end if;
end $$;
revoke all on function public.rl_guard() from public;
grant execute on function public.rl_guard() to anon, authenticated, service_role;

-- căutarea unui vot devine „volatile”, ca să treacă prin limitator (înainte se puteau ghici coduri la nesfârșit)
alter function public.find_poll_guest(text) volatile;
alter function public.find_poll(text) volatile;

-- funcțiile care oricum cer cont nu mai pot fi apelate fără cont
revoke execute on function public.my_purchases() from anon;
revoke execute on function public.request_withdrawal(text) from anon;
revoke execute on function public.start_trial() from anon;

-- agenda are o mărime maximă (2 MB)
create or replace function private.state_guard() returns trigger language plpgsql set search_path = '' as $$
begin
  if octet_length(new.state::text) > 2000000 then
    raise exception 'Agenda e prea mare pentru sincronizare.' using errcode = 'PT413';
  end if;
  return new;
end $$;
drop trigger if exists user_state_size on public.user_state;
create trigger user_state_size before insert or update of state on public.user_state for each row execute function private.state_guard();

alter role authenticator set pgrst.db_pre_request = 'public.rl_guard';
notify pgrst, 'reload config';

select cron.unschedule('latimp_housekeeping') where exists (select 1 from cron.job where jobname = 'latimp_housekeeping');
select cron.schedule('latimp_housekeeping', '53 3 * * *', $$
  delete from cron.job_run_details where end_time < now() - interval '7 days';
  delete from private.geo_calls where at < now() - interval '2 days';
  delete from private.rl_hits where w < now() - interval '1 day';
  delete from private.rl_blocked where w < now() - interval '30 days';
$$);

-- Setări din panou, aplicate tot pe 12 decembrie (Authentication → Rate Limits):
--   RATE_LIMIT_VERIFY 30 → 120 și RATE_LIMIT_OTP 30 → 90 (pe 5 minute, pe adresă IP);
--   „IP Address Forwarding” pornit (doar pentru cererile cu cheia secretă, folosit de funcția loadtest).
