-- 1.27: activitate suspectă (admin.suspicious), în raportul din panou (admin.report_now) și un index pentru memento-urile trimise
-- textul complet al funcțiilor e în baza de date; aici e forma aplicată
create or replace function admin.suspicious()
returns jsonb language sql stable set search_path to '' as $$
  with
  codes as (select user_id, count(*) n from private.code_attempts where at > now() - interval '24 hours' group by 1 having count(*) >= 10),
  geo as (select uid, count(*) n from private.geo_calls where at > now() - interval '1 hour' and uid is not null group by 1 having count(*) >= 25),
  geo_anon as (select count(*) n from private.geo_calls where at > now() - interval '1 hour' and uid is null),
  ai as (select user_id, sum(calls) n from private.ai_usage where day = current_date group by 1 order by 2 desc limit 3),
  e as (select count(*) filter (where at > now() - interval '24 hours') d1,
               count(*) filter (where at <= now() - interval '24 hours' and at > now() - interval '8 days') / 7.0 avg7
        from public.app_errors where at > now() - interval '8 days'),
  u as (select count(*) filter (where created_at > now() - interval '24 hours') d1,
               count(*) filter (where created_at <= now() - interval '24 hours' and created_at > now() - interval '8 days') / 7.0 avg7
        from auth.users where created_at > now() - interval '8 days'),
  r as (select count(*) n from public.reports where created_at > now() - interval '24 hours'),
  v as (select count(*) n from public.poll_guest_votes where voted_at > now() - interval '24 hours'),
  m as (select count(*) n from public.mail_optout where at > now() - interval '24 hours')
  select jsonb_build_object(
    'codes', (select coalesce(jsonb_agg(jsonb_build_object('user', user_id, 'n', n)), '[]') from codes),
    'geo', (select coalesce(jsonb_agg(jsonb_build_object('user', uid, 'n', n)), '[]') from geo),
    'ai_top', (select coalesce(jsonb_agg(jsonb_build_object('user', user_id, 'n', n)), '[]') from ai),
    'alerts', (select coalesce(jsonb_agg(t), '[]') from (
      select 'Cineva a încercat ' || n || ' coduri de invitație în 24 de ore (cont ' || left(user_id::text, 8) || '…). Poate ghicește coduri.' t from codes
      union all select 'Un cont a cerut vremea sau locurile de ' || n || ' ori în ultima oră (' || left(uid::text, 8) || '…).' from geo
      union all select 'Cereri de vreme fără cont: ' || n || ' în ultima oră (limita e 100).' from geo_anon where n >= 80
      union all select 'Erori: ' || d1 || ' în 24 de ore, față de ' || round(avg7, 1) || ' pe zi în medie. Vezi fila Erori.' from e where d1 >= 20 and d1 > 3 * avg7
      union all select 'Conturi noi: ' || d1 || ' în 24 de ore, față de ' || round(avg7, 1) || ' pe zi. Pot fi roboți.' from u where d1 >= 20 and d1 > 5 * avg7
      union all select 'Rapoarte: ' || n || ' în 24 de ore. Verifică dacă nu e spam.' from r where n >= 20
      union all select 'Voturi fără cont: ' || n || ' în 24 de ore. Pot fi roboți.' from v where n >= 200
      union all select 'Dezabonări de la e-mail: ' || n || ' în 24 de ore. Verifică memento-urile trimise.' from m where n >= 10
    ) x)
  );
$$;
revoke all on function admin.suspicious() from public, anon, authenticated;
-- admin.report_now() adaugă cheia 'suspicious' = admin.suspicious()->'alerts'
create index if not exists reminders_sent_idx on public.reminders (sent_at) where sent_at is not null;
