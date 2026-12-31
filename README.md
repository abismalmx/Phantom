<div align="center">

<img src="docs/assets/phantom-logo.png" alt="Phantom" width="140" height="140" />

# Phantom — Android work-profile privacy controls

[![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9-blueviolet)](https://kotlinlang.org/)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)

<a href="https://www.virustotal.com/gui/file/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b?nocache=1"><img src="https://www.virustotal.com/favicon.ico" alt="VirusTotal" height="20" /> VirusTotal scan</a> · <a href="https://hybrid-analysis.com/sample/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b"><img src="https://www.hybrid-analysis.com/favicon.svg" alt="Hybrid Analysis" height="20" /> Hybrid Analysis scan</a>

**Phantom manages a separate Android work profile from a local vault interface.**  
*This is a community fork of Shelter with additional vault and profile controls.*

<strong>English</strong> | <a href="README.es.md">Español</a>

📖 <strong>User guide:</strong> <a href="docs/user-guide.en.md">English</a> • <a href="docs/user-guide.es.md">Español</a><br />
💻 <strong>Developer guide:</strong> <a href="docs/developer-guide.en.md">English</a> • <a href="docs/developer-guide.es.md">Español</a>


<p><strong>Presentation video · English</strong></p>

<a href="https://github.com/abismalmx/Phantom/raw/refs/heads/main/docs/assets/presentacion/phantom-en.mp4"><img src="docs/assets/presentacion/phantom-en.jpg" alt="Download the presentation (with sound)" width="720" /></a>

[▶ Download the presentation (with sound)](https://github.com/abismalmx/Phantom/raw/refs/heads/main/docs/assets/presentacion/phantom-en.mp4)

</div>

## Contents

- [Overview](#overview) · [What makes it different](#what-makes-it-different) · [Features](#features)
- [Privacy and security](#privacy-and-security) · [Security fixes over Shelter](#security-fixes-over-shelter) · [Requirements](#requirements) · [Install](#install)
- [Build and develop](#build-and-develop) · [Data locations](#where-your-data-lives) · [Status and limits](#status-and-known-limits)
- [Documentation](#documentation) · [License](#license) · [Acknowledgements](#acknowledgements)

## Overview

Phantom is an Android app that uses the platform's managed work profile to isolate selected apps. The main code is Java and Kotlin, with Jetpack Compose for the vault interface. App state is stored on the device; Android's work-profile boundary provides the app separation. Phantom does not provide a cloud account or sync service.

## What makes it different

| Capability | Phantom | Android work profile by itself |
| --- | --- | --- |
| Manage app freezing, cloning and profile actions | Phantom UI and device-policy service | System settings or separate tools |
| Vault lock and decoy actions | Optional PIN, duress PIN and biometrics | Not provided by the profile container |
| Privacy controls | Profile policy toggles and optional Shizuku bridge | Varies by Android build and device owner |

## Features

### Work profile

- Clone supported apps between the personal and work profiles.
- Freeze, unfreeze, launch and batch-freeze work apps.
- Create unfreeze-and-launch shortcuts.

### Vault and privacy

- Master PIN, optional duress PIN, biometric unlock and configurable lock timeout.
- Screen-capture protection, profile interaction controls and optional quarantine controls.
- Temporary permission timers, gallery metadata cleanup and optional Shizuku-powered AppOps.

### Network and appearance

- Optional VPN lockdown modes for supported VPN apps; Phantom does not include a VPN transport.
- Launcher disguises for Phantom, Calculator, Notes and Clock.
- English and Spanish app text, with Automatic, English and Spanish selection in Settings.

## Privacy and security

Phantom runs on the device and uses Android device-policy APIs to manage a work profile. Vault secrets are protected with Android Keystore-backed encrypted storage; the PIN verifier uses PBKDF2-HMAC-SHA256. Optional Shizuku features require the user to install and authorize Shizuku. Work-profile isolation depends on the Android implementation and device vendor. These controls do not make a compromised operating system trustworthy.

### Antivirus scans and sensitive permissions

The included debug APK (`releases/Phantom-1.0.6-debug.apk`, SHA-256 `ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b`) has public reports on [VirusTotal](https://www.virustotal.com/gui/file/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b?nocache=1) and [Hybrid Analysis](https://hybrid-analysis.com/sample/ad0ffbf6bb8f7e040b83ff8827eb55dc6e7514bf09bb26ae965cf537a7fce48b). Phantom is not malware. The flagged permissions support legitimate Phantom features. Results cannot be guaranteed across all antivirus products, and may change by engine and scan date.

- `RECEIVE_BOOT_COMPLETED` lets Android restart the freeze watchdog after reboot if a queue of apps was still pending. It does not start general-purpose monitoring.
- `WRITE_EXTERNAL_STORAGE` (and, on modern Android, the special file access requested by the feature) is used in the work profile by File Shuttle and to remove metadata from gallery photos and videos. The gallery sanitizer skips its work when storage access is unavailable.
- `SYSTEM_ALERT_WINDOW` is requested by File Shuttle so it can launch the cross-profile file picker when Android restricts starting activities from the background. It is not used for ads or a persistent overlay.

Hybrid Analysis labels related to persistence or potentially dangerous permissions are false positives: Phantom is not malware. See the linked reports for each scanner's current results.

## Security fixes over Shelter

Phantom hardens inherited Shelter components, including cross-profile message authentication, forwarded-action tokens, File Shuttle path checks, device-policy result handling, setup-screen capture protection, and Android backup exclusions. The [security hardening note](docs/security-hardening.md#security-hardening-over-shelter) covers only these inherited-code corrections and their verification limits; it excludes Phantom-only features and unresolved findings.

## Requirements

| Target | Requirement |
| --- | --- |
| Android device | Android 7.0 / API 24 or later; managed profiles must be supported and available |
| Build environment | JDK 17 and Android SDK Platform 35; Gradle Wrapper is included |
| Optional advanced controls | Shizuku and its user-granted service, only for features that request it |

## Install

A locally built debug APK is included at [releases/Phantom-1.0.6-debug.apk](releases/Phantom-1.0.6-debug.apk), with a [SHA-256 checksum](releases/Phantom-1.0.6-debug.apk.sha256). It is debug-signed, not a Play Store release. Install it through Android's package installer or ADB on a test device. Work-profile provisioning is a separate Android setup flow; read the [user guide](docs/user-guide.en.md) before using it. To update an existing install, keep the same signing identity and package ID (`dev.phantom.app`).

## Build and develop

Run from the repository root:

| Command | Purpose |
| --- | --- |
| `./gradlew assembleDebug` | Build a debug APK under `app/build/outputs/apk/debug/` |
| `./gradlew lintDebug` | Run Android lint |
| `./gradlew testDebugUnitTest` | Run local unit tests (currently the visual-review test source has unresolved Compose references; see status) |
| `bash scripts/build-apk.sh --check` | Check release-script prerequisites and version metadata without building |
| `bash scripts/build-apk.sh` | Build and verify a versioned debug APK in `.apk-build-*` |

The checked-in APK build script verifies package metadata, ZIP structure, debug signature and SHA-256 checksum. Debug builds replace the default version code with a timestamp. See the [developer guide](docs/developer-guide.en.md) for the source map and release details.

## Where your data lives

Phantom stores app data in Android's private app storage. Android stores work-profile apps and their data in the managed profile. Vault secrets use Android Keystore-backed encrypted preferences. Uninstalling or deleting the work profile removes profile data; export/backup of vault secrets is not provided by Phantom.

## Status and known limits

The source identifies the app as version 1.0.6 (`versionCode` 7); debug APK metadata uses a build-time version-code override. The checked-in debug package is 1.0.6. Version 1.0.6 also compiles as an unsigned release APK from source. Unit-test compilation currently fails in `VaultVisualReviewTest` because Compose UI references are unresolved. Emulator visual verification was not completed because the available Android 34 AVDs stopped during boot. Work-profile behavior varies across OEM Android builds.

## Documentation

| Document | English | Spanish |
| --- | --- | --- |
| User guide | [User guide](docs/user-guide.en.md) | [Guía de usuario](docs/user-guide.es.md) |
| Developer guide | [Developer guide](docs/developer-guide.en.md) | [Guía de desarrollo](docs/developer-guide.es.md) |
| Third-party licenses | [Notices](THIRD-PARTY-NOTICES.md) | [Notices](THIRD-PARTY-NOTICES.md) |
| Interface review | [Screenshots and notes](docs/INTERFAZ.md) | [Capturas y notas](docs/INTERFAZ.md) |
| Security hardening over Shelter | [Summary](docs/security-hardening.md#security-hardening-over-shelter) | [Resumen](docs/security-hardening.md#endurecimiento-de-seguridad-respecto-a-shelter) |

## License

This fork retains the existing GNU GPL version 3 terms and notices from Shelter. See [`LICENSE`](LICENSE), the [upstream project](https://gitea.angry.im/PeterCxy/Shelter), and [GNU GPLv3](https://www.gnu.org/licenses/gpl-3.0.html).

## Acknowledgements

Phantom is a fork of [Shelter by Peter Cxy](https://gitea.angry.im/PeterCxy/Shelter). It also uses AndroidX, Jetpack Compose, Material Components, Shizuku, and the Inter and Bricolage fonts. See [third-party notices](THIRD-PARTY-NOTICES.md).
