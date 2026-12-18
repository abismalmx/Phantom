# Guía de usuario de Phantom

**Cómo leer esta guía:** el texto en negrita nombra pantallas y acciones; `monospace` marca rutas y comandos. Sigue los avisos de Android para configurar el perfil. El README también describe la interfaz y los ajustes.

## Table of contents

1. [Qué es Phantom (y qué no es)](#1-qué-es-phantom-y-qué-no-es)
2. [Glosario](#2-glosario)
3. [Antes de empezar](#3-antes-de-empezar)
4. [Instalación](#4-instalación)
5. [Primer inicio](#5-primer-inicio)
6. [Administrar el perfil de trabajo](#6-administrar-el-perfil-de-trabajo)
7. [Flujo diario con apps](#7-flujo-diario-con-apps)
8. [PIN y bóveda](#8-pin-y-bóveda)
9. [Controles de privacidad](#9-controles-de-privacidad)
10. [Funciones opcionales de Shizuku](#10-funciones-opcionales-de-shizuku)
11. [Red y VPN](#11-red-y-vpn)
12. [Copia de seguridad y restauración](#12-copia-de-seguridad-y-restauración)
13. [Referencia de Ajustes](#13-referencia-de-ajustes)
14. [Dónde se guardan los datos](#14-dónde-se-guardan-los-datos)
15. [Atajos de teclado](#15-atajos-de-teclado)
16. [Preguntas frecuentes](#16-preguntas-frecuentes)
17. [Solución de problemas](#17-solución-de-problemas)
18. [Límites conocidos](#18-límites-conocidos)
19. [Documentos relacionados](#19-documentos-relacionados)

## 1. Qué es Phantom (y qué no es)

Phantom es un panel para el perfil de trabajo administrado de Android: imagínalo como un segundo espacio del dispositivo, administrado por separado. Puede gestionar apps y políticas del perfil; no es un proveedor VPN, una bóveda en la nube ni reemplaza un sistema operativo confiable.

## 2. Glosario

Un **perfil de trabajo** es el espacio administrado de Android. **Clonar** instala una app compatible en el otro perfil. **Congelar** suspende una app administrada. **Shizuku** es un servicio opcional que permite a apps autorizadas llamar ciertas API del sistema. Un **PIN señuelo** abre una sesión reducida o ejecuta la acción de coacción elegida.

## 3. Antes de empezar

Lista: usa Android 7/API 24 o posterior, confirma que tu ROM admite perfiles administrados y decide qué apps irán al perfil de trabajo. Shizuku es opcional. Comprueba que no haya un perfil de trabajo incompatible configurado.

## 4. Instalación

Compila o consigue un APK debug de una fuente confiable, instala `dev.phantom.app` y sigue el asistente Android para crear el perfil de trabajo. Pulsa la notificación de Phantom si el sistema pide completar la configuración. **Resultado esperado:** Phantom abre el panel e indica que el perfil está conectado.

### Protección de pantalla personal en Android 13 o posterior

«Protección de pantalla personal» usa un servicio de accesibilidad. En Android 13 o posterior, el sistema bloquea la activación de servicios de accesibilidad de apps instaladas fuera de una tienda con el aviso **Configuración restringida**. Desactivar los demás controles de Phantom no elimina ese bloqueo: es una política de Android.

Para esta funcionalidad, instala o actualiza Phantom por ADB y concede el permiso de ajustes restringidos para el perfil personal:

```bash
adb install -r releases/Phantom-1.0.6-debug.apk
adb shell appops set dev.phantom.app ACCESS_RESTRICTED_SETTINGS allow
adb shell appops get dev.phantom.app ACCESS_RESTRICTED_SETTINGS
```

La última orden debe mostrar `ACCESS_RESTRICTED_SETTINGS: allow`. Después abre **Ajustes → Accesibilidad → Protección de pantalla personal** y actívalo. `adb install -r` actualiza la app conservando tus datos. Si desinstalas y reinstalas Phantom, repite el comando de `appops`.

Alternativamente, si ya intentaste activar el servicio y aparece el aviso, puedes usar **Ajustes → Apps → Phantom → ⋮ → Permitir ajustes restringidos**.

## 5. Primer inicio

El panel resume los espacios personal y de trabajo, el estado del perfil y acciones urgentes. La navegación inferior abre Apps, Privacidad y Ajustes. Si no existe un perfil, usa la acción de configuración del panel. **Resultado esperado:** el panel refleja el estado real del perfil.

## 6. Administrar el perfil de trabajo

Abre **Apps**, elige una pestaña de perfil y usa el menú de una app para clonar, congelar, descongelar o abrirla cuando sea compatible. Revisa la lista antes de acciones por lote. **Resultado esperado:** Android refleja la operación en el perfil elegido.

## 7. Flujo diario con apps

Busca por nombre, cambia entre Personal/Trabajo y abre una fila para ver sus operaciones. Una app congelada debe descongelarse antes de abrirla normalmente. Los accesos directos pueden combinar descongelar y abrir. **Resultado esperado:** la app se abre en el perfil previsto.

## 8. PIN y bóveda

En **Ajustes**, configura un PIN principal antes de activar las protecciones de bóveda. Guarda el PIN en un lugar seguro; Phantom no tiene servidor de recuperación. Puedes configurar un PIN de coacción con una acción señuelo o destructiva. **Resultado esperado:** al salir, se aplica el tiempo de bloqueo elegido.

## 9. Controles de privacidad

En **Privacidad**, activa solo controles que comprendas. Incluye capturas de pantalla, portapapeles/interacción entre perfiles, cámara, micrófono, USB/depuración, enlaces entre apps y permisos temporales. Algunas políticas necesitan un perfil activo o privilegios de propietario.

La **Protección de pantalla personal** requiere el servicio de accesibilidad «Protección de pantalla personal». En Android 13 o posterior, instálala o actualízala por ADB y concede `ACCESS_RESTRICTED_SETTINGS` como se describe en la sección 4.

## 10. Funciones opcionales de Shizuku

Instala Shizuku desde una fuente confiable, inicia su servicio siguiendo sus instrucciones y concede acceso a Phantom cuando se solicite. Phantom lo usa para ciertos AppOps y controles opcionales. Revoca el acceso desde Shizuku cuando ya no lo necesites.

## 11. Red y VPN

Phantom puede aplicar modos de bloqueo VPN compatibles y reconocer ciertas apps VPN comunitarias por el resumen criptográfico de su certificado. No enruta tráfico por sí mismo. Instala y configura la VPN aparte; comprueba la conexión antes de activar el bloqueo.

## 12. Copia de seguridad y restauración

Phantom no ofrece exportación ni copia integrada de secretos de bóveda. La copia Android está desactivada para la app. Guarda por separado la información crítica para recuperar acceso y ten en cuenta que borrar el perfil elimina sus datos. Reinstalar Phantom no restaura el perfil.

## 13. Referencia de Ajustes

**Bóveda** controla PIN, biometría, seguridad de pantalla, tiempo de bloqueo y alarmas exactas. **Privacidad** controla políticas de perfil. **Teclado** limita métodos de entrada permitidos. **Red** controla el modo VPN. **Disfraz** cambia nombre/icono del lanzador. **Idioma de la aplicación** permite Automático, Inglés o Español.

## 14. Dónde se guardan los datos

Las preferencias y datos cifrados de bóveda viven en el almacenamiento privado Android; Android conserva las apps de trabajo y sus datos dentro del perfil. Desinstalar o borrar el perfil elimina esos datos. Phantom no los sincroniza con un servidor.

## 15. Atajos de teclado

Phantom no documenta atajos de teclado propios. La navegación Android y los teclados externos dependen del dispositivo y del lanzador.

## 16. Preguntas frecuentes

**¿Necesita root?** No; Shizuku es opcional. **¿Incluye VPN?** No. **¿Puede clonar cualquier app?** No; Android y las políticas de apps pueden impedirlo. **¿Restaura un perfil borrado?** No. **¿Puedo cambiar idioma?** Actualmente ofrece Automático, Inglés y Español. **¿Puedo ocultar Phantom?** El disfraz cambia la identidad del lanzador, no el paquete ni todos los rastros del sistema. **¿Funciona en toda ROM OEM?** No está garantizado. **¿Puedo recuperar un PIN olvidado?** No hay recuperación en la nube.

## 17. Solución de problemas

Si el asistente indica que ya existe un perfil, revisa Ajustes Android antes de borrar nada. Si un control no está disponible, comprueba el estado de propietario del perfil y los permisos requeridos. Si Shizuku está inactivo, reconéctalo e inténtalo de nuevo. Si una app no se clona, prueba su tienda dentro del perfil de trabajo si está disponible. Si al activar **Protección de pantalla personal** aparece **Configuración restringida**, aplica el procedimiento ADB de la sección 4; es una restricción de Android, no un fallo de Phantom.

## 18. Límites conocidos

La compatibilidad con perfiles depende del fabricante. Algunos controles requieren privilegios de propietario o Shizuku. Los AVD Android 34 disponibles durante esta preparación no arrancaron, así que no se confirmó visualmente su comportamiento en emulador. Consulta el README para el estado actual de compilación y pruebas.

## 19. Documentos relacionados

Consulta el [README](../README.es.md), la [guía de desarrollo](developer-guide.es.md), la [licencia](../LICENSE), los [avisos de terceros](../THIRD-PARTY-NOTICES.md) y el proyecto upstream [Shelter](https://gitea.angry.im/PeterCxy/Shelter).
