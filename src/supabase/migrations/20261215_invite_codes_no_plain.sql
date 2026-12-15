-- 1.41: codurile de invitație nu mai stau în clar pe server; sarea amprentelor trece în Vault.
-- Codul nou se arată administratorului o singură dată, la creare. Codurile existente rămân valabile (amprenta nu se schimbă).
do $$
declare old_salt text := (select v from private.secrets where k = 'inv_salt'); before text; after text;
begin
  if old_salt is null then raise exception 'inv_salt lipsește'; end if;
  before := private.code_hash('LT-PROBA-123');
  if not exists (select 1 from vault.secrets where name = 'latimp_inv_salt') then
    perform vault.create_secret(old_salt, 'latimp_inv_salt', 'Sarea pentru amprentele codurilor de invitație');
  end if;
  execute $f$
    create or replace function private.code_hash(p text)
    returns text language sql stable security definer set search_path = ''
    as $b$ select encode(extensions.digest((select decrypted_secret from vault.decrypted_secrets where name = 'latimp_inv_salt')
             || upper(regexp_replace(p, '[^A-Za-z0-9]', '', 'g')), 'sha256'), 'hex') $b$ $f$;
  after := private.code_hash('LT-PROBA-123');
  if before is distinct from after then raise exception 'amprenta s-a schimbat; nimic nu se aplică'; end if;
  delete from private.secrets where k = 'inv_salt';
end $$;

create or replace function admin.create_invite(p_label text, p_max integer, p_expires date)
returns jsonb language plpgsql set search_path = ''
as $$
declare code text; h text;
begin
  code := 'LT' || private.rand_code(10);
  h := private.code_hash(code);
  insert into public.invite_codes(code_hash, created_by, label, max_uses, expires_on)
    values (h, null, left(p_label, 60), greatest(1, least(1000, coalesce(p_max, 1))), p_expires);
  perform admin.note('invite', p_label, jsonb_build_object('max', p_max, 'expires', p_expires));
  return jsonb_build_object('code', code, 'hash', h);  -- singura dată când codul se vede
end $$;

delete from admin.invite_plain;
