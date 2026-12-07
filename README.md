# OIV-PIA

**OpenIV Package Installer for Android** — a liquid-glass Android app that installs GTA V `.oiv` mod packages without OpenIV, by porting the CodeWalker OIV installer engine to Kotlin.

This repository started as a clone of [`crxhvrd/CodeWalkerProjects`](https://github.com/crxhvrd/CodeWalkerProjects). The original C# sources are kept under `CodeWalker.*` as the reference implementation; the Android app lives in [`android/`](android/) and the ported engine in [`android/oivcore`](android/oivcore/). See [`android/DESIGN.md`](android/DESIGN.md) for the internal API contract.

## What the original installer does

An `.oiv` is a ZIP containing `assembly.xml` (metadata + a `<content>` operation tree), a `content/` folder, and an optional `icon.png`. The installer:

1. Parses the manifest into operations: `<archive>`, `<add>`, `<delete>`, `<text>`, `<xml>`, `<pso>`, `<defragmentation>`.
2. Detects GTA V Legacy vs Enhanced and derives RPF encryption keys from the user's own game executable.
3. Copies touched game archives into `mods/` so originals are never modified.
4. Opens the copies as RPF archives, converts them to OPEN encryption, and applies the operations.
5. Records a backup session so every install can be reverted from **Manage Mods**.

OIV-PIA ports that pipeline to Kotlin/JVM. Keys are always derived at runtime from game files the user points at — no copyrighted key material is bundled in this repository.

## Features

- Import `.oiv` / `.rpf` packages through the Android Storage Access Framework, or share a file into the app.
- Package detail view with icon, author links, description, version, game-version compatibility check and a preview of the operation tree.
- Configurable game folder: type an absolute path (for a Windows GTA folder exposed by Winlator / GameNative) or grant a SAF document tree.
- Install progress and live log, with an optional skip-backup mode.
- Manage Mods: revert a single install, or reset all recorded files to vanilla.
- Liquid-glass UI: frosted translucent cards, blurred ambient gradients, glass navigation, spring motion and haptics.

## Building

CI builds a signed release APK on every push: see [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml). Download the APK from the workflow run's **Artifacts**, or from a `v*` tag release.

Locally (requires Android SDK 35 + build-tools 35.0.0):

```bash
cd android
./gradlew assembleRelease
```

The app module reads `OIVPIA_KEYSTORE_PATH`, `OIVPIA_KEYSTORE_PASSWORD`, `OIVPIA_KEY_ALIAS` and `OIVPIA_KEY_PASSWORD` for release signing; without them it falls back to the debug key.

## Requirements on the device

- Android 8.0 (API 26) or newer.
- A GTA V folder the app can write to (`mods/` copy-on-write). For Winlator/GameNative setups, point Settings at the shared folder containing `GTA5.exe`, `GTA5_Enhanced.exe` or `eboot.bin`.
- A mods loader in the game for `mods/` to take effect (`OpenIV.asi` on Legacy, `OpenRPF.asi` on Enhanced).

## Status

The manifest parser, operation model, RPF read/write, text/XML edits, copy-on-write installs and backup/uninstall are implemented in Kotlin. PSO binary-metadata rebuild fidelity is the hardest part of the original engine and is being hardened incrementally; failed rebuilds refuse the write rather than corrupting a game file (matching the original's safety behavior). Issues and PRs welcome.

## Credits & license

Engine port derived from CodeWalker and the CodeWalker OIV Installer by dexythegreat and contributors, and from OpenIV format work by Neodymium — both carry permissive MIT-style licenses reproduced in the original sources in this repository. This port is unaffiliated with Rockstar Games or OpenIV.
