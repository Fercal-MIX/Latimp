-- 1.41: funcțiile noi din public nu mai pot fi apelate automat de oricine; fiecare migrare dă drepturile explicit
-- (grant execute on function ... to authenticated / anon). Funcțiile existente nu se schimbă.
alter default privileges for role postgres in schema public revoke execute on functions from public, anon, authenticated;
