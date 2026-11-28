-- Crear esta tabla una sola vez y guardar un secreto aleatorio interno.
create table if not exists public.admin_push_webhook_config (
  id boolean primary key default true check (id = true),
  webhook_secret text not null,
  created_at timestamptz not null default now()
);
alter table public.admin_push_webhook_config enable row level security;
revoke all on table public.admin_push_webhook_config from anon, authenticated;
grant select on table public.admin_push_webhook_config to service_role;
insert into public.admin_push_webhook_config (id, webhook_secret)
values (true, gen_random_uuid()::text || gen_random_uuid()::text)
on conflict (id) do nothing;

-- Reemplazar la función actual solo después de configurar FIREBASE_SERVICE_ACCOUNT_JSON.
create or replace function public.notify_admin_new_vendor_sale()
returns trigger
language plpgsql
security definer
set search_path = pg_catalog, public, net
as $function$
declare
  v_secret text;
begin
  if tg_op <> 'UPDATE'
     or old.status is not distinct from new.status
     or new.status <> 'pending'
     or new.vendor_id is null then
    return new;
  end if;

  select webhook_secret into v_secret
    from public.admin_push_webhook_config
   where id = true;

  if v_secret is null or v_secret = '' then
    raise warning 'Efecto Limpio FCM: falta el secreto interno del webhook';
    return new;
  end if;

  perform net.http_post(
    url := 'https://edypzlttwcdrvwwvcouj.supabase.co/functions/v1/admin-push',
    body := jsonb_build_object(
      'action', 'sale',
      'order_number', new.order_number,
      'total', new.total
    ),
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'x-efecto-push-secret', v_secret
    ),
    timeout_milliseconds := 10000
  );
  return new;
exception when others then
  raise warning 'Efecto Limpio FCM: no se pudo enviar el aviso: %', sqlerrm;
  return new;
end;
$function$;
