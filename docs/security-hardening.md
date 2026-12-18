# Security hardening over Shelter

This document records security fixes and hardening applied by Phantom to code inherited from [Shelter](https://gitea.angry.im/PeterCxy/Shelter). It excludes Phantom-only systems and features, such as the vault/duress design, community VPN integration, and media sanitization. It also excludes findings that remain pending or unverified. These descriptions refer to this repository's source; they do not claim every issue in Shelter or Phantom is resolved.

## Cross-profile authentication

Phantom hardens Shelter's intent and bound-service boundary with a random authentication key exchanged through the authenticated `IShelterService` Binder path, caller/package checks, and canonical HMAC-SHA256 authentication. Signed messages include a timestamp and nonce, reject replay outside the allowed time window, and use constant-time MAC comparison. Primitive array extras are included in the authenticated representation.

**Affected code:** `app/src/main/java/dev/phantom/app/util/AuthenticationUtility.java`, `app/src/main/aidl/dev/phantom/app/services/IShelterService.aidl`.

## Forwarded actions and install callbacks

Forwarded public actions use short-lived, single-use tokens bound to the expected action and target package. The PackageInstaller callback path uses a multi-stage token bound to the install session, so a user-confirmation step does not consume the token before the terminal callback.

**Affected code:** `app/src/main/java/dev/phantom/app/ui/DummyActivity.java`, `app/src/main/java/dev/phantom/app/security/SameProcessTokenRegistry.java`.

## File Shuttle path and caller checks

File Shuttle path resolution normalizes requested paths and verifies canonical containment, including symlink cases, before accessing files. Invalid or unresolved paths fail closed. The service also checks its caller as defense in depth; its Binder permission and authenticated handshake remain part of the boundary.

**Affected code:** `app/src/main/java/dev/phantom/app/services/FileShuttleService.java`, `app/src/main/java/dev/phantom/app/util/StoragePathGuard.java`.

## Device-policy result handling

Policy operations check boolean results from Android device-policy APIs and report failure rather than success when the system rejects an operation. This avoids silently treating a failed restriction as applied.

**Affected code:** `app/src/main/java/dev/phantom/app/security/policy/PolicyHardeningManager.kt`.

## Setup screen and backup exposure

The inherited setup wizard applies `FLAG_SECURE` to prevent its content appearing in screenshots or non-secure display capture. Android data-extraction rules exclude app data from cloud backup and device-to-device transfer, reducing accidental transfer of local security state.

**Affected code:** `app/src/main/java/dev/phantom/app/ui/SetupWizardActivity.java`, `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/AndroidManifest.xml`.

## Verification limits

The source audit recorded regression coverage for the listed changes. Some behaviors depend on Android's cross-profile runtime and OEM implementation, and are not established by source review alone. See the README for current test and emulator status. This is a list of fixes tied to inherited Shelter components, not a full audit report or security certification.

---

# Endurecimiento de seguridad respecto a Shelter

Este documento resume correcciones de seguridad y endurecimiento que Phantom aplica a código heredado de [Shelter](https://gitea.angry.im/PeterCxy/Shelter). Excluye sistemas y funciones propios de Phantom, como el diseño de bóveda/coacción, la integración VPN comunitaria y la limpieza de metadatos multimedia. También excluye hallazgos pendientes o no verificados. Las descripciones corresponden al código de este repositorio; no afirman que todos los problemas de Shelter o Phantom estén resueltos.

## Autenticación entre perfiles

Phantom refuerza el límite de intents y servicio enlazado heredado de Shelter con una clave aleatoria de autenticación intercambiada por la ruta Binder autenticada de `IShelterService`, comprobación del llamante/paquete y autenticación HMAC-SHA256 canónica. Los mensajes firmados incluyen marca de tiempo y nonce, rechazan repeticiones fuera de la ventana permitida y comparan el MAC en tiempo constante. Los extras con arreglos primitivos también quedan incluidos en la representación autenticada.

**Código afectado:** `app/src/main/java/dev/phantom/app/util/AuthenticationUtility.java`, `app/src/main/aidl/dev/phantom/app/services/IShelterService.aidl`.

## Acciones reenviadas y callbacks de instalación

Las acciones públicas reenviadas usan tokens de corta duración y un solo uso, vinculados a la acción y al paquete de destino esperado. La ruta de callbacks de PackageInstaller usa un token multietapa vinculado a la sesión de instalación, para que la confirmación del usuario no lo consuma antes del callback terminal.

**Código afectado:** `app/src/main/java/dev/phantom/app/ui/DummyActivity.java`, `app/src/main/java/dev/phantom/app/security/SameProcessTokenRegistry.java`.

## Rutas y llamantes de File Shuttle

La resolución de rutas de File Shuttle normaliza las rutas solicitadas y comprueba su contención canónica, incluidos los enlaces simbólicos, antes de acceder a archivos. Las rutas inválidas o no resueltas fallan de forma segura. El servicio también verifica al llamante como defensa en profundidad; el permiso Binder y el handshake autenticado siguen formando parte del límite.

**Código afectado:** `app/src/main/java/dev/phantom/app/services/FileShuttleService.java`, `app/src/main/java/dev/phantom/app/util/StoragePathGuard.java`.

## Resultado de políticas del dispositivo

Las operaciones comprueban los valores booleanos que devuelven las API de administración Android y muestran el fallo en vez de indicar éxito cuando el sistema rechaza una operación. Así no se da por aplicada una restricción que falló.

**Código afectado:** `app/src/main/java/dev/phantom/app/security/policy/PolicyHardeningManager.kt`.

## Exposición del asistente y copias de seguridad

El asistente de configuración heredado activa `FLAG_SECURE` para impedir que su contenido aparezca en capturas o capturas de pantalla no seguras. Las reglas de extracción Android excluyen los datos de la app de las copias en la nube y de las transferencias entre dispositivos, reduciendo la transferencia accidental de estado de seguridad local.

**Código afectado:** `app/src/main/java/dev/phantom/app/ui/SetupWizardActivity.java`, `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/AndroidManifest.xml`.

## Límites de verificación

La auditoría del código registró pruebas de regresión para los cambios enumerados. Algunos comportamientos dependen del runtime entre perfiles Android y de la implementación del fabricante, por lo que una revisión de código no basta para demostrarlos. Consulta el README para conocer el estado actual de pruebas y emuladores. Esta lista solo incluye correcciones asociadas a componentes heredados de Shelter; no es una auditoría completa ni una certificación de seguridad.
