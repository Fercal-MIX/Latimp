-- 1.41: verificare în doi pași (TOTP) pentru administratori.
-- Un administrator cu factor TOTP verificat are drepturi de administrator doar într-o sesiune aal2
-- (după codul din aplicația de autentificare). Cu admin.settings 'mfa_required' = 'on', regula se aplică
-- tuturor administratorilor. Fără factori și fără regulă, totul merge ca înainte (nimeni nu e blocat).

-- apartenența la administratori (fără verificarea în doi pași): pentru ecranele care doar arată opțiuni
create or replace function private.is_admin_member()
returns boolean language sql stable security definer set search_path = ''
as $$ select exists (select 1 from public.admins a where a.user_id = (select auth.uid())) $$;

-- sesiunea îndeplinește verificarea în doi pași cerută pentru acest cont
create or replace function private.admin_mfa_ok()
returns boolean language sql stable security definer set search_path = ''
as $$
  select coalesce((select auth.jwt() ->> 'aal'), 'aal1') = 'aal2'
      or not (exists (select 1 from auth.mfa_factors f where f.user_id = (select auth.uid()) and f.status = 'verified')
              or exists (select 1 from admin.settings s where s.k = 'mfa_required' and s.v = 'on'))
$$;

-- drepturile de administrator (reguli RLS, funcții): membru + verificarea în doi pași
create or replace function private.is_admin()
returns boolean language sql stable security definer set search_path = ''
as $$ select private.is_admin_member() and private.admin_mfa_ok() $$;

-- aplicația și panoul întreabă doar dacă e administrator; drepturile le dă is_admin()
create or replace function public.am_i_admin()
returns boolean language sql stable set search_path = ''
as $$ select private.is_admin_member() $$;

revoke all on function private.is_admin_member() from public, anon;
revoke all on function private.admin_mfa_ok() from public, anon;
grant execute on function private.is_admin_member() to authenticated;
grant execute on function private.admin_mfa_ok() to authenticated;

-- starea verificării pentru panou (permisă și înainte de cod, ca administratorul s-o poată porni)
create or replace function admin.mfa_status()
returns jsonb language sql stable set search_path = ''
as $$
  select jsonb_build_object(
    'required', exists (select 1 from admin.settings where k = 'mfa_required' and v = 'on'),
    'aal', coalesce((select auth.jwt() ->> 'aal'), 'aal1'),
    'admins', coalesce((select jsonb_agg(jsonb_build_object(
        'email', u.email, 'me', u.id = (select auth.uid()),
        'on', exists (select 1 from auth.mfa_factors f where f.user_id = u.id and f.status = 'verified')) order by u.email)
      from public.admins a join auth.users u on u.id = a.user_id), '[]'::jsonb))
$$;

-- cerută tuturor: doar dintr-o sesiune aal2 și doar dacă toți administratorii au pornit-o (altfel s-ar bloca)
create or replace function admin.mfa_require(p_on boolean)
returns jsonb language plpgsql set search_path = ''
as $$
begin
  if coalesce((select auth.jwt() ->> 'aal'), 'aal1') <> 'aal2' then raise exception 'mfa_required' using errcode = '42501'; end if;
  if p_on and exists (select 1 from public.admins a where not exists
       (select 1 from auth.mfa_factors f where f.user_id = a.user_id and f.status = 'verified')) then
    raise exception 'mfa_missing' using errcode = '42501';
  end if;
  if p_on then
    insert into admin.settings(k, v) values ('mfa_required', 'on') on conflict (k) do update set v = 'on', at = now();
    perform admin.note('mfa_required_on', null, '{}'::jsonb);
  else
    delete from admin.settings where k = 'mfa_required';
    perform admin.note('mfa_required_off', null, '{}'::jsonb);
  end if;
  return admin.mfa_status();
end $$;

-- poarta panoului web: membru, apoi verificarea în doi pași (mfa_status rămâne deschisă), apoi PIN-ul
create or replace function public.admin_call(p_fn text, p_args jsonb default '[]'::jsonb)
returns jsonb language plpgsql security definer set search_path = ''
as $function$
declare
  me uuid := (select auth.uid());
  f record; types oid[]; n int; i int; parts text[] := '{}'; v jsonb; r jsonb;
  has_pin boolean; open_until timestamptz;
  deny text[] := array['note','merge_cfg','run_schedule','daily_report'];
begin
  if me is null or not private.is_admin_member() then raise exception 'not_admin' using errcode = '42501'; end if;
  if p_fn is null or p_fn !~ '^[a-z_]{2,40}$' or p_fn = any(deny) then raise exception 'unknown_function' using errcode = '22023'; end if;
  if p_fn <> 'mfa_status' and not private.admin_mfa_ok() then raise exception 'mfa_required' using errcode = '42501'; end if;
  select p.oid, nullif(p.proargtypes::text,'') as t, p.pronargs, p.prorettype into f
    from pg_catalog.pg_proc p join pg_catalog.pg_namespace s on s.oid = p.pronamespace
   where s.nspname = 'admin' and p.proname = p_fn;
  if not found then raise exception 'unknown_function' using errcode = '22023'; end if;
  if jsonb_typeof(coalesce(p_args,'[]'::jsonb)) <> 'array' then raise exception 'bad_args' using errcode = '22023'; end if;
  n := jsonb_array_length(coalesce(p_args,'[]'::jsonb));
  if n <> f.pronargs then raise exception 'bad_args' using errcode = '22023'; end if;
  has_pin := exists (select 1 from admin.settings where k = 'pin');
  if has_pin and p_fn not in ('pin_status','pin_check') then
    select until into open_until from private.admin_unlock where user_id = me;
    if open_until is null or open_until < now() then raise exception 'pin_required' using errcode = '42501'; end if;
  end if;
  types := coalesce(string_to_array(f.t, ' ')::oid[], '{}');
  for i in 1 .. n loop
    v := p_args -> (i - 1);
    if v is null or jsonb_typeof(v) = 'null' then parts := parts || format('null::%s', pg_catalog.format_type(types[i], null));
    elsif jsonb_typeof(v) in ('object','array') then parts := parts || format('%L::%s', v::text, pg_catalog.format_type(types[i], null));
    else parts := parts || format('%L::%s', v #>> '{}', pg_catalog.format_type(types[i], null)); end if;
  end loop;
  if f.prorettype = 'pg_catalog.void'::pg_catalog.regtype then
    execute format('select admin.%I(%s)', p_fn, array_to_string(parts, ', ')); r := null;
  else
    execute format('select to_jsonb(admin.%I(%s))', p_fn, array_to_string(parts, ', ')) into r;
  end if;
  if (p_fn = 'pin_check' and coalesce((r->>'ok')::boolean, false)) or p_fn = 'pin_set' then
    if p_fn = 'pin_set' then delete from private.admin_unlock where user_id <> me; end if;
    insert into private.admin_unlock(user_id, until) values (me, now() + interval '10 minutes')
      on conflict (user_id) do update set until = excluded.until;
  elsif has_pin and p_fn not in ('pin_status','pin_check') then
    update private.admin_unlock set until = now() + interval '10 minutes' where user_id = me;
  end if;
  return r;
end $function$;
