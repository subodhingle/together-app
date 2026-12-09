begin;
create extension if not exists pgcrypto with schema extensions;
create table public.rooms (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users on delete cascade,
  invite text unique,
  invite_until timestamptz,
  anniversary date not null default current_date,
  retention_days integer not null default 90 check (retention_days between 7 and 365)
);
create table public.members (
  user_id uuid primary key references auth.users on delete cascade,
  room_id uuid not null references public.rooms on delete cascade,
  typing_until timestamptz,
  read_until timestamptz
);
create table public.events (
  id uuid primary key,
  room_id uuid not null references public.rooms on delete cascade,
  sender uuid not null references auth.users on delete cascade,
  kind text not null check (kind in ('text','status','nudge','answer','photo','video','voice','reaction')),
  body text not null default '' check (length(body) <= 8000),
  media text generated always as (
    case when kind in ('photo','video','voice') then room_id::text || '/' || sender::text || '/' || id::text end
  ) stored,
  created_at timestamptz not null default now()
);
create index events_room_time on public.events(room_id, created_at desc, id desc);
create table public.pair_limits (user_id uuid primary key, started timestamptz not null, tries int not null);
alter table public.rooms enable row level security;
alter table public.members enable row level security;
alter table public.events enable row level security;
alter table public.pair_limits enable row level security;
revoke all on public.rooms, public.members, public.events, public.pair_limits from anon, authenticated;

create function public.my_room() returns uuid language sql stable security definer set search_path = '' as $$
  select room_id from public.members where user_id = auth.uid()
$$;
create function public.pair_room(code text default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare uid uuid := auth.uid(); rid uuid; candidate text; attempt integer;
begin
  if uid is null then raise exception 'Sign in first'; end if;
  perform pg_advisory_xact_lock(hashtextextended(uid::text, 0));
  rid := public.my_room();
  if rid is not null then return rid; end if;
  if code is null then
    insert into public.rooms(owner_id) values(uid) returning id into rid;
  else
    insert into public.pair_limits values(uid, now(), 1)
    on conflict (user_id) do update set
      tries = case when pair_limits.started < now() - interval '15 minutes' then 1 else least(pair_limits.tries + 1, 11) end,
      started = case when pair_limits.started < now() - interval '15 minutes' then now() else pair_limits.started end
    returning tries into attempt;
    if attempt > 10 or code !~ '^[0-9]{6}$' then return null; end if;
    select id into rid from public.rooms where invite = code and invite_until > now() for update;
    if rid is null then return null; end if;
    update public.rooms set invite = null, invite_until = null where id = rid;
  end if;
  insert into public.members(user_id, room_id) values(uid, rid);
  return rid;
end
$$;
create function public.new_invite() returns text
language plpgsql security definer set search_path = '' as $$
declare rid uuid := public.my_room(); candidate text; digits bytea; value int;
begin
  if rid is null then return null; end if;
  perform 1 from public.rooms where id = rid and owner_id = auth.uid() for update;
  if not found or (select count(*) from public.members where room_id = rid) >= 2 then return null; end if;
  loop
    digits := extensions.gen_random_bytes(3);
    value := get_byte(digits,0)*65536 + get_byte(digits,1)*256 + get_byte(digits,2);
    if value >= 16000000 then continue; end if;
    candidate := lpad((value % 1000000)::text, 6, '0');
    begin
      update public.rooms set invite = candidate, invite_until = now() + interval '10 minutes' where id = rid;
      return candidate;
    exception when unique_violation then null;
    end;
  end loop;
end
$$;
create function public.room_info() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', r.id, 'anniversary', r.anniversary, 'retention_days', r.retention_days,
    'invite', case when r.owner_id = auth.uid() and r.invite_until > now() then r.invite end,
    'partner', p.user_id, 'typing_until', p.typing_until, 'read_until', p.read_until)
  from public.rooms r left join public.members p on p.room_id = r.id and p.user_id <> auth.uid()
  where r.id = public.my_room()
$$;
create function public.room_settings(day date, days integer) returns void
language sql security definer set search_path = '' as $$
  update public.rooms set anniversary = day, retention_days = days where id = public.my_room()
$$;
create function public.presence(typing boolean, seen boolean) returns void
language sql security definer set search_path = '' as $$
 update public.members set typing_until = case when typing then now() + interval '6 seconds' else typing_until end,
 read_until = case when seen then now() else read_until end where user_id = auth.uid()
$$;
create policy events_read on public.events for select to authenticated using (room_id = (select public.my_room()));
create policy events_add on public.events for insert to authenticated with check (room_id = (select public.my_room()) and sender = (select auth.uid()));
grant select on public.events to authenticated;
grant insert(id,room_id,sender,kind,body) on public.events to authenticated;
revoke execute on function public.my_room(), public.pair_room(text), public.new_invite(),
  public.room_info(), public.room_settings(date,integer), public.presence(boolean,boolean) from public, anon;
grant execute on function public.my_room(), public.pair_room(text), public.new_invite(),
  public.room_info(), public.room_settings(date,integer), public.presence(boolean,boolean) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values ('together','together',false,20000000,array['image/jpeg','video/mp4','audio/mp4']);
create policy couple_media_read on storage.objects for select to authenticated using (
  bucket_id = 'together' and split_part(name,'/',1) = (select public.my_room())::text
);
create policy couple_media_add on storage.objects for insert to authenticated with check (
  bucket_id = 'together' and split_part(name,'/',1) = (select public.my_room())::text
  and split_part(name,'/',2) = (select auth.uid())::text
  and name ~ '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}$'
);
commit;