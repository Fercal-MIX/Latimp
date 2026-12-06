-- Curățenie zilnică: jurnalul joburilor programate (creștea cu ~135 MB pe an) și urmele apelurilor de vreme/locație.
select cron.unschedule('latimp_housekeeping') where exists (select 1 from cron.job where jobname = 'latimp_housekeeping');
select cron.schedule('latimp_housekeeping', '53 3 * * *', $$
  delete from cron.job_run_details where end_time < now() - interval '7 days';
  delete from private.geo_calls where at < now() - interval '2 days';
$$);
