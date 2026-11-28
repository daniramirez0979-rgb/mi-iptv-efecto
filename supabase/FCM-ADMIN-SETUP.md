# Push Firebase para APK Administrador Efecto Limpio

La integración se limita a `:app` (Administrador). El módulo `:vendedor` no se modifica ni se compila en el workflow dedicado.

## Configuración pendiente para activar envíos
1. Revocar la clave Firebase Admin SDK que se compartió en el chat y generar una nueva.
2. En Supabase > Edge Functions > Secrets, guardar `FIREBASE_SERVICE_ACCOUNT_JSON` con el JSON nuevo de Firebase Admin SDK.
3. El secreto interno del webhook se genera y guarda en una tabla protegida de Supabase; no hace falta copiarlo ni publicarlo.
4. La función `admin-push` ya está desplegada (JWT verification desactivado; valida la sesión admin al registrar token y valida el webhook contra la tabla protegida).
5. La tabla de tokens y la tabla de configuración protegida ya están creadas. El trigger que reemplaza ntfy debe activarse solo después de configurar `FIREBASE_SERVICE_ACCOUNT_JSON`.
6. Comparar el certificado de esta APK con el APK actualmente instalado antes de instalarla. El versionCode sube a 2 y versionName permanece 1.0.0.

La clave Firebase privada nunca se incorpora al repositorio ni al APK.
