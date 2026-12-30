# Tray v1 — Spec

Source: the ClipShare v1 Agent Handoff (2026-12-08), renamed to Tray on
2026-12-10. Confirmed with the user: macOS 14+ target, Android `minSdk` 29 with
`compileSdk`/`targetSdk` 37, app name Tray, bundle/package `dev.febry.tray`, local
ad-hoc signing, direct install only.

## Problem Statement

Moving a link, a note, a screenshot or a photo between an Android phone and a
MacBook means emailing it to yourself, putting it in a cloud drive, or bouncing it
through a chat app. That is slow, needs the internet, and leaves copies of things
that are often sensitive — tokens, notes, personal photos — on other people's
servers. Meanwhile both devices are usually sitting on the same Wi-Fi.

The user wants short, explicit local paths in both directions: copy or share text
or an image on Android and paste on the Mac, or copy text or an image on the Mac
and pull it straight onto Android.

## Solution

Two locally installed apps with no cloud, no accounts, no Apple Developer ID and
no Google Play Store account required.

The Mac runs a menu bar app that advertises itself on the local network with
Bonjour (plus a UDP broadcast fallback on port 42424). The phone pairs with it
once by scanning a QR code shown on the Mac.

- **Android → Mac**: highlight text anywhere and tap **Copy to Mac** in Android's
  floating text-selection toolbar (`ACTION_PROCESS_TEXT`), share text or an image
  via Android's share sheet (`ACTION_SEND`), or send the current Android clipboard
  (text or copied image) via the Connected screen, widget, or Quick Settings tile.
  Every exported path shows a quick preview and sends only on an explicit tap.
- **Mac → Android**: copy text or an image on the Mac (or pick an item in Tray's
  notch/clipboard panel), then tap **Get from Mac** in the Android app, widget, or
  Quick Settings tile. Android opens one short-lived authenticated TCP connection
  with a `pull` request, receives the latest non-sensitive Mac item (images arrive
  as orientation-corrected, EXIF-stripped PNG), copies it to Android's clipboard,
  and lets the user save images to Photos or share them. Because Android pulls on
  demand, no background server or persistent notification is needed on the phone.

The wire contract is a fixed, versioned protocol shared by both apps: AES-256-GCM
with per-connection keys derived from a pre-shared pairing key via HMAC-SHA256. A
fresh server nonce makes recorded requests useless. Discovery data is untrusted;
only the pairing key authenticates.

## User Stories

1. As the phone user, I want to share text or an image from any app's share sheet,
   so that I can move it without opening a second app first.
2. As the phone user, I want a preview and an explicit Send button, so a stray tap
   in the share sheet can never transmit something I did not choose.
3. As the phone user, I want the Mac to appear automatically on my local network, so
   that I never type an IP address or port.
4. As the phone user, I want to pair once by scanning a QR code, so that I do not
   have to type a 32-byte key.
5. As the phone user, I want pairing to survive app restarts, so that I pair once,
   not every day.
6. As the phone user, I want the Home screen to tell me whether I am paired, so I
   know if sending can work.
7. As the phone user, I want a clear "not paired" state with a path to pair, so I
   am never left guessing why Send failed.
8. As the phone user, I want my phone's name to be sent only as a display label, so
   the Mac can recognise me without exposing anything else.
9. As the Mac user, I want to start a pairing offer from the menu bar, so pairing is
   under my control.
10. As the Mac user, I want the pairing QR to expire after 120 seconds, so a code
    left on screen does not stay valid.
11. As the Mac user, I want a pairing QR to work once, so a photo of my screen cannot
    enrol a second phone.
12. As the Mac user, I want a new pairing to replace the old one, so a lost or
    replaced phone does not lock me out.
13. As the Mac user, I want Unpair to delete the key, so a phone I no longer trust
    is rejected immediately.
14. As the Mac user, I want my Mac to advertise a neutral name, so neighbours cannot
    learn my name or device name from discovery.
