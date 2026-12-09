# Fix record: 01 Interop gate — project skeletons and the wire contract

## Problem

The repository contained only the spec and tickets. There was no macOS app, no
Android app, and no executable wire contract. Nothing could prove that the two
future halves would produce the same bytes.

## Fix

- Added `mac/` (Swift package `TrayCore` plus a menu-bar executable) and
  `android/` (Kotlin/Compose Gradle project, package `dev.febry.tray`).
- Moved the canonical spec to `protocol/spec.md` and wrote the normative
  `protocol/protocol.md`: `CLP1` magic, 36-byte greeting, 68-byte request prefix,
  request plaintext, 16-byte response prefix, KDF labels, AAD rules, limits,
  timeouts and error codes.
- Implemented the codec, KDF, AES-256-GCM sealing/opening, strict header
  validation, exact-byte reads and all limits in both languages. Both test suites
  load `protocol/test-vector.json` from the repository rather than copying values.
- Mac app: `LSUIElement` menu-bar app, App Sandbox with `network.server` and
  `network.client`, `NSLocalNetworkUsageDescription` and `NSBonjourServices`.
  Built and ad-hoc signed by `mac/scripts/build-app.sh`.
- Android: `minSdk 29`, `compileSdk`/`targetSdk 37`, `allowBackup=false`, and only
  the permissions needed by later tickets (`INTERNET`, network state, multicast,
  local network). The milestone-01 "INTERNET only" line is superseded by
  tickets 02/07; no storage, contacts, camera or location permission was added.

## Evidence

Compiled and run on this machine (macOS 27.2 / Xcode 27.2 / Swift 6.4.2,
JDK 21, Android SDK 37, build-tools 37.0.0):

- `swift test`: **58 tests, 0 failures**. They reproduce `c2sKey`, `s2cKey`, the
  68-byte prefix, request plaintext, request ciphertext+tag and response
  ciphertext+tag byte for byte; round-trip text and image requests; reject a
  header over 4 KiB, a length mismatch, an unknown type, an oversized `ctLen`
  before body allocation, a flipped ciphertext byte, a flipped header byte and a
  wrong key.
- `./gradlew testDebugUnitTest assembleDebug`: **63 tests passed, 0 failures,
  1 opt-in live-Mac test skipped** in the default run. The same vector
  assertions are implemented in `TestVectorTest.kt`.
- Mac app bundle built and launched; `pgrep -x Tray` shows it running. The bundle
  reports `LSUIElement=true`, identifier `dev.febry.tray`, and the sandbox
  entitlements above (`codesign --display --entitlements -`).
- Android APK built. `aapt2 dump badging` reports `dev.febry.tray`,
  `minSdkVersion 29`, `targetSdkVersion 37`, `allowBackup=false`. Installed on a
  Pixel_10a API 37 emulator and launched `dev.febry.tray/.MainActivity` with no
  `FATAL EXCEPTION`.

Not tested on real hardware: no physical Android phone was attached. The Mac app
was run for real on this MacBook Pro; the Android app was run on an emulator.

## Verification command

```sh
# Mac
cd mac && swift test && ./scripts/build-app.sh && open build/Tray.app

# Android
cd android && ./gradlew clean testDebugUnitTest assembleDebug
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head
```

## Residual risks

- No real-phone build/install of the Android app was performed.
- The Mac app is built by SwiftPM plus a bundle script rather than an Xcode
  project. The build/sign/launch path is verified, but Xcode IDE integration is
  not provided.
- The vector proves fixed-vector compatibility; it does not prove hardware
  Keystore/Keychain behaviour, which is covered (or deferred) in later records.
