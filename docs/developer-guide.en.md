# Phantom developer guide

**How to read this guide:** sections 1–7 cover structure and runtime; 8–16 cover subsystems and release; 17–20 cover verification and maintenance. Paths are relative to the repository root.

## Table of contents

1. [Orientation](#1-orientation)
2. [Stack and repository anatomy](#2-stack-and-repository-anatomy)
3. [Build, run and test](#3-build-run-and-test)
4. [Runtime topology](#4-runtime-topology)
5. [Service layer and IPC](#5-service-layer-and-ipc)
6. [Data model](#6-data-model)
7. [Frontend architecture](#7-frontend-architecture)
8. [Work-profile operations](#8-work-profile-operations)
9. [Vault and authentication subsystem](#9-vault-and-authentication-subsystem)
10. [Integrations](#10-integrations)
11. [Privacy policy subsystem](#11-privacy-policy-subsystem)
12. [Background and maintenance subsystem](#12-background-and-maintenance-subsystem)
13. [Alternate runtime and visual review](#13-alternate-runtime-and-visual-review)
14. [Security model](#14-security-model)
15. [Platform specifics](#15-platform-specifics)
16. [Release pipeline](#16-release-pipeline)
17. [Tests](#17-tests)
18. [Licensing and notices](#18-licensing-and-notices)
19. [Contributing](#19-contributing)
20. [Troubleshooting](#20-troubleshooting)

## 1. Orientation

Phantom is a single Android application that extends Shelter with a Compose vault and profile-security controls. The core constraint is Android’s device-policy and managed-profile model; Phantom is not a general-purpose container or a server.

## 2. Stack and repository anatomy

The app is one Gradle module. Java contains legacy activities, receivers and services; Kotlin contains the vault UI and newer security subsystems; AIDL defines the service boundary. `app/src/main/res` contains localized strings and Android resources; `app/src/test` contains JVM/Robolectric tests; `scripts/build-apk.sh` packages a verified debug APK.

## 3. Build, run and test

Use JDK 17 and Android SDK Platform 35. Run `./gradlew assembleDebug`, `./gradlew lintDebug`, or `./gradlew testDebugUnitTest`. The packaging wrapper is `bash scripts/build-apk.sh`; `--check` validates prerequisites only. Current unit-test compilation is blocked by unresolved Compose symbols in `VaultVisualReviewTest`.

## 4. Runtime topology

The Android app process hosts `VaultActivity`/Compose and legacy UI. `ShelterService` performs profile-owner operations and exposes AIDL; `DummyActivity` routes cross-profile actions. Android system services provide DevicePolicyManager, PackageManager, alarms, Keystore and managed-profile isolation. Optional Shizuku is a separate privileged service.

## 5. Service layer and IPC

`IShelterService.aidl` is the cross-profile service contract. `ShelterService` implements app enumeration, cloning/freezing and selected policy operations; `ServiceBridge` binds the vault to that service. `DummyActivity` validates action-specific pending tokens before forwarding requests. Calls can fail when the work profile is absent, paused or unavailable; UI status is surfaced as resource-backed messages.

## 6. Data model

There is no SQL database or schema migration layer. Preferences store vault and feature state; sensitive vault data is encrypted with Android Keystore-backed crypto. Temporary permissions are represented by package/permission records with grant state and expiration timestamps. Keep persistence changes backward compatible with existing preference keys.

## 7. Frontend architecture

`VaultActivity` hosts `PhantomRoot`; `VaultShell` provides navigation and composes Dashboard, Apps, Privacy, Settings and Lock screens. Compose reads `VaultViewModel` state flows and Android strings through `stringResource`. `PhantomTheme` owns typography and Material 3 colors.

## 8. Work-profile operations

The inherited Shelter service and wrappers handle package discovery, cloning, uninstall, freeze and launch. Operations must respect Android profile boundaries and system-app restrictions. UI labels should remain resource-backed in both `values` and `values-es`.

## 9. Vault and authentication subsystem

`PhantomVaultAuth`, `VaultAuthCore`, `PinHasher`, `PinAttemptThrottle` and inactivity-lock components implement PIN verification, throttling, duress mode and lock scheduling. PIN derivation uses PBKDF2-HMAC-SHA256. Security-sensitive actions should remain isolated from composable presentation code.

## 10. Integrations

Shizuku integration lives in `privilege/ShizukuPrivilegeBridge.kt`; it is optional and must degrade when unavailable. Community VPN recognition uses certificate digests in `security/vpn/CommunityVpnConnector.kt`; Phantom configures policy but does not implement a VPN tunnel. Network endpoints are not required for the core app.

## 11. Privacy policy subsystem

`PolicyHardeningManager` applies device-policy restrictions such as capture, camera, microphone, USB/debugging and profile interaction where Android permits. `Zero-Bridge` reduces cross-profile pathways. Each policy must check owner state and handle OEM/API differences.

**Personal screen protection** in the personal profile uses `PersonalCaptureGuardService` (`app/src/main/java/dev/phantom/app/security/capture/PersonalCaptureGuardService.kt`), an `AccessibilityService` that keeps a `TYPE_ACCESSIBILITY_OVERLAY` window with `FLAG_SECURE`. The “Set up accessibility” button only opens `Settings.ACTION_ACCESSIBILITY_SETTINGS` (`VaultViewModel.openPersonalCaptureAccessibilitySettings`). The app cannot lift the **Restricted setting** prompt that Android 13+ applies to apps installed outside an app store by itself; for development, install or update over ADB and grant the AppOp:

```bash
adb install -r releases/Phantom-1.0.6-debug.apk
adb shell appops set dev.phantom.app ACCESS_RESTRICTED_SETTINGS allow
adb shell appops get dev.phantom.app ACCESS_RESTRICTED_SETTINGS
```

`adb install -r` preserves app data. Verify the AppOp reports `allow` before enabling the service in **Settings → Accessibility → Personal screen protection**; uninstalling and reinstalling resets the permission. On Android 13+ you can also allow it from **Settings → Apps → Phantom → ⋮ → Allow restricted settings**.

## 12. Background and maintenance subsystem

Freeze queue/watchdog code schedules deferred freeze operations. Temporary permission jobs and alarms revoke eligible grants. Gallery sanitization scans media metadata and rewrites supported formats without recoding image pixels. Respect cancellation, storage permissions and profile ownership.

## 13. Alternate runtime and visual review

Robolectric visual review renders Compose screens with seeded lab state and writes PNGs under `app/build/reports/visual-review`. It is not a live-device integration test. The current visual test class has unresolved UI references at test compilation, so those screenshots must not be described as newly verified.

## 14. Security model

Relevant controls include Android’s managed-profile boundary, `FLAG_SECURE`, Keystore-backed encrypted preferences, PBKDF2 PIN verification, caller/package checks, nonces and expiring one-use tokens. Manifest permissions and exported components are in `app/src/main/AndroidManifest.xml`; shrinker rules are in `app/proguard-rules.pro`. OEM system defects and a compromised OS remain outside Phantom’s control.

## 15. Platform specifics

The app targets SDK 35 and supports min SDK 24; Java/Kotlin bytecode targets 1.8. The build requires SDK Platform 35 and Build Tools 35.0.0. `build-apk.sh` uses the local debug identity; never commit signing keys. For a release, configure a maintainer-owned key outside the repository and update the release signing process explicitly.

## 16. Release pipeline

Set `versionName` and `versionCode` in `app/build.gradle`, run `bash scripts/build-apk.sh --check`, then `bash scripts/build-apk.sh`. The script runs `assembleDebug`, checks APK metadata/package/ZIP, verifies the Android debug signature and writes SHA-256 under `.apk-build-<version>-*/`. Debug output overrides version code with a timestamp; no release signing pipeline is configured.

## 17. Tests

The project has JUnit/Robolectric tests under `app/src/test` and instrumentation scaffolding under `app/src/androidTest`. Run `./gradlew testDebugUnitTest`; run `./gradlew connectedDebugAndroidTest` only with a working device. Tests cover selected security primitives and policy logic; they do not establish compatibility with every OEM. Current test compilation fails in the visual review class.

## 18. Licensing and notices

The project retains GPLv3 and identifies Shelter as upstream. Preserve upstream attribution and inspect each dependency’s license. Font OFL texts are included in `docs/assets`; see `THIRD-PARTY-NOTICES.md`.

## 19. Contributing

Keep changes focused, preserve upstream notices, use resource strings for user-facing text, and add regression coverage for security behavior. Before submitting, run the build and lint commands and report any unavailable device checks. Never commit local SDK paths, build output, logs, credentials, or signing stores.

## 20. Troubleshooting

If Gradle cannot locate SDK 35, install that platform and Build Tools 35.0.0 or set a local `sdk.dir` (do not commit it). If the wrapper reports JDK incompatibility, use JDK 17–21. If tests fail on unresolved Compose symbols, repair test source wiring before claiming tests pass. If provisioning fails, check for an existing profile and OEM restrictions. If **Restricted setting** appears while enabling accessibility, apply the `ACCESS_RESTRICTED_SETTINGS` AppOp described in section 11.
