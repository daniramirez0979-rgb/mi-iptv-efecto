-- Catálogo mayorista independiente de la lista minorista y de las ventas.
create table if not exists public.wholesale_catalog_items (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(name) between 1 and 120),
  presentation text not null default '20 litros' check (char_length(presentation) between 1 and 40),
  price numeric(12,2) not null default 0 check (price >= 0),
  color text not null default '#0B78BD' check (color ~ '^#[0-9A-Fa-f]{6}$'),
  description text not null default '',
  image_url text,
  active boolean not null default true,
  sort_order integer not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.wholesale_catalog_items enable row level security;
grant select on public.wholesale_catalog_items to anon, authenticated;
grant insert, update, delete on public.wholesale_catalog_items to authenticated;

drop policy if exists "Public can read active wholesale catalog" on public.wholesale_catalog_items;
create policy "Public can read active wholesale catalog"
  on public.wholesale_catalog_items for select to anon, authenticated
  using (active = true);

drop policy if exists "Admins can read all wholesale catalog items" on public.wholesale_catalog_items;
create policy "Admins can read all wholesale catalog items"
  on public.wholesale_catalog_items for select to authenticated
  using (app_private.is_admin());

drop policy if exists "Admins manage wholesale catalog" on public.wholesale_catalog_items;
create policy "Admins manage wholesale catalog"
  on public.wholesale_catalog_items for all to authenticated
  using (app_private.is_admin())
  with check (app_private.is_admin());

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('wholesale-catalog', 'wholesale-catalog', true, 5242880, array['image/jpeg','image/png','image/webp'])
on conflict (id) do update set
  public = excluded.public,
  file_size_limit = excluded.file_size_limit,
  allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "Admins read wholesale catalog files" on storage.objects;
create policy "Admins read wholesale catalog files"
  on storage.objects for select to authenticated
  using (bucket_id = 'wholesale-catalog' and app_private.is_admin());

drop policy if exists "Admins upload wholesale catalog files" on storage.objects;
create policy "Admins upload wholesale catalog files"
  on storage.objects for insert to authenticated
  with check (bucket_id = 'wholesale-catalog' and app_private.is_admin());

drop policy if exists "Admins update wholesale catalog files" on storage.objects;
create policy "Admins update wholesale catalog files"
  on storage.objects for update to authenticated
  using (bucket_id = 'wholesale-catalog' and app_private.is_admin())
  with check (bucket_id = 'wholesale-catalog' and app_private.is_admin());

drop policy if exists "Admins delete wholesale catalog files" on storage.objects;
create policy "Admins delete wholesale catalog files"
  on storage.objects for delete to authenticated
  using (bucket_id = 'wholesale-catalog' and app_private.is_admin());

insert into public.wholesale_catalog_items
  (name, presentation, price, color, description, sort_order, active)
values
  ('Suavizante celeste', '20 litros', 26000, '#23A9E0', 'Venta a granel · No incluye envase', 10, true),
  ('Suavizante rosa', '20 litros', 26000, '#E77AB3', 'Venta a granel · No incluye envase', 20, true),
  ('Detergente amarillo', '20 litros', 30000, '#F2C928', 'Venta a granel · No incluye envase', 30, true),
  ('Jabón líquido azul', '20 litros', 30000, '#087AC3', 'Venta a granel · No incluye envase', 40, true),
  ('Jabón verde premium', '20 litros', 30000, '#39A95A', 'Venta a granel · No incluye envase', 50, true),
  ('Chicle', '20 litros', 18000, '#B78BE6', 'Venta a granel · No incluye envase', 60, true),
  ('Marina', '20 litros', 18000, '#29B8D5', 'Venta a granel · No incluye envase', 70, true),
  ('Lavanda', '20 litros', 18000, '#9877D8', 'Venta a granel · No incluye envase', 80, true),
  ('Suavizante microcápsulas', '20 litros', 40000, '#D86EAC', 'Venta a granel · No incluye envase', 90, true),
  ('Lavandina', '20 litros', 18000, '#E8F1F8', 'Venta a granel · No incluye envase', 100, true),
  ('Jabón de manos coco', '5 litros', 15000, '#D9A66A', 'Presentación de 5 litros', 110, true),
  ('Corporal ducha lavanda', '5 litros', 20000, '#A28ACB', 'Presentación de 5 litros', 120, true),
  ('Insecticida', '20 litros', 40000, '#4BAA61', 'Venta a granel · No incluye envase', 130, true),
  ('Trapos de piso blancos y grises', 'Docena', 18000, '#A7A7A7', 'Trapos blancos y grises · Venta por docena', 140, true)
on conflict do nothing;
