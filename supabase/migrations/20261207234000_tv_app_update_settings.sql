create table if not exists public.tv_app_update_settings (
  id integer primary key check (id = 1),
  authorized boolean not null default false,
  version_code integer not null default 0 check (version_code >= 0),
  version_name text not null default '',
  apk_url text not null default '',
  message text not null default '',
  updated_at timestamptz not null default now()
);

insert into public.tv_app_update_settings (id)
values (1)
on conflict (id) do nothing;

alter table public.tv_app_update_settings enable row level security;
revoke all on public.tv_app_update_settings from anon, authenticated;
