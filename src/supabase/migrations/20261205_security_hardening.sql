-- LaTimp 1.31: întărirea serverului după testul de securitate (5 decembrie 2026)

-- 1. Coada de memento-uri nu mai poate fi umplută de un singur cont.
--    Înainte: un cont putea pune oricâte memento-uri „acum” (200 la fiecare apel), iar trimițătorul ia 300 la 5 minute,
--    deci memento-urile celorlalți întârziau ore întregi.
--    Acum: cel mult 300 de memento-uri netrimise pe cont, iar trimițătorul ia cel mult 30 pe cont la o rulare.
create or replace function private.set_reminders(p jsonb)
 returns integer
 language plpgsql
 security definer
 set search_path to ''
as $function$
declare u uuid := (select auth.uid()); n int; room int;
begin
  if u is null then raise exception 'Trebuie să fii conectat.' using errcode = '28000'; end if;
  if jsonb_typeof(coalesce(p, '[]')) <> 'array' then raise exception 'Format greșit.' using errcode = '22023'; end if;
  -- shortcut: un termen schimbat cu mai puțin de 10 minute înainte de memento își păstrează memento-ul vechi; marja acoperă ceasul telefonului și pauza de 5 minute a trimițătorului
  delete from public.reminders where user_id = u and sent_at is null and at > now() + interval '10 minutes';
  delete from public.reminders where user_id = u and sent_at < now() - interval '30 days';
  -- loc rămas sub plafonul de 300 de memento-uri netrimise
  select greatest(0, 300 - count(*)) into room from public.reminders where user_id = u and sent_at is null;
  insert into public.reminders(user_id, at, title, body, tag, mail)
  select u, (e->>'at')::timestamptz, left(coalesce(nullif(btrim(e->>'title'), ''), 'LaTimp'), 120), left(coalesce(e->>'body', ''), 300), left(e->>'tag', 60), coalesce((e->>'mail')::boolean, false)
  from jsonb_array_elements(coalesce(p, '[]')) with ordinality a(e, i)
  where i <= least(200, room) and (e->>'at') is not null and (e->>'at')::timestamptz > now() - interval '5 minutes' and (e->>'at')::timestamptz < now() + interval '400 days'
    and not exists (select 1 from public.reminders r where r.user_id = u and r.sent_at is null and r.at = (e->>'at')::timestamptz and r.tag is not distinct from left(e->>'tag', 60));
  get diagnostics n = row_count;
  return n;
end $function$;

create or replace function public.claim_reminders(p_limit integer)
 returns table(id bigint, user_id uuid, title text, body text, tag text, mail boolean)
 language sql
 security definer
 set search_path to ''
as $function$
  -- cel mult 30 pe cont la o rulare, ca un cont să nu întârzie memento-urile celorlalți;
  -- „sent_at is null” în update: două rulări în paralel nu iau același rând
  update public.reminders r set sent_at = now()
  where r.sent_at is null and r.id in (
    select s.id from (
      select x.id, x.at, row_number() over (partition by x.user_id order by x.at) as rn
      from public.reminders x
      where x.sent_at is null and x.at <= now() and x.at >= now() - interval '24 hours'
    ) s where s.rn <= 30
    order by s.at limit least(greatest(coalesce(p_limit, 300), 1), 1000))
  returning r.id, r.user_id, r.title, r.body, r.tag, r.mail $function$;
revoke all on function public.claim_reminders(integer) from public, anon, authenticated;

-- 2. Notificările web pleacă doar spre serviciile de notificări ale browserelor.
--    Înainte: orice adresă https era acceptată, deci serverul trimitea cereri spre adrese alese de oricine (SSRF).
alter table public.push_subs drop constraint if exists push_subs_endpoint_check;
alter table public.push_subs add constraint push_subs_endpoint_check check (
  char_length(endpoint) <= 1000 and endpoint ~ '^https://(fcm\.googleapis\.com|updates\.push\.services\.mozilla\.com|[a-z0-9.-]+\.notify\.windows\.com|web\.push\.apple\.com|[a-z0-9-]+\.push\.apple\.com)/');

-- 3. PIN-ul panoului de administrare: blocarea crește la fiecare serie de 5 încercări greșite
--    (5 minute, apoi 10, 20… până la 24 de ore), în loc de 5 minute de fiecare dată.
create or replace function admin.pin_check(p_pin text)
 returns jsonb
 language plpgsql
 set search_path to ''
as $function$
declare h text; lk timestamptz; f int; nl int; mins int;
begin
  select v into h from admin.settings where k = 'pin';
  if h is null then return jsonb_build_object('ok', true, 'set', false); end if;
  select v::timestamptz into lk from admin.settings where k = 'pin_lock';
  if lk > now() then return jsonb_build_object('ok', false, 'locked_until', lk); end if;
  if extensions.crypt(coalesce(p_pin,''), h) = h then
    delete from admin.settings where k in ('pin_fails','pin_lock','pin_locks');
    return jsonb_build_object('ok', true);
  end if;
  insert into admin.settings(k, v) values ('pin_fails', '1') on conflict (k) do update set v = (admin.settings.v::int + 1)::text, at = now()
    returning v::int into f;
  if f >= 5 then
    insert into admin.settings(k, v) values ('pin_locks', '1') on conflict (k) do update set v = (admin.settings.v::int + 1)::text, at = now()
      returning v::int into nl;
    mins := least(1440, 5 * power(2, least(nl, 10) - 1)::int);
    insert into admin.settings(k, v) values ('pin_lock', (now() + make_interval(mins => mins))::text) on conflict (k) do update set v = excluded.v, at = now();
    delete from admin.settings where k = 'pin_fails';
    perform admin.note('pin_locked', null, jsonb_build_object('minutes', mins));
    return jsonb_build_object('ok', false, 'locked_until', now() + make_interval(mins => mins));
  end if;
  return jsonb_build_object('ok', false, 'left', 5 - f);
end $function$;
