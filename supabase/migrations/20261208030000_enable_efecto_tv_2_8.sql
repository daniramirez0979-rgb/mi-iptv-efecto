insert into public.tv_app_update_settings
  (id, authorized, version_code, version_name, apk_url, message, updated_at)
values
  (1, true, 554, '2.8',
   'https://github.com/daniramirez0979-rgb/mi-iptv-efecto/releases/download/efecto-tv-2.8/Efecto-TV-2.8.apk',
   'Hay una nueva actualización de Efecto TV. Instalá la versión 2.8 para continuar.',
   now())
on conflict (id) do update set
  authorized = excluded.authorized,
  version_code = excluded.version_code,
  version_name = excluded.version_name,
  apk_url = excluded.apk_url,
  message = excluded.message,
  updated_at = now();
