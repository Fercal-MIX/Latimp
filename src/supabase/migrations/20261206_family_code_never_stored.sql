-- Codul de familie este cheia de criptare pentru Familie: serverul nu trebuie să-l păstreze niciodată.
-- Aplicațiile mai vechi (până la 1.34) îl trimiteau în user_state.state.fam; triggerul îl scoate la scriere,
-- iar copiile săptămânale nu-l mai iau. La aplicare nu exista niciun rând cu cod (verificat: 0).
create or replace function private.strip_family_code()
returns trigger language plpgsql set search_path = '' as $$
begin
  if new.state ? 'fam' then new.state := new.state - 'fam'; end if;
  return new;
end $$;
revoke all on function private.strip_family_code() from public, anon, authenticated;

drop trigger if exists user_state_strip_fam on public.user_state;
create trigger user_state_strip_fam before insert or update of state on public.user_state
  for each row execute function private.strip_family_code();

update public.user_state set state = state - 'fam' where state ? 'fam';
update private.snap_state set state = state - 'fam' where state ? 'fam';

create or replace function private.snapshot()
 returns jsonb language plpgsql security definer set search_path to '' as $function$
declare d date := current_date; a int; b int;
begin
  delete from private.snap_state where snap_at = d; delete from private.snap_ent where snap_at = d; delete from private.snap_config where snap_at = d;
  insert into private.snap_state(snap_at, user_id, state, rev, updated_at) select d, user_id, state - 'fam', rev, updated_at from public.user_state;
  get diagnostics a = row_count;
  insert into private.snap_ent(snap_at, user_id, row) select d, e.user_id, to_jsonb(e) from public.entitlements e;
  get diagnostics b = row_count;
  insert into private.snap_config(snap_at, value) select d, coalesce(jsonb_object_agg(key, value), '{}'::jsonb) from public.app_config;
  delete from private.snap_state where snap_at < d - 35; delete from private.snap_ent where snap_at < d - 35; delete from private.snap_config where snap_at < d - 35;
  return jsonb_build_object('at', d, 'states', a, 'entitlements', b);
end $function$;
