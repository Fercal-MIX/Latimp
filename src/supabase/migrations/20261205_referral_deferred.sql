-- 1.28: în perioada de lansare gratuită, luna de la o recomandare nu se consumă: se strânge
-- și pornește când se opresc „gratuit pentru toți” și încep planurile (admin.referrals_release()).
alter table public.entitlements add column if not exists ref_pending_days int not null default 0;

create or replace function private.add_bonus_or_pending(p_user uuid, p_days int, p_free boolean)
returns void language plpgsql security definer set search_path to '' as $$
begin
  if p_free then
    insert into public.entitlements(user_id, ref_pending_days) values (p_user, p_days)
    on conflict (user_id) do update set ref_pending_days = least(3650, public.entitlements.ref_pending_days + p_days), updated_at = now();
  else
    perform private.add_bonus(p_user, p_days);
  end if;
end $$;
revoke all on function private.add_bonus_or_pending(uuid, int, boolean) from public, anon, authenticated;

create or replace function private.redeem_referral(p_code text)
returns jsonb language plpgsql security definer set search_path to '' as $$
declare u uuid := (select auth.uid()); ref uuid; n int; created timestamptz; c jsonb; d int; mx int; nd int; fm boolean;
begin
  if u is null then raise exception 'Trebuie să fii conectat.' using errcode = '28000'; end if;
  select value into c from public.app_config where key = 'app';
  if coalesce((c->'mon'->>'referrals')::boolean, true) = false then return jsonb_build_object('ok', false, 'err', 'off'); end if;
  fm := coalesce((c->'mon'->>'free')::boolean, false);
  d := greatest(1, least(365, coalesce((c->'ref'->>'days')::int, 30)));
  mx := greatest(0, least(1000, coalesce((c->'ref'->>'max')::int, 12)));
  nd := greatest(1, least(365, coalesce((c->'ref'->>'new_days')::int, 30)));
  if private.too_many('ref') then return jsonb_build_object('ok', false, 'err', 'rate'); end if;
  if exists (select 1 from public.referral_uses where user_id = u) then return jsonb_build_object('ok', false, 'err', 'used'); end if;
  select user_id into ref from public.referral_codes where code = upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
  if ref is null then insert into private.code_attempts(user_id, kind) values (u, 'ref'); return jsonb_build_object('ok', false, 'err', 'invalid'); end if;
  if ref = u then return jsonb_build_object('ok', false, 'err', 'self'); end if;
  select au.created_at into created from auth.users au where au.id = u;
  if created < now() - make_interval(days => nd) then return jsonb_build_object('ok', false, 'err', 'old_account'); end if;
  perform pg_advisory_xact_lock(hashtext(ref::text));
  select count(*) into n from public.referral_uses where referrer = ref and rewarded;
  insert into public.referral_uses(user_id, referrer, rewarded) values (u, ref, n < mx);
  perform private.add_bonus_or_pending(u, d, fm);
  if n < mx then perform private.add_bonus_or_pending(ref, d, fm); end if;
  return jsonb_build_object('ok', true, 'days', d, 'deferred', fm, 'access', private.my_access());
end $$;

-- luna strânsă apare în accesul utilizatorului (aplicația scrie „începe când pornesc planurile”)
create or replace function private.my_ref_pending() returns int language sql stable security definer set search_path to '' as $$
  select coalesce((select ref_pending_days from public.entitlements where user_id = (select auth.uid())), 0) $$;

create or replace function public.get_my_access() returns jsonb language sql stable set search_path to '' as $$
  select private.my_access() || jsonb_build_object('ref_pending', private.my_ref_pending()) $$;

-- pornirea planurilor: zilele strânse devin acces, de acum înainte
create or replace function admin.referrals_release() returns jsonb language plpgsql security definer set search_path to '' as $$
declare n int;
begin
  update public.entitlements set bonus_until = greatest(coalesce(bonus_until, now()), now()) + make_interval(days => ref_pending_days), ref_pending_days = 0, updated_at = now()
  where ref_pending_days > 0;
  get diagnostics n = row_count;
  return jsonb_build_object('released', n);
end $$;
