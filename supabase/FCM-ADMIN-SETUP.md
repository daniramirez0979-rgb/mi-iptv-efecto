# Push Firebase para APK Administrador Efecto Limpio

La integración se limita a `:app` (Administrador). El módulo `:vendedor` no se modifica ni se compila en el workflow dedicado.

## Configuración pendiente para activar envíos
1. Revocar la clave Firebase Admin SDK que se compartió en el chat y generar una nueva.
2. En Supabase Edge Function Secrets, guardar `FIREBASE_SERVICE_ACCOUNT_JSON` con el JSON nuevo y `EFFECTO_PUSH_WEBHOOK_SECRET` con un secreto aleatorio largo.
3. Guardar el mismo `EFFECTO_PUSH_WEBHOOK_SECRET` en Supabase Vault con el nombre `efecto_admin_push_webhook_secret`.
4. Desplegar la función `admin-push` (JWT verification desactivado; la función valida sesión admin al registrar token y el secreto en la ruta de webhook).
5. Ejecutar el SQL `supabase/sql/admin-push-tokens.sql` y luego reemplazar la función trigger solo cuando los dos secretos estén configurados.
6. Comparar el certificado de esta APK con el APK actualmente instalado antes de instalarla. El versionCode sube a 2 y versionName permanece 1.0.0.

La clave Firebase privada nunca se incorpora al repositorio ni al APK.
