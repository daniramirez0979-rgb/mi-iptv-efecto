-- Efecto Limpio: ventas mayoristas desde Administración, sin comisiones.
alter table public.orders drop constraint if exists orders_entry_method_check;
alter table public.orders add constraint orders_entry_method_check check (entry_method = any (array['vendor_app','admin_manual','owner_app','wholesale_admin']));

create or replace function app_private.apply_order_pricing()
returns trigger language plpgsql security definer
set search_path to 'pg_catalog','public','app_private'
as $function$
declare
 v_retail_subtotal numeric(14,2); v_threshold numeric(14,2); v_use_wholesale boolean:=false; v_all_wholesale boolean:=false; v_admin_manual boolean:=false; v_owner_sale boolean:=false;
begin
 if old.status='draft' and new.status in ('pending','completed') then
  if new.entry_method='wholesale_admin' then
   if not app_private.is_admin() or new.entered_by is distinct from auth.uid() or new.vendor_id is not null or new.is_wholesale is not true then
    raise exception 'No autorizado para registrar esta venta mayorista.';
   end if;
   select coalesce(sum(line_total),0) into new.total from public.order_items where order_id=old.id;
   new.subtotal:=new.total; new.submitted_at:=now(); new.reviewed_by:=auth.uid(); new.reviewed_at:=now();
   return new;
  end if;
  v_admin_manual:=new.status='completed' and new.entry_method='admin_manual' and app_private.is_admin() and new.entered_by=auth.uid() and new.vendor_id is not null;
  v_owner_sale:=new.status='completed' and new.entry_method='owner_app' and app_private.is_admin() and new.entered_by=auth.uid() and new.vendor_id is null;
  if not v_admin_manual and not v_owner_sale then
   if new.status<>'pending' or new.entry_method<>'vendor_app' or new.vendor_id is distinct from auth.uid() or not app_private.is_active_vendor() then raise exception 'No autorizado para enviar este pedido'; end if;
  end if;
  select coalesce(sum(oi.quantity*coalesce(p.retail_price,p.price)),0),coalesce(bool_and(p.wholesale_price is not null),false)
   into v_retail_subtotal,v_all_wholesale from public.order_items oi join public.products p on p.id=oi.product_id where oi.order_id=old.id;
  select coalesce((value #>> '{}')::numeric,0) into v_threshold from public.app_settings where key='wholesale_minimum_retail_subtotal';
  if new.entry_method='vendor_app' then
   if new.vendor_pricing_mode='wholesale' then
    if not v_all_wholesale then raise exception 'No todos los productos tienen precio mayorista'; end if; v_use_wholesale:=true;
   elsif new.vendor_pricing_mode='retail' then v_use_wholesale:=false;
   elsif new.vendor_pricing_mode='auto' then v_use_wholesale:=v_threshold>0 and v_retail_subtotal>=v_threshold and v_all_wholesale;
   else raise exception 'Opción de tarifa inválida'; end if;
  else v_use_wholesale:=v_threshold>0 and v_retail_subtotal>=v_threshold and v_all_wholesale;
  end if;
  update public.order_items oi set unit_price=case when v_use_wholesale then p.wholesale_price else coalesce(p.retail_price,p.price) end,line_total=oi.quantity*case when v_use_wholesale then p.wholesale_price else coalesce(p.retail_price,p.price) end
   from public.products p where oi.order_id=old.id and p.id=oi.product_id;
  new.subtotal:=v_retail_subtotal;
  select coalesce(sum(line_total),0) into new.total from public.order_items where order_id=old.id;
  new.is_wholesale:=v_use_wholesale; new.submitted_at:=now();
  if v_admin_manual or v_owner_sale then new.reviewed_by:=auth.uid(); new.reviewed_at:=now(); end if;
 end if;
 return new;
end;
$function$;

-- Ninguna venta mayorista genera comisión.
create or replace function app_private.create_vendor_commission()
returns trigger language plpgsql security definer set search_path to 'public','app_private'
as $function$
declare v_rate numeric;
begin
 if new.status='completed' and new.vendor_id is not null and new.entry_method in ('vendor_app','admin_manual') and coalesce(new.is_wholesale,false) is false then
  select coalesce((value #>> '{}')::numeric,10) into v_rate from public.app_settings where key='vendor_commission_rate_retail';
  v_rate:=coalesce(v_rate,10);
  insert into public.vendor_commissions(order_id,vendor_id,sale_amount,commission_rate,commission_amount)
  values(new.id,new.vendor_id,new.total,v_rate,round(new.total*v_rate/100,2)) on conflict(order_id) do nothing;
 end if;
 return new;
end;
$function$;

create or replace function public.admin_create_wholesale_sale(p_items jsonb,p_customer_name text,p_customer_phone text default null,p_notes text default null)
returns jsonb language plpgsql security definer set search_path to 'pg_catalog','public','app_private'
as $function$
declare v_uid uuid:=auth.uid(); v_order_id uuid; v_number bigint; v_total numeric(14,2); v_notes text;
begin
 if v_uid is null or not exists(select 1 from public.profiles p where p.id=v_uid and p.role='admin' and p.active=true and coalesce(p.access_status,'active')='active') then raise exception 'Solo un administrador activo puede registrar ventas mayoristas.'; end if;
 if nullif(trim(p_customer_name),'') is null then raise exception 'Ingresá el nombre del cliente.'; end if;
 if p_items is null or jsonb_typeof(p_items)<>'array' or jsonb_array_length(p_items)=0 then raise exception 'Agregá al menos un producto mayorista.'; end if;
 if exists(select 1 from jsonb_to_recordset(p_items) as x(item_id uuid,quantity numeric) left join public.wholesale_catalog_items w on w.id=x.item_id and w.active=true where x.item_id is null or x.quantity is null or x.quantity<=0 or w.id is null) then raise exception 'Hay productos mayoristas inactivos o cantidades incorrectas.'; end if;
 v_notes:=concat_ws(' · ','VENTA MAYORISTA','Cliente: '||trim(p_customer_name),case when nullif(trim(coalesce(p_customer_phone,'')),'') is not null then 'Teléfono: '||trim(p_customer_phone) end,nullif(trim(coalesce(p_notes,'')),''));
 insert into public.orders(order_number,customer_id,vendor_id,status,entry_method,entered_by,notes,vendor_pricing_mode,is_wholesale,customer_paid,customer_paid_at)
 values(nextval('public.orders_order_number_seq'),null,null,'draft','wholesale_admin',v_uid,v_notes,'auto',true,true,now()) returning id,order_number into v_order_id,v_number;
 insert into public.order_items(order_id,product_id,product_name,quantity,unit_price,line_total)
 select v_order_id,null,w.name||' ('||w.presentation||')',x.quantity,w.price,round(x.quantity*w.price,2)
 from jsonb_to_recordset(p_items) as x(item_id uuid,quantity numeric) join public.wholesale_catalog_items w on w.id=x.item_id and w.active=true;
 update public.orders set status='completed',updated_at=now() where id=v_order_id returning total into v_total;
 return jsonb_build_object('ok',true,'order_id',v_order_id,'order_number',v_number,'total',v_total,'is_wholesale',true,'commission_rate',0,'vendor_id',null,'entry_method','wholesale_admin');
end;
$function$;
revoke all on function public.admin_create_wholesale_sale(jsonb,text,text,text) from public,anon;
grant execute on function public.admin_create_wholesale_sale(jsonb,text,text,text) to authenticated;
