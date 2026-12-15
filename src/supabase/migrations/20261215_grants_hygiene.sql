-- 1.41: igienă de drepturi (P1 din raportul de lansare).
-- calendar_feeds: aplicația citește/scrie doar propriul rând (RLS); fără cont nimic, și nimeni nu golește tabelul.
revoke all on table public.calendar_feeds from anon;
revoke truncate, references, trigger on table public.calendar_feeds from authenticated;
-- poll_guest_votes: voturile fără cont intră doar prin funcții; proprietarul votului doar citește (RLS).
revoke all on table public.poll_guest_votes from anon, authenticated;
grant select on table public.poll_guest_votes to authenticated;
-- tabelele noi din public nu mai primesc automat drepturi pentru anon/authenticated: fiecare migrare le dă explicit.
alter default privileges for role postgres in schema public revoke all on tables from anon, authenticated;
alter default privileges for role postgres in schema public revoke all on sequences from anon, authenticated;
