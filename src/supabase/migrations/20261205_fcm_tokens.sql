-- aplicația din magazine: tokenurile Firebase Cloud Messaging (aplicată pe proiect)
create table if not exists public.fcm_tokens(
  token text primary key check (length(token) between 20 and 4096),
  user_id uuid not null references auth.users(id) on delete cascade,
  platform text not null default 'android' check (platform in ('android','ios')),
  lang text not null default 'ro' check (lang in ('ro','en')),
  created_at timestamptz not null default now(),
  last_ok timestamptz,
  fails int not null default 0
);
create index if not exists fcm_tokens_user_idx on public.fcm_tokens(user_id);
alter table public.fcm_tokens enable row level security;
revoke all on public.fcm_tokens from anon, authenticated;
grant select, delete on public.fcm_tokens to authenticated;
create policy fcm_own_sel on public.fcm_tokens for select to authenticated using ((select auth.uid()) = user_id);
create policy fcm_own_del on public.fcm_tokens for delete to authenticated using ((select auth.uid()) = user_id);
-- public.register_fcm(p_token, p_platform, p_lang): security definer, mută tokenul la contul conectat, cel mult 10 telefoane pe cont