15. As the Mac user, I want the advertised name to reflect the pairing state, so I
    can tell at a glance whether Tray is ready.
16. As the Mac user, I want the app to live in the menu bar with no Dock icon, so it
    behaves like a background utility.
17. As the Mac user, I want text that arrives to be exactly what I paste, including
    emoji and links, so nothing is mangled in transit.
18. As the Mac user, I want a screenshot or camera photo to paste correctly into
    Preview and a chat app, so the common cases just work.
19. As the Mac user, I want image orientation applied and metadata such as location
    stripped, so the pasted image looks right and carries no hidden data.
20. As the Mac user, I want the clipboard written only after authentication and
    validation succeed, so a failed or forged send cannot replace what I was about
    to paste.
21. As the Mac user, I want what Tray copies to stay on this Mac, so Universal
    Clipboard does not forward my passwords to my other devices.
22. As the Mac user, I want received content never opened, executed or auto-followed,
    so a malicious item cannot trigger anything beyond a paste.
23. As the Mac user, I want malformed, oversized, truncated or slow input to be cut
    off without a crash, so the app stays available.
24. As the Mac user, I want failed authentication to produce no response at all, so
    an attacker learns nothing from probing.
25. As the Mac user, I want at most four simultaneous connections, so a flood cannot
    exhaust the machine.
26. As the phone user, I want success reported only after the Mac's authenticated
    `ok`, so I never believe something was copied when it was not.
27. As the phone user, I want each failure named in plain language — not paired, Mac
    not found, permission denied, too large, unsupported type, timeout, rejected —
    so I know what to do next.
28. As the phone user, I want a "rejected" result to suggest pairing again, so a
    deleted key is recoverable without reading docs.
29. As the phone user, I want no offline queue, so a failed send is something I
    retry deliberately, not a surprise later transmission.
30. As the phone user, I want unsupported image types rejected before sending, so I
    do not wait for a transfer that cannot work.
31. As the phone user, I want oversized items rejected with a clear limit, so the
    app does not stall or exhaust memory.
32. As the user, I want my pairing key stored in the Mac Keychain and as a
    non-exportable key in Android Keystore, so malware cannot copy it off either
    device.
33. As the user, I want keys, QR contents and payloads kept out of logs, so support
    artifacts are safe to share.
34. As the user, I want no payload written to disk, so nothing sensitive is left
    behind.
35. As the user, I want discovery to stop when I leave the pairing or share screen,
    so the radio and battery are not wasted.
36. As the user, I want a small panel at the notch when an item arrives, showing only
    "Text from phone" or "Image from phone" and "Copied · ⌘V", so I get confirmation
    without the content appearing on screen.
37. As the user, I want the panel to avoid stealing focus, so it never interrupts
    what I am typing.
38. As the user, I want the panel to fall back to top-centre on Macs without a notch,
    so it is still visible.
39. As the user, I want Tray to work on my home Wi-Fi and on my phone's hotspot,
    so it does not depend on one network.
40. As the user, I want no account, cloud, analytics or internet relay, so the tool
    works offline and keeps my data local.
41. As the user, I want the app to be uninstallable like any local build, with no
    store review, so I can iterate on it myself.
42. As the user, I want to copy text or an image on my Mac and pull it onto my
    Android clipboard (and save images to Photos) over the same encrypted local
    connection, without running a background server on Android.
43. As the phone user, I want a **Copy to Mac** option directly in Android's
    floating text-selection toolbar (`ACTION_PROCESS_TEXT`), so I can highlight
    text in any app and send it to my Mac without leaving the app.

## Implementation Decisions

- **The protocol is the contract.** The handoff's Protocol v1 is copied into the
  repo under `protocol/` and treated as canonical. Any change is made there first
  and then implemented on both sides in the same change set.
