begin;

create schema if not exists raksha_private;
revoke all on schema raksha_private from public, anon, authenticated;

create function raksha_private.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at := pg_catalog.now();
    return new;
end;
$$;
revoke all on function raksha_private.set_updated_at() from public, anon, authenticated;

create table public.profiles (
    user_id uuid primary key references auth.users(id) on delete cascade,
    full_name text not null check (char_length(btrim(full_name)) between 1 and 120),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table public.profiles enable row level security;
revoke all on public.profiles from public, anon, authenticated;
grant select on public.profiles to authenticated;
grant update (full_name) on public.profiles to authenticated;

create policy own_select on public.profiles for select to authenticated
    using ((select auth.uid()) = user_id);
create policy own_update on public.profiles for update to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);
create trigger set_updated_at before update on public.profiles
    for each row execute function raksha_private.set_updated_at();

create table public.trusted_contacts (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    name text not null check (char_length(btrim(name)) between 1 and 120),
    phone text not null check (
        phone ~ '^\+?[0-9 ().-]+$'
        and char_length(regexp_replace(phone, '[^0-9]', '', 'g')) between 7 and 15
    ),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table public.trusted_contacts enable row level security;
revoke all on public.trusted_contacts from public, anon, authenticated;
grant select on public.trusted_contacts to authenticated;
grant update (name, phone) on public.trusted_contacts to authenticated;
grant insert (user_id, name, phone), delete on public.trusted_contacts to authenticated;

create policy own_select on public.trusted_contacts for select to authenticated
    using ((select auth.uid()) = user_id);
create policy own_update on public.trusted_contacts for update to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);
create trigger set_updated_at before update on public.trusted_contacts
    for each row execute function raksha_private.set_updated_at();

create table public.safety_preferences (
    user_id uuid primary key references auth.users(id) on delete cascade,
    share_location_on_sos boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table public.safety_preferences enable row level security;
revoke all on public.safety_preferences from public, anon, authenticated;
grant select on public.safety_preferences to authenticated;
grant update (share_location_on_sos) on public.safety_preferences to authenticated;

create policy own_select on public.safety_preferences for select to authenticated
    using ((select auth.uid()) = user_id);
create policy own_update on public.safety_preferences for update to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);
create trigger set_updated_at before update on public.safety_preferences
    for each row execute function raksha_private.set_updated_at();

create index trusted_contacts_user_id_idx on public.trusted_contacts (user_id);
create policy own_insert on public.trusted_contacts for insert to authenticated
    with check ((select auth.uid()) = user_id);
create policy own_delete on public.trusted_contacts for delete to authenticated
    using ((select auth.uid()) = user_id);

commit;
