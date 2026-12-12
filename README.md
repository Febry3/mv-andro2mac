# Tray

Tray moves text and images from an Android phone to a Mac over the local
network, with no account, cloud or internet relay. It is one-way by design.

- The Mac runs a menu-bar app that advertises itself with Bonjour and shows a
  pure-black notch extension below the menu bar.
- The phone pairs once by scanning a QR code.
- Sharing from Android opens a preview; an explicit **Send** opens one short
  authenticated, encrypted TCP connection and the Mac writes the item to the
  clipboard.
- The wire contract lives in [`protocol/`](protocol/) and is implemented from the
  same canonical vector on both sides.

Product spec: [`protocol/spec.md`](protocol/spec.md).
Wire contract: [`protocol/protocol.md`](protocol/protocol.md).
Canonical bytes: [`protocol/test-vector.json`](protocol/test-vector.json).

## Repository layout

```
protocol/       spec, wire contract and shared test vector
mac/            Swift package: TrayCore, menu-bar app, XCTest suite
android/        Gradle project: Kotlin/Compose app, JVM unit tests
design-system/  Astro + React documentation for the design system
.scratch/       tickets and per-ticket fix records
```

## macOS

Requirements: macOS 14+, Xcode 16+ (verified with Xcode 27.2 / Swift 6.4.2).

```sh
cd mac
swift test                 # codec, handler, image, keychain and real-TCP tests
./scripts/build-app.sh     # builds and ad-hoc signs build/Tray.app
open build/Tray.app
```

The app has no Dock icon. Its menu shows pairing and advertising state and has
Pair phone, Unpair and Quit. The first launch may ask for Local Network access;
denying it produces a readable menu message instead of a crash.

The menu bar also shows a compact two-line CPU/memory readout, sampled locally
every two seconds. The menu lists CPU, memory, network throughput, disk usage
and battery state (battery only on Macs that have one). These values come from
the same sandbox-safe system APIs menu-bar monitors use; temperature, fan and
GPU sensors are deliberately not read.

At rest there is no top-notch component — only a super-thin 2pt black line below
the menu bar, 120pt wide (narrower than the notch), with no dot or count.
Hovering the notch/top-bar center still opens the full 360×392 panel with
**Clipboard** and **Pairing** tabs; moving away returns to the thin line. The wrap passes clicks through, so it does not block the menu bar.
The hover trigger still uses a 120 Hz mouse-position poll because macOS routes
the menu-bar strip's input to the menu bar; opening/closing uses a short fade and
a 250 ms leave grace. Clipboard keeps the last 12 text/image items in memory,
newest first; rows can be dragged into other apps. Pairing has its own QR page.
The camera cutout stays clear; the expanded body begins below the menu bar.

## Android

Requirements: JDK 21, Android SDK platform 37, build-tools 37.0.0.

```sh
cd android
./gradlew testDebugUnitTest
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`minSdk` is 29, `compileSdk`/`targetSdk` are 37, package is `dev.febry.tray`.
Only `INTERNET`, network/multicast and local-network permissions are requested.
The share activity is exported because Android requires it; it never sends on
open, only on an explicit Send tap, and no `tray://` deep link is registered.

## Design system

The visual language is documented as a static Astro + React site in
[`design-system/`](design-system/). It holds the shared tokens
(`design/tokens.json`), the pure-black notch specification and live previews of
the four mobile screens.

```sh
cd design-system
npm install
npm run dev       # http://127.0.0.1:4321
npm run build     # static output in dist/
```

## Verification

The per-ticket records in `.scratch/tray-v1/fixes/` separate what was compiled
from what was tested. In particular, a physical Android phone is not attached to
this machine, so real-phone/hotspot/notch-panel checks are recorded as residual
risks rather than claimed as hardware passes.

Verified on this machine:

- 69 macOS tests, including the canonical vector, hostile-input rejection,
  real-TCP loopback, Keychain, image orientation/metadata, gallery capacity,
  and notch placement.
- 63 Android JVM tests plus one opt-in live-Mac test; the opt-in test ran the
  real Android transport against the running Mac app and received an
  authenticated `ok`.
- The Mac app advertised on Bonjour and the API 37 emulator found it
  automatically.
- A live text send copied byte-identical text to the Mac clipboard, and a live
  orientation/GPS JPEG pasted as a correctly oriented PNG with no metadata.
- The native thin line is window-server verified at 120×2, x=696, y=32.
  Hovering the top-center notch produced the 360×392 panel at x=576, y=0, and
  moving away left only the 2pt line. The line is `ignoresMouseEvents`, so it
  does not block menu-bar clicks.
- Live authenticated text and image sends populated the gallery at 1 of 12 and
  2 of 12 (verified on the previous panel layout; the gallery/store code is
  unchanged). Rows themselves were not manually dragged because synthetic
  clicks/drags are blocked without accessibility permission.
- A rebuilt ad-hoc app can trigger a macOS Keychain password prompt for an
  existing test pairing; choose **Always Allow** or **Allow** once. The keychain
  read runs off the main thread, so the panel still appears while the prompt is
  open.
- A full-duplex wire capture contained no readable payload, and the app logs
  contained no keys, pairing IDs or payloads.

