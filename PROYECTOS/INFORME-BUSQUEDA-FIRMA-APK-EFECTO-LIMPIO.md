# Informe de búsqueda de firma — Efecto Limpio
Fecha: 2026-11-28

## Objetivo
Agotar la opción 1: conservar las instalaciones existentes de Administración y Vendedores, sin desinstalar ni cambiar sus paquetes.

## Identificadores actuales
- Administración: `ar.com.efectolimpio.app`
- Vendedores: `ar.com.efectolimpio.vendedor`

## Resultado de la revisión
- Se inspeccionó el árbol completo de la rama principal (117 rutas). No aparecen archivos `.jks`, `.keystore`, `.p12`, `.pfx`, `.pem` ni APK versionadas en el repositorio.
- El workflow `.github/workflows/efecto-limpio-apk.yml` compila variantes `debug` (`assembleDebug`), no una publicación `release` firmada con una clave persistente.
- Se localizaron artefactos históricos recientes de GitHub Actions, pero son salidas de compilaciones distintas. No demuestran que coincidan con el certificado de las APK instaladas en el teléfono.
- Los APK exactos instalados no están disponibles para extraer su certificado. La inspección del repositorio no permite recuperar una clave privada perdida.

## Conclusión
La opción 1 todavía no puede darse por aprobada ni descartada al 100% sin obtener el certificado de las APK instaladas. No se debe instalar ninguna compilación debug sobre los teléfonos ni modificar las instalaciones actuales.

## Próximo paso seguro
Si se consigue exportar una copia de cada APK instalada (por ejemplo, con una herramienta de respaldo de APK desde el propio Android), comparar sus certificados con los artefactos históricos. Si no se puede obtener el archivo original, pasar a la opción 2 solo con autorización ya dada por el usuario: migración inicial controlada a una firma permanente y actualizador para futuras versiones.

## Regla de publicación futura
Mantener los mismos applicationId, proteger una única clave de firma release mediante secretos de CI, incrementar versionCode, validar SHA-256/paquete/firma antes de instalar y conservar copias de seguridad. Nunca publicar variantes debug como actualización para usuarios.
