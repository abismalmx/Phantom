# Guía de desarrollo de Phantom

**Cómo leer esta guía:** las secciones 1–7 cubren estructura y ejecución; 8–16, subsistemas y publicación; 17–20, verificación y mantenimiento. Las rutas parten de la raíz del repositorio.

## Table of contents

1. [Orientación](#1-orientación)
2. [Tecnologías y estructura](#2-tecnologías-y-estructura)
3. [Compilar, ejecutar y probar](#3-compilar-ejecutar-y-probar)
4. [Topología de ejecución](#4-topología-de-ejecución)
5. [Servicios e IPC](#5-servicios-e-ipc)
6. [Modelo de datos](#6-modelo-de-datos)
7. [Arquitectura de interfaz](#7-arquitectura-de-interfaz)
8. [Operaciones del perfil](#8-operaciones-del-perfil)
9. [Bóveda y autenticación](#9-bóveda-y-autenticación)
10. [Integraciones](#10-integraciones)
11. [Subsistema de políticas de privacidad](#11-subsistema-de-políticas-de-privacidad)
12. [Tareas en segundo plano y mantenimiento](#12-tareas-en-segundo-plano-y-mantenimiento)
13. [Entorno alternativo y revisión visual](#13-entorno-alternativo-y-revisión-visual)
14. [Modelo de seguridad](#14-modelo-de-seguridad)
15. [Detalles de plataforma](#15-detalles-de-plataforma)
16. [Flujo de publicación](#16-flujo-de-publicación)
17. [Pruebas](#17-pruebas)
18. [Licencias y avisos](#18-licencias-y-avisos)
19. [Contribuir](#19-contribuir)
20. [Solución de problemas](#20-solución-de-problemas)

## 1. Orientación

Phantom es una app Android que amplía Shelter con una bóveda Compose y controles de seguridad del perfil. Su límite central es el modelo Android de políticas y perfiles administrados; no es un contenedor general ni un servidor.

## 2. Tecnologías y estructura

La app es un único módulo Gradle. Java contiene actividades, receptores y servicios heredados; Kotlin contiene la interfaz de bóveda y subsistemas de seguridad recientes; AIDL define el límite de servicio. `app/src/main/res` guarda cadenas localizadas y recursos Android; `app/src/test` contiene pruebas JVM/Robolectric; `scripts/build-apk.sh` empaqueta un APK debug verificado.

## 3. Compilar, ejecutar y probar

Usa JDK 17 y Android SDK Platform 35. Ejecuta `./gradlew assembleDebug`, `./gradlew lintDebug` o `./gradlew testDebugUnitTest`. El empaquetado es `bash scripts/build-apk.sh`; `--check` solo valida requisitos. La compilación actual de pruebas está bloqueada por símbolos Compose no resueltos en `VaultVisualReviewTest`.

## 4. Topología de ejecución

El proceso Android aloja `VaultActivity`/Compose y la interfaz heredada. `ShelterService` realiza operaciones de propietario de perfil y expone AIDL; `DummyActivity` enruta acciones entre perfiles. Servicios Android ofrecen DevicePolicyManager, PackageManager, alarmas, Keystore y aislamiento. Shizuku es un servicio privilegiado separado y opcional.

## 5. Servicios e IPC

`IShelterService.aidl` define el contrato entre perfiles. `ShelterService` implementa consulta de apps, clonación/congelado y ciertas políticas; `ServiceBridge` conecta la bóveda con el servicio. `DummyActivity` valida tokens de un solo uso asociados a cada acción antes de reenviarla. Las llamadas pueden fallar si el perfil falta, está pausado o inaccesible; la interfaz muestra mensajes con recursos.

## 6. Modelo de datos

No hay base SQL ni migraciones de esquema. Las preferencias guardan estado de bóveda y funciones; los datos sensibles se cifran con criptografía respaldada por Android Keystore. Los permisos temporales usan registros de paquete/permisos con estado y hora de expiración. Mantén compatibilidad con las claves de preferencias existentes.

## 7. Arquitectura de interfaz

`VaultActivity` aloja `PhantomRoot`; `VaultShell` ofrece navegación y compone Inicio, Apps, Privacidad, Ajustes y Desbloqueo. Compose consume flujos de estado de `VaultViewModel` y cadenas Android mediante `stringResource`. `PhantomTheme` define tipografía y colores Material 3.

## 8. Operaciones del perfil

El servicio heredado Shelter y sus wrappers manejan consulta de paquetes, clonación, desinstalación, congelado y apertura. Las operaciones deben respetar límites de perfil y restricciones de apps del sistema. Las etiquetas de interfaz deben seguir usando recursos en `values` y `values-es`.

## 9. Bóveda y autenticación

`PhantomVaultAuth`, `VaultAuthCore`, `PinHasher`, `PinAttemptThrottle` y el bloqueo por inactividad implementan verificación PIN, limitación de intentos, modo de coacción y temporizadores. La derivación PIN usa PBKDF2-HMAC-SHA256. Mantén las acciones sensibles separadas de la presentación Compose.

## 10. Integraciones

La integración Shizuku vive en `privilege/ShizukuPrivilegeBridge.kt`; es opcional y debe degradarse sin el servicio. El reconocimiento VPN comunitario usa resúmenes de certificado en `security/vpn/CommunityVpnConnector.kt`; Phantom aplica políticas, pero no implementa un túnel VPN. La app principal no necesita endpoints de red.

## 11. Subsistema de políticas de privacidad

`PolicyHardeningManager` aplica restricciones de administración como capturas, cámara, micrófono, USB/depuración e interacción entre perfiles cuando Android lo permite. `Zero-Bridge` reduce rutas entre perfiles. Cada política debe verificar propietario y gestionar diferencias OEM/API.

La **Protección de pantalla personal** del perfil personal usa `PersonalCaptureGuardService` (`app/src/main/java/dev/phantom/app/security/capture/PersonalCaptureGuardService.kt`), un `AccessibilityService` que mantiene una ventana `TYPE_ACCESSIBILITY_OVERLAY` con `FLAG_SECURE`. El botón «Configurar accesibilidad» solo abre `Settings.ACTION_ACCESSIBILITY_SETTINGS` (`VaultViewModel.openPersonalCaptureAccessibilitySettings`). La app no puede levantar por sí misma la restricción **Configuración restringida** que Android 13+ aplica a apps instaladas fuera de una tienda; para desarrollo, instala o actualiza por ADB y concede el AppOp:

```bash
adb install -r releases/Phantom-1.0.6-debug.apk
adb shell appops set dev.phantom.app ACCESS_RESTRICTED_SETTINGS allow
adb shell appops get dev.phantom.app ACCESS_RESTRICTED_SETTINGS
```

`adb install -r` conserva los datos. Verifica que el AppOp quede en `allow` antes de activar el servicio en **Ajustes → Accesibilidad → Protección de pantalla personal**; desinstalar y reinstalar reinicia el permiso. En Android 13+ también se puede permitir desde **Ajustes → Apps → Phantom → ⋮ → Permitir ajustes restringidos**.

## 12. Tareas en segundo plano y mantenimiento

La cola/watchdog de congelado agenda operaciones diferidas. Los trabajos y alarmas de permisos temporales revocan permisos que cumplen condiciones. El saneamiento de galería analiza metadatos y reescribe formatos compatibles sin recodificar píxeles. Respeta cancelación, permisos de almacenamiento y propietario del perfil.

## 13. Entorno alternativo y revisión visual

La revisión visual Robolectric renderiza Compose con datos de laboratorio y guarda PNG en `app/build/reports/visual-review`. No es una prueba en dispositivo real. La clase visual actual tiene referencias de interfaz sin resolver al compilar pruebas, así que no presentes esas capturas como recién verificadas.

## 14. Modelo de seguridad

Los controles incluyen límite Android de perfil administrado, `FLAG_SECURE`, preferencias cifradas con Keystore, verificación PIN PBKDF2, validación de paquete/llamante, nonces y tokens de un solo uso con caducidad. Los permisos y componentes exportados están en `app/src/main/AndroidManifest.xml`; las reglas de shrinker están en `app/proguard-rules.pro`. Los fallos OEM y un sistema comprometido quedan fuera del control de Phantom.

## 15. Detalles de plataforma

La app apunta a SDK 35 y admite min SDK 24; el bytecode Java/Kotlin apunta a 1.8. La compilación requiere SDK Platform 35 y Build Tools 35.0.0. `build-apk.sh` usa la identidad debug local; nunca subas llaves de firma. Para release, configura una llave del mantenedor fuera del repo y documenta explícitamente el proceso.

## 16. Flujo de publicación

Actualiza `versionName` y `versionCode` en `app/build.gradle`, ejecuta `bash scripts/build-apk.sh --check` y después `bash scripts/build-apk.sh`. El script ejecuta `assembleDebug`, revisa metadatos/paquete/ZIP, verifica la firma debug Android y guarda SHA-256 en `.apk-build-<versión>-*/`. Debug sustituye el código por marca de tiempo; no existe flujo de firma release.

## 17. Pruebas

Hay pruebas JUnit/Robolectric en `app/src/test` y estructura de instrumentación en `app/src/androidTest`. Ejecuta `./gradlew testDebugUnitTest`; usa `./gradlew connectedDebugAndroidTest` solo con dispositivo funcional. Las pruebas cubren primitivas de seguridad y lógica de políticas seleccionadas; no garantizan compatibilidad OEM universal. La compilación de pruebas falla actualmente en la clase de revisión visual.

## 18. Licencias y avisos

El proyecto conserva GPLv3 e identifica Shelter como upstream. Conserva atribución upstream y revisa licencias de dependencias. Los textos OFL de fuentes están en `docs/assets`; consulta `THIRD-PARTY-NOTICES.md`.

## 19. Contribuir

Mantén los cambios acotados, conserva avisos upstream, usa recursos para textos de interfaz y añade regresión para comportamiento de seguridad. Antes de proponer cambios, ejecuta build y lint e informa verificaciones de dispositivo que no pudiste hacer. No subas rutas SDK locales, artefactos, logs, credenciales ni almacenes de firma.

## 20. Solución de problemas

Si Gradle no encuentra SDK 35, instala esa plataforma y Build Tools 35.0.0 o configura un `sdk.dir` local (no lo subas). Si el wrapper rechaza el JDK, usa JDK 17–21. Si fallan pruebas por símbolos Compose, corrige la configuración del código de pruebas antes de afirmar que pasan. Si falla el alta del perfil, revisa perfiles existentes y restricciones OEM. Si aparece **Configuración restringida** al activar la accesibilidad, aplica el AppOp `ACCESS_RESTRICTED_SETTINGS` descrito en la sección 11.
