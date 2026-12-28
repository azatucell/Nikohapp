begin;
create table public.profiles (
 id uuid primary key references auth.users(id) on delete cascade,
 name text not null check(char_length(name) between 2 and 45),
 age int not null check(age between 18 and 100),
 city text not null check(char_length(city) between 2 and 60),
 gender text not null check(gender in ('woman','man')),
 seeking text not null check(seeking in ('woman','man')),
 bio text not null default '' check(char_length(bio)<=600),
 interests text not null default '' check(char_length(interests)<=150),
 photo text not null default '' check(photo='' or (photo like 'data:image/jpeg;base64,%' and char_length(photo)<250000)),
 created_at timestamptz not null default now()
);
create table public.blocks (
 blocker uuid references public.profiles(id) on delete cascade,
 blocked uuid references public.profiles(id) on delete cascade,
 created_at timestamptz default now(), primary key(blocker,blocked), check(blocker<>blocked)
);
create table public.likes (
 sender uuid references public.profiles(id) on delete cascade,
 recipient uuid references public.profiles(id) on delete cascade,
 created_at timestamptz default now(), primary key(sender,recipient), check(sender<>recipient)
);
create table public.messages (
 id bigint generated always as identity primary key,
 sender uuid not null references public.profiles(id) on delete cascade,
 recipient uuid not null references public.profiles(id) on delete cascade,
 body text not null check(char_length(trim(body)) between 1 and 1000),
 created_at timestamptz not null default now(), check(sender<>recipient)
);
create table public.reports (
 id bigint generated always as identity primary key,
 reporter uuid not null references public.profiles(id) on delete cascade,
 reported uuid not null references public.profiles(id) on delete cascade,
 reason text not null check(char_length(trim(reason)) between 3 and 500),
 created_at timestamptz not null default now(), check(reporter<>reported)
);
create index on public.blocks(blocked);
create index on public.likes(recipient);
create index on public.messages(sender,recipient,created_at);
create index on public.messages(recipient,sender,created_at);
create index on public.reports(reporter);
create index on public.reports(reported);
alter table public.profiles enable row level security;
alter table public.blocks enable row level security;
alter table public.likes enable row level security;
alter table public.messages enable row level security;
alter table public.reports enable row level security;
revoke all on public.profiles,public.blocks,public.likes,public.messages,public.reports from anon,authenticated;
grant select,insert,update,delete on public.profiles to authenticated;
grant select,insert,delete on public.blocks,public.likes to authenticated;
grant select,insert on public.messages to authenticated;
grant insert on public.reports to authenticated;
grant usage,select on sequence public.messages_id_seq,public.reports_id_seq to authenticated;
create policy block_read on public.blocks for select to authenticated using ((select auth.uid()) in (blocker,blocked));
create policy block_create on public.blocks for insert to authenticated with check (blocker=(select auth.uid()));
create policy block_remove on public.blocks for delete to authenticated using (blocker=(select auth.uid()));
create policy profile_read on public.profiles for select to authenticated using (
 id=(select auth.uid()) or not exists(select 1 from public.blocks b where (b.blocker=(select auth.uid()) and b.blocked=id) or (b.blocked=(select auth.uid()) and b.blocker=id))
);
create policy profile_create on public.profiles for insert to authenticated with check(id=(select auth.uid()));
create policy profile_update on public.profiles for update to authenticated using(id=(select auth.uid())) with check(id=(select auth.uid()));
create policy profile_delete on public.profiles for delete to authenticated using(id=(select auth.uid()));
create policy like_read on public.likes for select to authenticated using (
 (select auth.uid()) in (sender,recipient) and not exists(select 1 from public.blocks b where (b.blocker=sender and b.blocked=recipient) or (b.blocker=recipient and b.blocked=sender))
);
create policy like_insert on public.likes for insert to authenticated with check (
 sender=(select auth.uid()) and not exists(select 1 from public.blocks b where (b.blocker=sender and b.blocked=recipient) or (b.blocker=recipient and b.blocked=sender))
);
create policy like_delete on public.likes for delete to authenticated using(sender=(select auth.uid()));
create policy chat_read on public.messages for select to authenticated using (
 (select auth.uid()) in (sender,recipient) and not exists(select 1 from public.blocks b where (b.blocker=sender and b.blocked=recipient) or (b.blocker=recipient and b.blocked=sender))
);
create policy chat_insert on public.messages for insert to authenticated with check (
 sender=(select auth.uid()) and
 exists(select 1 from public.likes l where l.sender=messages.sender and l.recipient=messages.recipient)
 and exists(select 1 from public.likes l where l.sender=messages.recipient and l.recipient=messages.sender)
 and not exists(select 1 from public.blocks b where (b.blocker=messages.sender and b.blocked=messages.recipient) or (b.blocker=messages.recipient and b.blocked=messages.sender))
);
create policy report_insert on public.reports for insert to authenticated with check(reporter=(select auth.uid()));
commit;
