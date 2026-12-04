-- 1.26: dezabonarea de la memento-urile pe e-mail și păstrarea limitată a datelor tehnice (aplicată pe proiect)
create table if not exists public.mail_optout(
  user_id uuid primary key references auth.users(id) on delete cascade,
  at timestamptz not null default now()
);
alter table public.mail_optout enable row level security;
revoke all on public.mail_optout from anon, authenticated;
grant select, delete on public.mail_optout to authenticated;
create policy mail_optout_own_sel on public.mail_optout for select to authenticated using ((select auth.uid()) = user_id);
create policy mail_optout_own_del on public.mail_optout for delete to authenticated using ((select auth.uid()) = user_id);

select cron.schedule('latimp_retention','41 3 * * *',$$
  delete from public.app_errors where at < now() - interval '90 days';
  delete from public.reports where created_at < now() - interval '12 months' and shot_path is null;
  delete from private.ai_usage where day < current_date - 400;
$$);
