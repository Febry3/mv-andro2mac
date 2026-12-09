# Tray for Android

The phone half of Tray: share text or one image from Android to a paired Mac on the
same Wi-Fi. The wire contract lives in [`../protocol/`](../protocol/) and is
normative.

## Build and test

Requirements: JDK 21, Android SDK with platform 37 and build-tools 37.0.0.

```sh
cd android
./gradlew testDebugUnitTest
./gradlew assembleDebug
# or both
./gradlew testDebugUnitTest assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`.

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
- `app/src/main/kotlin/dev/febry/tray/ui/` — Compose Home, Pairing, Share and Result
  screens.

## Behaviour notes

- The share activity is exported only because `ACTION_SEND` requires it. It reads
  and previews on open; only an explicit **Send** tap opens a connection.
- No `tray://` deep link is registered. QR payloads are accepted only from the
  in-app Google code scanner.
- Discovery is bounded to 10 seconds, stops on pause/leave, and takes a
  `MulticastLock` only below API 33. `ACCESS_LOCAL_NETWORK` is requested at runtime
  on API 36+.
- Images are read from `content://` only, limited to 20 MiB / 50 MP, and sent as
  original bytes (the Mac applies orientation and strips metadata). Nothing is
  written to disk.
- Logs contain fixed reason codes only: no keys, QR contents, nonces or payloads.
- The only declared permissions are `INTERNET`, `ACCESS_NETWORK_STATE`,
  `CHANGE_WIFI_MULTICAST_STATE` and `ACCESS_LOCAL_NETWORK`. AndroidX also contributes
  its signature-level `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
