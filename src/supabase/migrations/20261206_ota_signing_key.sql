-- Cheia de semnare pentru actualizările din aplicație (OTA).
-- Cheia privată o generează funcția ota-sign la prima folosire și stă doar în Vault; nimeni nu o vede.
-- Cheia publică stă în private.ota_pub (și în codul aplicației, care verifică semnătura).
create table if not exists private.ota_pub (kid text primary key, spki text not null, created_at timestamptz not null default now());
alter table private.ota_pub enable row level security;

create or replace function public.ota_key(p_priv text default null, p_pub text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v text;
begin
  select decrypted_secret into v from vault.decrypted_secrets where name = 'latimp_ota_sign';
  if v is null and p_priv is not null and p_pub is not null then
    perform vault.create_secret(p_priv, 'latimp_ota_sign', 'LaTimp: cheia de semnare a actualizărilor din aplicație');
    insert into private.ota_pub(kid, spki) values ('k1', p_pub) on conflict (kid) do nothing;
    v := p_priv;
  end if;
  return jsonb_build_object('priv', v, 'pub', (select spki from private.ota_pub where kid = 'k1'));
end $$;
revoke all on function public.ota_key(text, text) from public, anon, authenticated;
grant execute on function public.ota_key(text, text) to service_role;
