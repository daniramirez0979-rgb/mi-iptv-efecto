-- Ajusta las políticas de lectura para que cada rol tenga una sola política SELECT.
drop policy if exists "Public can read active wholesale catalog" on public.wholesale_catalog_items;
drop policy if exists "Admins can read all wholesale catalog items" on public.wholesale_catalog_items;
drop policy if exists "Admins manage wholesale catalog" on public.wholesale_catalog_items;

create policy "Public can read active wholesale catalog"
  on public.wholesale_catalog_items for select to anon
  using (active = true);

create policy "Authenticated can read active and admin wholesale catalog"
  on public.wholesale_catalog_items for select to authenticated
  using (active = true or (select app_private.is_admin()));

create policy "Admins insert wholesale catalog"
  on public.wholesale_catalog_items for insert to authenticated
  with check ((select app_private.is_admin()));

create policy "Admins update wholesale catalog"
  on public.wholesale_catalog_items for update to authenticated
  using ((select app_private.is_admin()))
  with check ((select app_private.is_admin()));

create policy "Admins delete wholesale catalog"
  on public.wholesale_catalog_items for delete to authenticated
  using ((select app_private.is_admin()));

update public.wholesale_catalog_items
set name = 'Jabón de mano coco', updated_at = now()
where name = 'Jabón de manos coco'
  and presentation = '5 litros'
  and price = 15000;
