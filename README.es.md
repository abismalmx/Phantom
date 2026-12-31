<div align="center">

<img src="docs/assets/phantom-logo.png" alt="Phantom" width="140" height="140" />

# Phantom — controles de privacidad para perfiles de trabajo Android

[![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9-blueviolet)](https://kotlinlang.org/)
[![Licencia](https://img.shields.io/badge/Licencia-GPL--3.0-blue.svg)](LICENSE)

<a translate="no" href="https://www.virustotal.com/gui/file/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b?nocache=1"><img src="https://www.virustotal.com/favicon.ico" alt="" height="20" /> VirusTotal</a> · <a translate="no" href="https://hybrid-analysis.com/sample/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b"><img src="https://www.hybrid-analysis.com/favicon.svg" alt="" height="20" /> Hybrid Analysis</a>

**Phantom administra un perfil de trabajo Android desde una bóveda local.**  
*Es un fork comunitario de Shelter con controles adicionales de bóveda y perfil.*

<a href="README.md">English</a> | <strong>Español</strong>

📖 <strong>Guía de usuario:</strong> <a href="docs/user-guide.en.md">English</a> • <a href="docs/user-guide.es.md">Español</a><br />
💻 <strong>Guía de desarrollo:</strong> <a href="docs/developer-guide.en.md">English</a> • <a href="docs/developer-guide.es.md">Español</a>


<p><strong>Vídeo de presentación · Español</strong></p>

<a href="https://github.com/abismalmx/Phantom/raw/refs/heads/main/docs/assets/presentacion/phantom-es.mp4"><img src="docs/assets/presentacion/phantom-es.jpg" alt="Descargar la presentación (con sonido)" width="720" /></a>

[▶ Descargar la presentación (con sonido)](https://github.com/abismalmx/Phantom/raw/refs/heads/main/docs/assets/presentacion/phantom-es.mp4)

</div>

## Contenido

- [Resumen](#resumen) · [Diferencias](#qué-lo-distingue) · [Funciones](#funciones)
- [Privacidad y seguridad](#privacidad-y-seguridad) · [Correcciones de seguridad sobre Shelter](#correcciones-de-seguridad-sobre-shelter) · [Requisitos](#requisitos) · [Instalación](#instalación)
- [Compilar y desarrollar](#compilar-y-desarrollar) · [Datos](#dónde-se-guardan-tus-datos) · [Estado y límites](#estado-y-límites-conocidos)
- [Documentación](#documentación) · [Licencia](#licencia) · [Agradecimientos](#agradecimientos)

## Resumen

Phantom es una app Android que usa el perfil de trabajo administrado por la plataforma para aislar apps seleccionadas. El código principal está escrito en Java y Kotlin, y la bóveda usa Jetpack Compose. Los datos de la app se guardan en el dispositivo; la separación entre apps depende del límite del perfil de trabajo de Android. Phantom no ofrece cuentas ni sincronización en la nube.

## Qué lo distingue

| Capacidad | Phantom | Perfil de trabajo Android por sí solo |
| --- | --- | --- |
| Administrar congelado, clonación y acciones del perfil | Interfaz Phantom y servicio de políticas | Ajustes del sistema u otras herramientas |
| Bloqueo de bóveda y acciones de señuelo | PIN opcional, PIN de coacción y biometría | No lo ofrece el contenedor del perfil |
| Controles de privacidad | Políticas del perfil y puente opcional con Shizuku | Depende de Android y del propietario del dispositivo |

## Funciones

### Perfil de trabajo

- Clona apps compatibles entre los perfiles personal y de trabajo.
- Congela, descongela, abre y congela en lote apps de trabajo.
- Crea accesos directos para descongelar y abrir apps.

### Bóveda y privacidad

- PIN principal, PIN de coacción opcional, desbloqueo biométrico y tiempo de bloqueo configurable.
- Protección de capturas de pantalla, controles entre perfiles y opciones de cuarentena.
- Temporizadores de permisos, limpieza de metadatos de galería y AppOps opcional mediante Shizuku.

### Red y apariencia

- Modos opcionales de bloqueo VPN para apps compatibles; Phantom no incluye transporte VPN propio.
- Disfraces de lanzador: Phantom, Calculadora, Notas y Reloj.
- Interfaz en español e inglés, con selección Automático, Inglés o Español en Ajustes.

## Privacidad y seguridad

Phantom funciona en el dispositivo y usa las API de administración de Android para gestionar un perfil de trabajo. Los secretos de la bóveda se protegen con almacenamiento cifrado respaldado por Android Keystore; el verificador del PIN usa PBKDF2-HMAC-SHA256. Las funciones opcionales de Shizuku requieren instalarlo y autorizarlo. El aislamiento depende de la implementación Android y del fabricante. Estos controles no convierten en confiable un sistema operativo comprometido.

### Análisis antivirus y permisos sensibles

El APK debug incluido (`releases/Phantom-1.0.6-debug.apk`, SHA-256 `ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b`) tiene informes públicos en [VirusTotal](https://www.virustotal.com/gui/file/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b?nocache=1) y [Hybrid Analysis](https://hybrid-analysis.com/sample/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b). Phantom no es malware. Los permisos señalados corresponden a funciones legítimas de Phantom. No se puede garantizar el resultado de todos los antivirus, que puede cambiar según el motor y la fecha del análisis.

- `RECEIVE_BOOT_COMPLETED`: permite reanudar después de reiniciar Android el watchdog de congelación si quedó una cola de apps pendiente. No inicia una tarea general de vigilancia.
- `WRITE_EXTERNAL_STORAGE` (y, en Android moderno, el acceso especial a archivos que la función solicita): se usa en el perfil de trabajo para File Shuttle y para limpiar metadatos de fotos y vídeos de la galería. La función de galería omite el trabajo si no tiene acceso al almacenamiento.
- `SYSTEM_ALERT_WINDOW`: File Shuttle lo solicita para poder iniciar la actividad de selección de archivos entre perfiles cuando Android restringe el inicio de actividades desde segundo plano. No es una función de anuncios ni de superposición permanente.

Las marcas de Hybrid Analysis sobre persistencia o permisos potencialmente peligrosos son falsos positivos: Phantom no es malware. Revisa los informes vinculados para ver los resultados actuales de cada motor.

## Correcciones de seguridad sobre Shelter

Phantom refuerza componentes heredados de Shelter, como la autenticación de mensajes entre perfiles, los tokens para acciones reenviadas, las comprobaciones de rutas de File Shuttle, la verificación del resultado de políticas, la protección de capturas del asistente y la exclusión de copias Android. El [resumen de endurecimiento](docs/security-hardening.md#endurecimiento-de-seguridad-respecto-a-shelter) describe solo estas correcciones al código heredado y sus límites de verificación; excluye funciones propias de Phantom y hallazgos sin resolver.

## Requisitos

| Destino | Requisito |
| --- | --- |
| Dispositivo Android | Android 7.0 / API 24 o posterior; debe admitir perfiles administrados |
| Entorno de compilación | JDK 17 y Android SDK Platform 35; se incluye Gradle Wrapper |
| Controles avanzados opcionales | Shizuku y autorización del usuario, solo para las funciones que lo solicitan |

## Instalación

Se incluye un APK debug compilado localmente en [releases/Phantom-1.0.6-debug.apk](releases/Phantom-1.0.6-debug.apk), junto con su [checksum SHA-256](releases/Phantom-1.0.6-debug.apk.sha256). Tiene firma debug; no es una publicación de Play Store. Instálalo con el instalador Android o ADB en un dispositivo de prueba. Crear el perfil de trabajo es un flujo separado de Android; consulta la [guía de usuario](docs/user-guide.es.md) antes de usarlo. Para actualizar una instalación, conserva la misma identidad de firma y el ID `dev.phantom.app`.

## Compilar y desarrollar

Ejecuta desde la raíz del repositorio:

| Comando | Propósito |
| --- | --- |
| `./gradlew assembleDebug` | Compila un APK debug en `app/build/outputs/apk/debug/` |
| `./gradlew lintDebug` | Ejecuta Android lint |
| `./gradlew testDebugUnitTest` | Ejecuta pruebas locales (actualmente el test visual tiene referencias Compose no resueltas; consulta el estado) |
| `bash scripts/build-apk.sh --check` | Comprueba requisitos y versión del script sin compilar |
| `bash scripts/build-apk.sh` | Compila y verifica un APK debug versionado en `.apk-build-*` |

El script de APK revisa metadatos, estructura ZIP, firma debug y checksum SHA-256. Las compilaciones debug reemplazan el código de versión por una marca de tiempo. La [guía de desarrollo](docs/developer-guide.es.md) explica el código y la publicación.

## Dónde se guardan tus datos

Phantom guarda sus datos en el almacenamiento privado de Android. Android mantiene apps y datos de trabajo dentro del perfil administrado. Los secretos de la bóveda usan preferencias cifradas respaldadas por Android Keystore. Desinstalar la app o eliminar el perfil borra datos; Phantom no ofrece exportación ni copia de seguridad de secretos.

## Estado y límites conocidos

El código identifica la app como versión 1.0.6 (`versionCode` 7); el APK debug reemplaza el código de versión al compilar. El APK debug incluido es la versión 1.0.6. La versión 1.0.6 también compila desde el código como APK release sin firmar. La compilación de pruebas falla actualmente en `VaultVisualReviewTest` porque no resuelve referencias a la interfaz Compose. No se completó la comprobación visual en emulador: los AVD Android 34 disponibles se cerraron durante el arranque. El comportamiento del perfil de trabajo varía entre fabricantes.

## Documentación

| Documento | Inglés | Español |
| --- | --- | --- |
| Guía de usuario | [User guide](docs/user-guide.en.md) | [Guía de usuario](docs/user-guide.es.md) |
| Guía de desarrollo | [Developer guide](docs/developer-guide.en.md) | [Guía de desarrollo](docs/developer-guide.es.md) |
| Licencias de terceros | [Avisos](THIRD-PARTY-NOTICES.md) | [Avisos](THIRD-PARTY-NOTICES.md) |
| Revisión de interfaz | [Capturas y notas](docs/INTERFAZ.md) | [Screenshots and notes](docs/INTERFAZ.md) |
| Correcciones de seguridad sobre Shelter | [Summary](docs/security-hardening.md#security-hardening-over-shelter) | [Resumen](docs/security-hardening.md#endurecimiento-de-seguridad-respecto-a-shelter) |

## Licencia

Este fork conserva los términos y avisos GNU GPL versión 3 existentes de Shelter. Consulta [`LICENSE`](LICENSE), el [proyecto upstream](https://gitea.angry.im/PeterCxy/Shelter) y [GNU GPLv3](https://www.gnu.org/licenses/gpl-3.0.html).

## Agradecimientos

Phantom es un fork de [Shelter, de Peter Cxy](https://gitea.angry.im/PeterCxy/Shelter). También usa AndroidX, Jetpack Compose, Material Components, Shizuku y las fuentes Inter y Bricolage. Consulta los [avisos de terceros](THIRD-PARTY-NOTICES.md).
