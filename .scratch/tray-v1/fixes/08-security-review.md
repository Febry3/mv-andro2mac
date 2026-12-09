# Fix record: 08 Security and robustness review

## Problem

The v1 surface needed an independent pass against the handoff's security rules:
reject every forgery and malformed input without touching the clipboard, keep
secrets out of logs and packet payloads, and verify the platform storage and
sandbox properties. Findings had to be fixed or explicitly accepted.

## Security test matrix

| Check | Result | Evidence |
| --- | --- | --- |
| Wrong key | Pass | Mac real-TCP + fake-channel tests: close, no response, clipboard untouched |
| Flipped ciphertext byte | Pass | `CryptoRejectionTests`, `ConnectionHandlerTests` |
| Flipped header byte | Pass | `CryptoRejectionTests`, `ConnectionHandlerTests` |
| Replay against fresh nonce | Pass | AAD includes the fresh server nonce; real-TCP handler test |
| Unknown pairing ID | Pass | Close after prefix; body not read; no response |
| Oversized `ctLen` | Pass | Rejected before allocating/reading the body (max 20,975,636) |
| Truncated body | Pass | Exact reads throw; no response, no write |
| Slow sender | Pass | 10 s idle timeout test; 60 s whole-connection deadline |
| Fifth concurrent connection | Pass | `ServerLimitTests` holds four and proves the fifth is refused |
| Expired / reused pairing QR | Pass | Authenticated `pairing_expired` / `pairing_reused`; no success state |
| After Unpair, old phone | Pass | Mac deletes Keychain item; old PID is unknown → silent close |
| Packet capture shows no content | Pass (wire capture) | Full duplex bytes captured at a local proxy: secret marker, `JFIF` and `GPS` absent |
| Logs contain no keys/QR/payload | Pass | Only fixed reason codes are logged; `log show` for Tray had no matching entries |
| Keychain `WhenUnlockedThisDeviceOnly` | Pass | Keychain round-trip test queries with that accessibility + non-synchronizing |
| Keystore non-exportable HMAC import | Compiled, not hardware-tested | `KeyProtection(PURPOSE_SIGN, SHA256)` + `SecretKeyEntry`; JVM tests use a fake |
| Sandbox + incoming connections + Bonjour keys | Pass | `codesign --display --entitlements -` shows app-sandbox, network.server/client; Info.plist has `NSBonjourServices` |
| `currentHostOnly` pasteboard write | Pass (code + observed types) | Sink calls `prepareForNewContents(.currentHostOnly)`; pasteboard exposed only local `public.png` / `public.tiff` |
| Image metadata stripping | Pass | Live image: orientation applied (4×2 → 2×4), GPS and orientation absent |
| Exported share activity requires explicit Send | Pass | Manifest exports `ShareActivity` for `SEND`; emulator preview did not send; Send was a separate tap |
| Home Wi-Fi and phone hotspot | Not tested on hardware | Emulator used the host network; no physical phone/hotspot |

## Findings and disposition

1. **Fixed — Mac `Data.slice` used a rebased index twice**, so any slice with a
   non-zero start trapped or returned the wrong range. Found by the first vector
   tests; fixed by rebasing to `self.startIndex` and returning a fresh `Data`.
   Regression covered by the full codec suite.
2. **Fixed — real deadlock in `NWConnectionChannel`.** The connection callbacks
   and the blocking handler initially shared one serial queue, so the greeting
   could be written but request reads would never complete. Found by the
   real-TCP tests; fixed by running callbacks on a dedicated queue. This was a
   genuine app-level defect, not only a test defect.
3. **Fixed — Android response plaintext cap was 256 bytes**, stricter than the
   protocol's 4096-byte ciphertext cap. Aligned to 4080 plaintext bytes so any
   protocol-valid response is accepted.
4. **Accepted — unknown pairing ID is indistinguishable from a wrong key.** The
   protocol requires silence on authentication failure. The phone reports
   "rejected — pair again"; no key or ID is revealed.
5. **Accepted — the Mac retains an expired offer key in memory until the pairing
   window closes** so it can return an authenticated `pairing_expired`. It is
   never persisted, never logged, and is cleared on window close/quit.
6. **Accepted — Android reads the Keystore key while checking `send()` on the
   main thread.** The operation is small, but it could jank on a slow device.
   Moving the check fully to IO is a future polish item; correctness and
   non-exportability are unaffected.
7. **Accepted — a pairing/send that is already inside a blocking socket call can
   finish after the activity pauses.** The activity ignores the result; there is
   no background send/queue. The Mac may briefly hold a new key while the phone
   discarded it; the next pairing replaces it.
8. **Accepted — no physical phone or hotspot run.** The Android app was installed
   and exercised on an API 37 emulator; the Mac app ran as a real signed bundle
   and received both item types. The notch panel was verified through the window
   server (size/position/non-activation/hide) but not visually as a screenshot.

## Evidence details

- **Wire capture (not pcap):** a local TCP proxy recorded both directions while
  the live Mac app processed a text and an image. The text contained
  `SECRET-MARKER-7f3a9c`; the image was JPEG with GPS. The captured bytes contain
  `CLP1`, the non-secret pairing ID and random nonces, but `grep` found zero
  occurrences of the marker, `JFIF` or `GPS`. This was done at a proxy because
  `tcpdump` would require root in this environment.
- **Log audit:** `log show --last 10m --predicate 'process == "Tray"'` returned
  no entries; app logging is limited to `closed:<reason>` and
  `failure:<reason_code>`. The marker, key hex, pairing ID and `JFIF` were absent.
- **Cross-platform:** the opt-in `RealMacE2ETest` ran the Android transport
  against the live Mac and received `ok`; `pbpaste` matched the sent text.
- **Emulator:** `Found Tray-26e5`; unpaired Send → "Not paired"; `file://` image
  → "Can't read that item"; scanner opened and cancelled without a crash.

## Verification command

```sh
cd mac && swift test && ./scripts/build-app.sh
codesign --display --entitlements - mac/build/Tray.app

cd android && ./gradlew clean testDebugUnitTest assembleDebug
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head
aapt2 dump xmltree app/build/outputs/apk/debug/app-debug.apk --file AndroidManifest.xml \
  | grep -E "allowBackup|exported|mimeType|BROWSABLE|scheme"

# Opt-in live Android-client → Mac check:
# TRAY_E2E_HOST=<mdns-host> TRAY_E2E_PORT=<port> \
# TRAY_E2E_KEY_HEX=<32-byte hex> TRAY_E2E_PID_HEX=<16-byte hex> \
# ./gradlew testDebugUnitTest --tests dev.febry.tray.e2e.RealMacE2ETest
```

## Residual risks

- No physical Android phone was available, so Keystore import, real QR scan,
  real gallery/camera URI, unpair from the phone, hotspot and battery/radio
  behaviour remain hardware-unproven.
- The packet check is a full-stream proxy capture, not a privileged pcap; it
  proves the application bytes are ciphertext, not that a specific interface
  capture would look different.
- Android 13+ NSD behaviour and the `MulticastLock` cut-off are not tested across
  OEMs.
- The notch panel was verified through the window server for existence,
  placement, non-activation and hiding; its label text was not visually read
  because screen capture/assistive access was unavailable.
- Traffic-size/timing analysis, DoS resistance and forward secrecy remain out of
  scope per the spec.
