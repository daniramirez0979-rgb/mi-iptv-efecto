# Firebase push para APK Administrador

Esta rama prepara FCM HTTP v1 para la aplicación Administrador. La APK Vendedores no se modifica.

## Componentes
- Firebase Messaging en Android; el token se registra al iniciar sesión como administrador.
- Edge Function `admin-push`: registra tokens solo para un perfil activo con rol `admin` y envía las notificaciones de ventas.
- SQL para guardar tokens con RLS y sustituir el envío ntfy por una llamada autenticada a la Edge Function.

## Configuración segura pendiente antes de activar
1. **No reutilizar la clave de servicio que se compartió en el chat.** Debe revocarse y generarse una nueva credencial de Firebase Admin SDK antes de producción.
2. En Supabase > Edge Functions > Secrets, configurar:
   - `FIREBASE_SERVICE_ACCOUNT_JSON`: contenido JSON de la nueva credencial de Firebase Admin SDK (nunca en GitHub ni dentro de la APK).
   - `EFFECTO_PUSH_WEBHOOK_SECRET`: secreto aleatorio largo.
3. En Supabase Vault, guardar el mismo secreto del punto anterior con el nombre `efecto_admin_push_webhook_secret`.
4. Desplegar `admin-push` con verificación JWT desactivada: la función valida la sesión del administrador en el endpoint de registro y valida el secreto de webhook en el endpoint de venta.
5. Ejecutar `supabase/sql/admin-push-setup.sql` en el SQL Editor.
6. Compilar e instalar la APK Administrador con el mismo certificado de firma que la instalada actualmente.

La credencial privada de Firebase nunca se guarda en este repositorio. La clave cliente de `google-services.json` es la configuración pública normal del SDK Android.