- **Framing.** Unsigned 32-bit big-endian lengths; exact-byte reads on a TCP stream;
  all limits enforced before allocating memory. The 68-byte request prefix carries
  `ctLen` (plaintext plus 16-byte tag), not the plaintext length.
- **Crypto.** HMAC-SHA256 key derivation with the literal labels
  `tray/v1/c2s` and `tray/v1/s2c`; AES-256-GCM with a 12-byte IV and
  16-byte tag. Mac uses CryptoKit `AES.GCM.SealedBox` with the received ciphertext
  split from its tag. Android uses platform `javax.crypto`, with the pairing key
  imported into Android Keystore as a non-exportable HMAC-SHA256 key; derived keys
  exist only in memory and are never persisted.
- **Test vector as a shared artifact.** The vector from the handoff is stored in a
  machine-readable form and consumed by both test suites, so the two halves cannot
  drift apart.
- **One request per connection.** The Mac greets, the phone sends one encrypted
  request, the Mac replies once and closes. No connection reuse and no session
  state beyond the pairing key and the in-memory pairing offer.
- **Pairing offer lifecycle.** Key and pairing ID exist in memory only; the QR is
  generated locally with Core Image; the offer is one-shot and expires after 120
  seconds; closing the window discards it. The phone saves the key only after a
  valid encrypted `ok`.
- **Android pairing key storage.** The 32-byte key is imported into Android Keystore
  under an alias tied to the app. The phone stores the pairing ID alongside it (not
  secret). Unpair deletes the alias.
- **Mac key storage.** Keychain item with
  `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`. `macId` is generated once and is
  not secret; the instance name exposes only its first four hex characters.
- **Clipboard write.** After authentication, header validation and payload
  validation only. Use `prepareForNewContents(with: .currentHostOnly)` so Universal
  Clipboard does not propagate the item. Clear or write as one operation, never
  partially.
- **Image handling.** Accept only `image/png`, `image/jpeg`, `image/webp`,
  `image/heic`. On Android accept only `content://` URIs, reject `file://` and the
  app's own provider, and enforce stream size and pixel limits while reading. On
  macOS preflight dimensions with ImageIO before full decode, apply orientation,
  then re-encode as PNG with no metadata.
- **Discovery.** Bonjour service `_tray._tcp`, instance
  `Tray-<first 4 hex of macId>`, TXT `v=1` and `id=<macId base64url unpadded>`.
  The OS picks the port. Also answer UDP broadcast `TRAY-DISCOVER 1` on port
  42424 with `TRAY-HERE 1 <port> <macId>`, so networks that filter multicast
  between clients still work. Discovery results are untrusted. On Android stop
  discovery when leaving the screen, and use a `MulticastLock` on versions that
  need it.
- **Android UX.** Compose screens: Home, Pairing, Share, Result. Share activity is
  exported by necessity, so it must require an explicit Send tap and must never
  send on activity creation. Register `tray://` nowhere; the QR payload is
  accepted only from the in-app scanner.
- **Mac UX.** Menu bar app (`LSUIElement`), App Sandbox with incoming connections,
  `NSLocalNetworkUsageDescription` and `NSBonjourServices` in the app's property
  list. Arrival panel is a non-activating borderless `NSPanel`, positioned from
  `NSScreen.safeAreaInsets` and the auxiliary top areas with a top-centre fallback.
  It shows type and confirmation only, for about three seconds.
- **Errors.** The protocol error codes are `unsupported_type`, `invalid_payload` and
  `clipboard_failed`; transport and authentication failures are not error responses.
  The phone maps these plus local failures to the plain-language list in the user
  stories.
- **Dependencies.** Platform frameworks only, except AndroidX CameraX and ZXing
  core for on-device QR scanning without Google Play Services. No other
  third-party dependency without asking the user.
