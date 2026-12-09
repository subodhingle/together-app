begin;
create function public.expired_together_media()
returns table(path text, event_id uuid) language sql security invoker set search_path = '' as $$
  select e.media, e.id from public.events e
  inner join public.rooms r on r.id = e.room_id
  where e.media is not null and e.created_at < now() - make_interval(days => r.retention_days)
  order by e.created_at
  limit 200
$$;
revoke execute on function public.expired_together_media() from public, anon, authenticated;
grant execute on function public.expired_together_media() to service_role;
grant select on public.rooms to service_role;
grant select, delete on public.events to service_role;
commit;