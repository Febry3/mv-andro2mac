# Tray

Tray moves text and images between your Mac and Android phone over the local
network, with no account, cloud, internet relay, Apple Developer ID or Google
Play Store account.

- The Mac runs a menu-bar app that advertises itself with Bonjour (plus a UDP
  broadcast fallback) and shows a pure-black notch/top-center clipboard panel.
- The phone pairs once by scanning a QR code.
- **Android → Mac**:
  - Highlight text in any app and tap **Copy to Mac** right in Android's
    floating text-selection toolbar (`ACTION_PROCESS_TEXT`).
  - Share text or an image from any app's Share sheet (`ACTION_SEND`).
  - Copy text or an image on Android, then tap **Send** in Tray, **To Mac** on
    the home-screen widget, or the **To Mac** Quick Settings tile.
- **Mac → Android**:
  - Copy text or an image on your Mac (or select a row in the Mac notch panel).
  - Tap **Get** in Tray on Android, **From Mac** on the home-screen widget, or
    the **From Mac** Quick Settings tile. Android opens one short encrypted
    `pull` connection to your Mac, copies the text or image straight to
    Android's clipboard, and lets you save images to Photos or share them — no
    background server or persistent notification needed on Android.
- Tray asks for no Accessibility service, so banking apps stay usable.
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
web/            landing page + Astro docs for the design system
.scratch/       tickets and per-ticket fix records
```

## macOS

Requirements: macOS 14+, Xcode 16+ (verified with Xcode 27.2 / Swift 6.4.2).

### Install from a GitHub release

Download `Tray-<version>-macos-arm64.zip` from the
[latest release](https://github.com/Febry3/mv-andro2mac/releases/latest),
unzip it, and move `Tray.app` to `/Applications`.

The app is ad-hoc signed and not notarized, so Gatekeeper blocks a plain
double-click. On macOS 15 and later, right-click → **Open** no longer bypasses
Gatekeeper either. Either approve it once in **System Settings → Privacy &
Security → Open Anyway**, or clear the download quarantine flag:

```sh
xattr -dr com.apple.quarantine /Applications/Tray.app
open /Applications/Tray.app
```

The release archive contains an Apple Silicon (arm64) build. On an Intel Mac,
build from source instead.

### Safest install without an Apple Developer ID (build from source)

Building locally avoids download quarantine flags, keeps full macOS App Sandbox
entitlements, and lets you sign with a persistent local certificate in your
Login Keychain so Keychain ACLs and Local Network permissions stay stable across
rebuilds:

```sh
cd mac
swift test                       # codec, handler, pull, image, keychain and TCP tests
./scripts/setup-local-cert.sh    # one-time: creates & trusts "Tray Local Signing" locally
./scripts/install-app.sh         # builds, signs, installs to /Applications/Tray.app and opens it
```

If you skip `setup-local-cert.sh`, `build-app.sh` still works using ad-hoc
signing (`--sign -`), though rebuilding may re-prompt for Keychain/Local Network
access.

The app has no Dock icon. Its menu shows pairing and advertising state and has
Pair phone, Unpair and Quit. The first launch may ask for Local Network access;
denying it produces a readable menu message instead of a crash.

The notch panel has a System tab with live CPU, memory, network, disk and
battery readings, sampled locally every two seconds. These values come from the
same sandbox-safe system APIs menu-bar monitors use; temperature, fan and GPU
sensors are deliberately not read.

At rest there is no visible notch component. Hovering the notch/top-bar center
opens the full 360×392 panel with **Clipboard**, **System** and **Pairing** tabs;
moving away hides it again. The panel is a non-activating window one level above
the menu bar (`mainMenu + 3`), so the window itself receives hover in the notch
strip — there is no mouse polling. Opening uses a 0.3 s intent delay and closing
a 0.22 s leave grace; the notch frame animates with springs so the motion stays
on the display's refresh rate, and the labels clear before the shape retracts.
Clipboard keeps the last 20 items copied on the Mac or received from the phone,
newest first (FIFO eviction). Click a row to put it back on the system clipboard
for a normal ⌘V, or drag it into another app. Items that apps mark as concealed
or transient (password managers) are ignored; nothing is written to disk. Pairing has its own QR page. The camera cutout stays
clear; the expanded body begins below the menu bar.

## Android

Requirements: JDK 21, Android SDK platform 37, build-tools 37.0.0.

### Safest install without a Google Play Store account

Instead of sideloading a `debuggable=true` APK or granting your browser/file
manager "Install unknown apps" permission, build a hardened R8-minified release
APK signed with your own personal local keystore and install over USB or
Wireless Debugging via `adb`:

```sh
cd android
./gradlew testDebugUnitTest
./scripts/setup-keystore.sh      # one-time: creates ~/.tray/android-release.jks + gitignored keystore.properties
./scripts/install-release.sh     # builds signed app-release.apk and installs via adb install -r
```

`minSdk` is 29, `compileSdk`/`targetSdk` are 37, package is `dev.febry.tray`.
QR scanning uses the bundled CameraX + ZXing scanner, so pairing works on phones
without Google Play Services.
Only `CAMERA`, `INTERNET`, network/multicast and local-network permissions are
requested. Tray does not declare or enable an Accessibility service, so it does
not trigger the Accessibility checks many banking apps use. Both `ShareActivity`
(`ACTION_SEND`) and `ProcessTextActivity` (`ACTION_PROCESS_TEXT`, **Copy to Mac**
in Android's text-selection toolbar) require an explicit tap before sending, and
no `tray://` deep link is registered.

## Web

The landing page and the visual language are documented as a static Astro +
React site in [`web/`](web/). The landing page lives at `/`; the design system
starts at `/design-system` and holds the shared tokens
(`design/tokens.json`), the pure-black notch specification and live previews of
the four mobile screens.

```sh
cd web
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
- The native panel is window-server verified with no resting component: the
  only Tray window is a clear 185×32 hover target at x=663, y=0. Posting a real
  mouse-move into the notch produced the 360×392 panel at x=576, y=0, and moving
  away returned to the 185×32 target. No timer or mouse-position poll is used.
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

