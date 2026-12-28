-- Applied on the dedicated Nikohapp project.
create schema if not exists nikoh_account_private;
revoke all on schema nikoh_account_private from public,anon,authenticated;
grant usage on schema nikoh_account_private to service_role;
create table if not exists nikoh_account_private.recovery_codes(user_id uuid primary key references auth.users(id) on delete cascade, code_hash text not null check(length(code_hash)=64), created_at timestamptz not null default now());
create table if not exists nikoh_account_private.rate_limits(k text primary key, n integer not null, expires_at timestamptz not null);
alter table nikoh_account_private.recovery_codes enable row level security;
alter table nikoh_account_private.rate_limits enable row level security;
grant select,insert,update,delete on all tables in schema nikoh_account_private to service_role;
create or replace function public.nikoh_code_set(uid uuid, h text) returns void language sql security invoker set search_path='' as $$ insert into nikoh_account_private.recovery_codes(user_id,code_hash) values(uid,h) on conflict(user_id) do update set code_hash=excluded.code_hash,created_at=now(); $$;
create or replace function public.nikoh_code_consume(login_email text,h text) returns uuid language sql security invoker set search_path='' as $$ delete from nikoh_account_private.recovery_codes r using auth.users u where u.id=r.user_id and lower(u.email)=lower(login_email) and r.code_hash=h returning r.user_id; $$;
create or replace function public.nikoh_auth_rate(k_in text,max_n integer) returns boolean language plpgsql security invoker set search_path='' as $$ declare result_n integer; begin insert into nikoh_account_private.rate_limits(k,n,expires_at) values(k_in,1,now()+interval '10 minutes') on conflict(k) do update set n=case when nikoh_account_private.rate_limits.expires_at<=now() then 1 else nikoh_account_private.rate_limits.n+1 end,expires_at=case when nikoh_account_private.rate_limits.expires_at<=now() then now()+interval '10 minutes' else nikoh_account_private.rate_limits.expires_at end returning n into result_n; return result_n<=max_n; end; $$;
revoke all on function public.nikoh_code_set(uuid,text),public.nikoh_code_consume(text,text),public.nikoh_auth_rate(text,integer) from public,anon,authenticated;
grant execute on function public.nikoh_code_set(uuid,text),public.nikoh_code_consume(text,text),public.nikoh_auth_rate(text,integer) to service_role;
grant select (id,email) on auth.users to service_role;
