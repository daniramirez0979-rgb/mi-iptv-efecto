alter table public.tv_customers
  add column if not exists device_id text,
  add column if not exists device_label text,
  add column if not exists device_registered_at timestamptz,
  add column if not exists device_blocked_id text;

create index if not exists tv_customers_device_id_idx
  on public.tv_customers (device_id)
  where device_id is not null;
