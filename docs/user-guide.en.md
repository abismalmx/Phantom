# Phantom user guide

**How to read this guide:** bold text names screens and actions; `monospace` marks paths and commands. Follow Android system prompts for profile provisioning. The interface and settings are also described in the README.

## Table of contents

1. [What Phantom is (and is not)](#1-what-phantom-is-and-is-not)
2. [Glossary](#2-glossary)
3. [Before you start](#3-before-you-start)
4. [Installing](#4-installing)
5. [First run](#5-first-run)
6. [Managing the work profile](#6-managing-the-work-profile)
7. [Daily app workflow](#7-daily-app-workflow)
8. [PIN and vault](#8-pin-and-vault)
9. [Privacy controls](#9-privacy-controls)
10. [Optional Shizuku features](#10-optional-shizuku-features)
11. [Network and VPN](#11-network-and-vpn)
12. [Backup and restore](#12-backup-and-restore)
13. [Settings reference](#13-settings-reference)
14. [Where data lives](#14-where-data-lives)
15. [Keyboard shortcuts](#15-keyboard-shortcuts)
16. [FAQ](#16-faq)
17. [Troubleshooting](#17-troubleshooting)
18. [Known limits](#18-known-limits)
19. [Related documents](#19-related-documents)

## 1. What Phantom is (and is not)

Phantom is a control panel for Android’s managed work profile: think of it as a second, separately administered workspace on the same device. It can manage apps and profile policies; it is not a VPN provider, cloud vault, or replacement for a trustworthy operating system.

## 2. Glossary

A **work profile** is Android’s managed user space. **Clone** means installing a compatible app in the other profile. **Freeze** suspends a managed app. **Shizuku** is an optional service that lets approved apps call selected system APIs. A **decoy PIN** opens a reduced decoy session or performs the configured duress action.

## 3. Before you start

Checklist: use Android 7/API 24 or newer, ensure your ROM supports managed profiles, and decide which apps belong in the work profile. Shizuku is optional. Make sure no incompatible work profile is already configured.

## 4. Installing

Build or obtain a debug APK from a trusted maintainer, install `dev.phantom.app`, then follow Android’s work-profile provisioning prompts. Tap Phantom’s notification if the system asks you to finish provisioning. **Expected result:** Phantom opens its dashboard and reports the work profile connected.

### Personal screen protection on Android 13 or later

**Personal screen protection** uses an accessibility service. On Android 13 or later, the system blocks enabling accessibility services for apps installed outside an app store with a **Restricted setting** message. Turning off other Phantom controls does not remove that block: it is an Android policy.

For this feature, install or update Phantom over ADB and grant the restricted-settings permission for the personal profile:

```bash
adb install -r releases/Phantom-1.0.6-debug.apk
adb shell appops set dev.phantom.app ACCESS_RESTRICTED_SETTINGS allow
adb shell appops get dev.phantom.app ACCESS_RESTRICTED_SETTINGS
```

The last command must print `ACCESS_RESTRICTED_SETTINGS: allow`. Then open **Settings → Accessibility → Personal screen protection** and enable it. `adb install -r` updates the app while keeping your data. If you uninstall and reinstall Phantom, run the `appops` command again.

Alternatively, after trying to enable the service and seeing the prompt, you can use **Settings → Apps → Phantom → ⋮ → Allow restricted settings**.

## 5. First run

The dashboard summarizes personal and work spaces, profile connection state, and urgent actions. The bottom navigation opens Apps, Privacy, and Settings. If no profile exists, use the setup action shown on the dashboard. **Expected result:** the dashboard reflects the real profile state.

## 6. Managing the work profile

Open **Apps**, select a profile tab, and use an app’s menu to clone, freeze, unfreeze, or launch it where supported. Use batch actions only after reviewing the selected list. **Expected result:** Android reflects the operation in the selected profile.

## 7. Daily app workflow

Search by app name, switch Personal/Work tabs, and open an app row for available operations. A frozen app must be unfrozen before normal launch. Shortcuts can combine unfreeze and launch. **Expected result:** the chosen app opens in its intended profile.

## 8. PIN and vault

In **Settings**, configure a master PIN before enabling vault protections. Store the PIN safely; Phantom has no recovery server. A duress PIN can be configured with a decoy or destructive action. **Expected result:** leaving the app follows the selected lock timeout.

## 9. Privacy controls

In **Privacy**, enable only controls you understand. Available controls include screen capture, clipboard/profile interaction, camera, microphone, USB/debugging, app linking and temporary permissions. Some policies require an active work profile or device-owner privileges.

**Personal screen protection** requires the “Personal screen protection” accessibility service. On Android 13 or later, install or update Phantom over ADB and grant `ACCESS_RESTRICTED_SETTINGS` as described in section 4.

## 10. Optional Shizuku features

Install Shizuku from a source you trust, start its service using its own instructions, then grant Phantom access when prompted. Phantom uses it for selected AppOps and optional profile controls. Revoke access from Shizuku when no longer needed.

## 11. Network and VPN

Phantom can enforce supported VPN lockdown modes and recognize selected community VPN apps by signing-certificate digest. It does not route traffic itself. Install and configure the VPN app separately; verify connectivity before enabling lockdown.

## 12. Backup and restore

Phantom has no in-app backup/export flow for vault secrets. Android backup is disabled for the app. Record recovery-critical information separately and understand that removing the work profile deletes its app data. Reinstalling Phantom does not restore profile contents.

## 13. Settings reference

**Vault** controls PIN, biometrics, screen security, lock timeout, and exact alarms. **Privacy** controls profile policies. **Keyboard** restricts permitted input methods. **Network** controls VPN mode. **Disguise** changes the launcher label/icon. **App language** offers Automatic, English, and Spanish.

## 14. Where data lives

App preferences and encrypted vault data reside in Android’s private app storage; Android keeps work apps and their data in the work profile. Uninstalling or deleting the work profile removes associated data. Phantom does not synchronize data to a server.

## 15. Keyboard shortcuts

Phantom does not document app-specific keyboard shortcuts. Android system navigation and external keyboard behavior depend on the device and launcher.

## 16. FAQ

**Does Phantom need root?** No; Shizuku is optional. **Does it include a VPN?** No. **Can it clone every app?** No; Android and app policies can block cloning. **Does it restore a deleted profile?** No. **Can I use another language?** The app currently offers Automatic, English, and Spanish. **Can I hide Phantom?** A disguise changes launcher identity, not the package or all system traces. **Will it work on every OEM ROM?** Not guaranteed. **Can I recover a forgotten PIN?** There is no cloud recovery flow.

## 17. Troubleshooting

If setup says a profile already exists, inspect Android Settings before removing anything. If a policy toggle is unavailable, check profile-owner status and required permissions. If Shizuku controls are inactive, reconnect Shizuku and retry. If an app will not clone, use its store inside the work profile if available. If **Restricted setting** appears when enabling **Personal screen protection**, follow the ADB procedure in section 4; it is an Android restriction, not a Phantom bug.

## 18. Known limits

Work-profile support varies by OEM. Some controls need device-owner status or Shizuku. The Android 34 AVDs available during this preparation did not boot, so emulator behavior was not visually confirmed. Consult the README for current build/test status.

## 19. Related documents

See the [README](../README.md), the [developer guide](developer-guide.en.md), [LICENSE](../LICENSE), [third-party notices](../THIRD-PARTY-NOTICES.md), and the upstream [Shelter project](https://gitea.angry.im/PeterCxy/Shelter).
