# Registro de proyectos

## Efecto Limpio — Administración y Vendedores
- Repositorio: `daniramirez0979-rgb/mi-iptv-efecto`, rama `main`.
- Android: `efecto-limpio-android/`.
- Administración: `ar.com.efectolimpio.app`.
- Vendedores: `ar.com.efectolimpio.vendedor`.
- Web Administración: https://daniramirez0979-rgb.github.io/mi-iptv-efecto/efecto-limpio/
- Web Vendedores: https://daniramirez0979-rgb.github.io/mi-iptv-efecto/efecto-limpio/vendedores/
- Mapa de clientes: https://daniramirez0979-rgb.github.io/mi-iptv-efecto/efecto-limpio/mapa-clientes.html
- GPS: guardar solamente el punto del cliente; no rastrear al vendedor.
- Actualizador: conservar package ID, firma y datos; Android solicitará confirmación de instalación.
- Firma: el workflow revisado compila debug y no se encontró keystore privado en el repositorio. No publicar una actualización antes de resolver la compatibilidad de firma y configurar una clave permanente protegida.
- Versiones fuente observadas: Administración 1.0.7 (code 7); Vendedores 1.0.9 (code 10). El usuario indicó que su instalación de Vendedores es 1.0.7.
- Workflow: `.github/workflows/efecto-limpio-apk.yml`.

## Referencias de APK históricas
- `sandbox:/mnt/data/efecto_apk/APK-Administrador-Efecto-Limpio.apk`
- `sandbox:/mnt/data/Efecto-Limpio-Administrador.apk`
- `sandbox:/mnt/data/Efecto-Limpio-Vendedor.apk`
- No se encontró el binario exacto instalado en el almacenamiento activo de esta sesión. La compilación de Actions run `46163470570` es debug y no se debe asumir compatible con las instalaciones existentes.

## Efecto TV
- Proyecto en el mismo repositorio.
- Panel de usuarios/vigencias, bloqueo, baja, liberar dispositivo, actualización controlada y publicidad fotográfica administrable desde panel.

## Facturación y ventas por WhatsApp — Efecto Limpio
- Tres componentes: administración, vendedores y asistente.
- Preservar logo original, identidad Efecto Limpio, código fuente y decisiones.

## Servidor de accesos / túneles SSH
- Uso propio y reventa con usuarios y contraseñas.
- Instalación por Bash desde JuiceSSH, con marca propia.

## Reglas de entrega y preservación
1. Mantener código fuente en GitHub con commits claros.
2. Mantener este índice actualizado.
3. Nombrar cada compilación con app y versión.
4. Proteger keystores y credenciales; no subir secretos al repositorio.
5. No cambiar package ID ni firma de una app instalada sin plan de migración.
6. Verificar package ID, versionCode y certificado antes de afirmar compatibilidad.
