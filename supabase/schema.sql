create extension if not exists pgcrypto;

create table if not exists public.admin_users (
  user_id uuid primary key references auth.users(id) on delete cascade
);
create table if not exists public.tv_customers (
  id uuid primary key default gen_random_uuid(),
  username text unique not null,
  password_hash text not null,
  active boolean not null default true,
  expires_at timestamptz not null,
  playlist_url text,
  device_id text,
  device_label text,
  device_registered_at timestamptz,
  device_last_seen_at timestamptz,
  created_at timestamptz not null default now()
);
alter table public.tv_customers add column if not exists device_id text;
alter table public.tv_customers add column if not exists device_label text;
alter table public.tv_customers add column if not exists device_registered_at timestamptz;
alter table public.tv_customers add column if not exists device_last_seen_at timestamptz;

create table if not exists public.tv_playlist_settings (
  id integer primary key check (id=1),
  primary_url text,
  secondary_url text,
  updated_at timestamptz not null default now()
);
insert into public.tv_playlist_settings(id) values (1) on conflict (id) do nothing;

alter table public.admin_users enable row level security;
alter table public.tv_customers enable row level security;
alter table public.tv_playlist_settings enable row level security;
revoke all on public.admin_users, public.tv_customers, public.tv_playlist_settings from anon, authenticated;

create or replace function public.set_customer_password(p_id uuid,p_password text)
returns void language plpgsql security definer set search_path=public,extensions as $$
begin
 if length(p_password)<6 or length(p_password)>128 then raise exception 'La contraseña debe tener entre 6 y 128 caracteres'; end if;
 update public.tv_customers set password_hash=crypt(p_password,gen_salt('bf',12)) where id=p_id;
 if not found then raise exception 'Usuario inexistente'; end if;
end; $$;
revoke all on function public.set_customer_password(uuid,text) from public,anon,authenticated;
grant execute on function public.set_customer_password(uuid,text) to service_role;

create or replace function public.verify_customer_login(p_username text,p_password text,p_device_id text,p_device_label text)
returns table(valid boolean,reason text,expires_at timestamptz,playlist_url text,backup_url text,device_label text,device_registered_at timestamptz,device_last_seen_at timestamptz)
language plpgsql security definer set search_path=public,extensions as $$
declare c public.tv_customers%rowtype; p public.tv_playlist_settings%rowtype;
begin
 select * into c from public.tv_customers where username=p_username for update;
 if not found or c.password_hash='pending' or c.password_hash<>crypt(p_password,c.password_hash) then
  return query select false,'Usuario o contraseña incorrectos',null::timestamptz,null::text,null::text,null::text,null::timestamptz,null::timestamptz; return;
 end if;
 if not c.active then return query select false,'Cuenta desactivada. Contactá al administrador.',c.expires_at,null::text,null::text,c.device_label,c.device_registered_at,c.device_last_seen_at; return; end if;
 if c.expires_at<=now() then return query select false,'Tu cuenta venció. Contactá al administrador.',c.expires_at,null::text,null::text,c.device_label,c.device_registered_at,c.device_last_seen_at; return; end if;
 if coalesce(c.device_id,'')<>'' and c.device_id<>p_device_id then
  return query select false,'Esta cuenta ya está vinculada a otro dispositivo. Contactá al administrador.',c.expires_at,null::text,null::text,c.device_label,c.device_registered_at,c.device_last_seen_at; return;
 end if;
 if coalesce(c.device_id,'')='' then
  update public.tv_customers set device_id=p_device_id,device_label=left(coalesce(p_device_label,'Dispositivo'),80),device_registered_at=now(),device_last_seen_at=now() where id=c.id returning * into c;
 else
  update public.tv_customers set device_last_seen_at=now(),device_label=case when coalesce(p_device_label,'')<>'' then left(p_device_label,80) else device_label end where id=c.id returning * into c;
 end if;
 select * into p from public.tv_playlist_settings where id=1;
 return query select true,null::text,c.expires_at,p.primary_url,p.secondary_url,c.device_label,c.device_registered_at,c.device_last_seen_at;
end; $$;
revoke all on function public.verify_customer_login(text,text) from public,anon,authenticated;
revoke all on function public.verify_customer_login(text,text,text,text) from public,anon,authenticated;
grant execute on function public.verify_customer_login(text,text,text,text) to service_role;

-- Tras crear el administrador en Supabase Auth, insertar su UUID:
-- insert into public.admin_users(user_id) values ('UUID_DEL_ADMIN');


-- Publicidad remota de TV Efecto. Solo configuración de anuncios; no almacena datos de Efecto Limpio.
create table if not exists public.tv_ad_settings (
  id integer primary key check (id=1), enabled boolean not null default false, image_url text,
  initial_delay_minutes integer not null default 3 check (initial_delay_minutes between 1 and 1440),
  interval_minutes integer not null default 30 check (interval_minutes between 5 and 1440),
  duration_seconds integer not null default 8 check (duration_seconds between 3 and 30),
  updated_at timestamptz not null default now()
);
insert into public.tv_ad_settings(id) values (1) on conflict (id) do nothing;
alter table public.tv_ad_settings enable row level security;
revoke all on public.tv_ad_settings from anon, authenticated;

-- Bucket público de lectura para servir la foto; las cargas las hace admin-api con service_role tras validar al administrador.
insert into storage.buckets (id,name,public,file_size_limit,allowed_mime_types)
values ('tv-advertisements','tv-advertisements',true,5242880,array['image/jpeg','image/png','image/webp'])
on conflict (id) do update set public=true,file_size_limit=5242880,allowed_mime_types=array['image/jpeg','image/png','image/webp'];
