# Tray for Android

The phone half of Tray: move text and images between Android and a paired Mac on
the same Wi-Fi. The wire contract lives in [`../protocol/`](../protocol/) and is
normative.

## Build and install (no Google Play Store required)

Requirements: JDK 21, Android SDK with platform 37 and build-tools 37.0.0.

```sh
cd android
./gradlew testDebugUnitTest
./scripts/setup-keystore.sh      # one-time personal release keystore (~/.tray/android-release.jks)
./scripts/install-release.sh     # builds R8-minified, signed app-release.apk and runs adb install -r
```

The signed release APK is `app/build/outputs/apk/release/app-release.apk`
(`debuggable=false`). For quick development builds you can still run
`./gradlew assembleDebug`.

Unit tests run on the JVM and load the canonical vector directly from
`../protocol/test-vector.json` via a Gradle-provided system property. No emulator or
device is needed for them.

## Layout

- `app/src/main/kotlin/dev/febry/tray/protocol/` — pure JVM wire core: KDF, request
  prefix/sealing/opening, strict header JSON, response codec, pairing URI parser and
  failure taxonomy. It has no Android imports.
- `app/src/main/kotlin/dev/febry/tray/pairing/` — pure pairing state + Android
  SharedPreferences/Keystore implementations. The pairing key is imported as a
  non-exportable HMAC-SHA256 key under the alias `tray-pairing-v1`; there is no
  plaintext-key fallback.
- `app/src/main/kotlin/dev/febry/tray/share/` — share-source seam (`ContentAccess`)
  and validation for `content://` text/images.
- `app/src/main/kotlin/dev/febry/tray/net/` — `NsdManager` discovery and the
  one-connection-per-send socket transport.
- `app/src/main/kotlin/dev/febry/tray/clipboard/` — explicit clipboard send:
  the focused clipboard reader, the one-shot sender and its UI controller.
- `app/src/main/kotlin/dev/febry/tray/ui/` — Compose Scanner, Connected, Pairing,
  Share and Result screens.

## UI

The app is monochrome: black, white and a small grey scale. Google Sans and
Google Sans Text are bundled under `app/src/main/res/font/` (SIL OFL 1.1; see
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)). The composition keeps one
inverted black hero card, a quiet switch row, text actions, full-pill controls,
28–32 dp card radii and a lot of whitespace. Headings are two-tone: ink for the
first line, grey for the second. The connected card draws a phone-to-Mac pulse
when the link is reachable.

There are two launch states. With no stored pairing the app opens on the
scanner screen. Once a pairing key exists it opens on the connected screen;
pairing returns briefly to a confirmation and then swaps back to connected.

The connected screen exposes **Phone → Mac** (**Send**) and **Mac → Phone**
(**Get**). Android 10+ blocks background clipboard reads, and an Accessibility
service would make banking apps refuse to open, so Tray reads or writes the
clipboard only on explicit user actions while one of its own windows has focus.
Sensitive clips are skipped on both sides.

## Behaviour notes

- First launch shows a one-time setup screen explaining and requesting the two
  runtime permissions (Camera and, on Android 17+, Local network), with links to
  Android settings if a permission is denied. Android 16 and older do not have
  the local-network runtime permission, so it is treated as granted there.
- Highlighting text in any app exposes **Copy to Mac** right inside Android's
  floating text-selection toolbar (`ACTION_PROCESS_TEXT`). Tapping it opens a
  compact translucent overlay over the current app and sends only on confirm.
- A home-screen **Tray Clipboard** widget and two Quick Settings tiles
  (**To Mac** and **From Mac**) let you send your current Android clipboard
  (text or copied image) or pull your Mac's latest text/image straight onto
  Android's clipboard in one tap. Received images can be pasted directly via a
  private single-slot `FileProvider` URI or saved to Photos via `MediaStore`
  without requesting storage permissions.
- The share activity (`ACTION_SEND`) and process-text activity
  (`ACTION_PROCESS_TEXT`) are exported only because Android requires it. Both
  preview on open and send only on an explicit tap.
- Clipboard send supports both plain text and copied `content://` images while
  skipping clips marked sensitive (`IS_SENSITIVE`).
- No `tray://` deep link is registered. QR payloads are accepted only from the
  in-app CameraX + ZXing scanner, which runs fully on-device without Google Play
  Services.
- Discovery is bounded to 10 seconds, stops on pause/leave, and takes a
  `MulticastLock` only below API 33. `ACCESS_LOCAL_NETWORK` is requested at runtime
  on API 37+. Alongside Bonjour it sends a UDP broadcast discovery request to
  port 42424 and accepts a unicast reply, so networks that filter multicast
  between clients still work.
- Images are read from `content://` only, limited to 20 MiB / 50 MP, and sent as
  original bytes (the Mac applies orientation and strips metadata). Nothing is
  written to disk.
- Logs contain fixed reason codes only: no keys, QR contents, nonces or payloads.
- The only declared permissions are `CAMERA`, `INTERNET`, `ACCESS_NETWORK_STATE`,
  `CHANGE_WIFI_MULTICAST_STATE` and `ACCESS_LOCAL_NETWORK`. AndroidX also contributes
  its signature-level `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. There is no
  Accessibility service declaration in the manifest.
