begin;

create function raksha_private.provision_account()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles (user_id, full_name)
    values (new.id, coalesce(nullif(left(btrim(new.raw_user_meta_data ->> 'full_name'), 120), ''), 'RakshaChetna user'))
    on conflict (user_id) do nothing;

    insert into public.safety_preferences (user_id)
    values (new.id)
    on conflict (user_id) do nothing;

    return new;
end;
$$;

revoke all on function raksha_private.provision_account() from public, anon, authenticated;

create trigger raksha_provision_account
    after insert on auth.users
    for each row execute function raksha_private.provision_account();

insert into public.profiles (user_id, full_name)
select id, coalesce(nullif(left(btrim(raw_user_meta_data ->> 'full_name'), 120), ''), 'RakshaChetna user')
from auth.users
on conflict (user_id) do nothing;

insert into public.safety_preferences (user_id)
select id from auth.users
on conflict (user_id) do nothing;

commit;