- **Signing and identity.** `dev.febry.tray` for both apps; Mac app built from
  source and signed locally with a self-signed Login Keychain certificate (falling
  back to ad-hoc) with App Sandbox entitlements so Keychain ACLs and Local Network
  permissions stay stable across rebuilds with no Apple Developer ID; Android built
  as a `debuggable=false` R8-minified release APK signed with a personal local
  keystore and installed via `adb install -r` with no Play Store account.
- **Milestone gate.** Crypto and framing ship together on both platforms before any
  discovery, pairing or UI work. A failing test vector stops the line.

## Testing Decisions

A good test here asserts **external behaviour at a seam**: bytes in, bytes out;
clipboard written or untouched; connection closed or replied; error surfaced or not.
Tests must not reach into private helpers, and security tests must assert the
observable outcome rather than the presence of a check.

Seams, from highest to lowest:

1. **Wire codec (both apps).** Encode a request/response from a value and decode it
   back, consuming the shared test vector byte for byte. This is the highest seam
   and the one both apps must satisfy identically.
2. **Connection handshake (Mac).** Feed a duplex byte stream through accept →
   derive → decrypt → validate and assert the resulting item or the close/reject
   behaviour. Covers wrong key, flipped bytes, replay, unknown pairing ID, oversized
   `ctLen`, truncation and slow senders without real sockets.
3. **Clipboard sink (Mac).** A narrow protocol around "write this item", with a fake
   used in tests so failures can assert the clipboard is unchanged and success can
   assert exactly one write.
4. **Share source (Android).** A reader seam over the content resolver that returns
   bytes plus MIME under limits, faked in tests for unsupported types, `file://` and
   oversized streams.
5. **Real-device end-to-end (manual, per milestone).** The only place discovery,
   Network.framework, Keystore, Keychain, pasteboard and the notch panel are proven.

Unit tests live with each app (`swift test`/XCTest on the Mac side, JVM unit tests on
the Android side); the vector is loaded from `protocol/` by both. Manual verification
is recorded per milestone and distinguishes "compiled" from "tested on real
hardware".

Required security tests, from the handoff: wrong key; flipped ciphertext byte;
flipped header byte; replayed request; unknown pairing ID; oversized `ctLen`;
truncated data; slow sender; expired and reused pairing QR; rejection after Unpair;
packet capture shows no readable content; logs contain no secrets or payloads; home
Wi-Fi and phone hotspot on real devices.

## Out of Scope

- Background clipboard watching or background TCP listener on Android.
- Sensors, fan, brightness or volume controls.
- Developer tools (JSON inspector, JWT tools, webhooks) — explicitly rejected.
- Cloud, accounts, analytics, internet relay, multiple phones per Mac.
- Forward secrecy, resistance to denial of service, traffic size and timing analysis.
- App Store / Play Store distribution, crash reporting, telemetry, localisation.
- Pairing more than one phone at a time, or more than one Mac per phone.

## Further Notes

- The original handoff vector was reproduced independently on 2026-12-10 (Node
  `crypto`/OpenSSL) before the rename. Renaming the app changed the KDF labels to
  `tray/v1/c2s` and `tray/v1/s2c`, so the vector was regenerated and round-trip
  verified; the canonical values are in `protocol/test-vector.json`. The `ctLen`
  detail above is the only place a naive implementation can go wrong.
- The repository folder stays `cp-android2mac`; only the product name and its
  identifiers changed.
- Toolchain confirmed on the target machine: macOS 27.2, Xcode 27.2, Swift 6.4.2,
  JDK 21, Android SDK platforms 36 and 37 with build-tools 37.0.0, Gradle 9.4.1
  available from the local cache.
- Open items to verify against current official docs during implementation, not
  assumptions: Android's local-network permission behaviour when targeting API 37;
  HEIC decode support through ImageIO; camera QR scanning on phones without
  Google Play Services; multicast behaviour on a phone hotspot.
- The notch panel is the last milestone by intent. Everything before it must work
  without visual confirmation on the Mac.
