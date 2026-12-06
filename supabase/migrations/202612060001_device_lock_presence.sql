alter table public.tv_customers add column if not exists device_id text;
alter table public.tv_customers add column if not exists device_label text;
alter table public.tv_customers add column if not exists device_registered_at timestamptz;
alter table public.tv_customers add column if not exists device_last_seen_at timestamptz;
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
