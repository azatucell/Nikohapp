begin;
create schema nikoh_private;
revoke all on schema nikoh_private from public, anon, authenticated;
grant usage on schema nikoh_private to service_role;
create function nikoh_private.signing_bundle_internal() returns jsonb
language plpgsql security definer set search_path = '' stable as $body$
declare result jsonb;
begin
  if coalesce(auth.jwt()->>'role','') <> 'service_role' or auth.uid() is not null then
    raise exception 'forbidden' using errcode='42501';
  end if;
  select decrypted_secret::jsonb into result from vault.decrypted_secrets where name='nikohapp_release_signing_bundle';
  if result is null then raise exception 'signing bundle unavailable'; end if;
  return result;
end;
$body$;
revoke all on function nikoh_private.signing_bundle_internal() from public, anon, authenticated;
grant execute on function nikoh_private.signing_bundle_internal() to service_role;
create function public.nikoh_release_signing_bundle() returns jsonb
language sql security invoker set search_path = '' stable as $body$
  select nikoh_private.signing_bundle_internal();
$body$;
revoke all on function public.nikoh_release_signing_bundle() from public, anon, authenticated;
grant execute on function public.nikoh_release_signing_bundle() to service_role;
commit;