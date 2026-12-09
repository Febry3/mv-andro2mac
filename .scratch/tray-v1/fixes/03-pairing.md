# Fix record: 03 Pair once with a QR code

## Problem

There was no pairing mechanism, no key storage, and no way for the phone to
authenticate to the Mac after a restart.

## Fix

- The Mac creates a 32-byte key and 16-byte pairing ID in memory, shows
  `tray://pair?v=1&mac=…&pid=…&k=…` (unpadded base64url), and renders it with
  Core Image. The offer expires after 120 seconds, is single-use, and is
  discarded when the pairing window closes.
- The phone accepts the URI only from its in-app scanner. No `tray://` deep link
  or `VIEW`/`BROWSABLE` filter is registered. The parser rejects wrong versions,
  wrong sizes, extra/duplicate keys, fragments, whitespace and malformed
  base64url.
- Pairing uses the normal v1 handshake with the QR key and pairing ID, after
  discovery has matched the QR `mac` to the service TXT `id`.
- The phone stores nothing until it has decrypted an authenticated `ok`. The Mac
  stores the key only after authenticating the request. The Mac API sends
  `pairing_expired` / `pairing_reused` only when it still holds the offer key, so
  those are authenticated responses; unknown IDs and wrong keys close silently.
- The Mac stores the key in Keychain with
  `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` and no synchronizing. Android
  imports the key into Android Keystore as a non-exportable HMAC-SHA256 key under
  `tray-pairing-v1`; only non-secret metadata goes to SharedPreferences. There
  is no plaintext-key fallback. Unpair deletes the Keystore alias and prefs.
- A second pairing overwrites the previous key on both sides; Unpair makes the
  old phone fail.

## Evidence

- `swift test` (57 tests) covers: pairing success over a real loopback TCP
  connection; offer expiry; single-use/reuse; unknown pairing ID; already-paired
  reuse; label over 128 bytes; Unpair making a stored phone silent; Keychain
  round-trip across a fresh store instance; and the this-device-only accessibility
  attribute matched by a `SecItemCopyMatching` query.
- Android JVM tests cover `PairingUri` acceptance/rejection and
  `PairingState.completePairing` storing only after `SendResult.Ok`, replacing a
  key, and deleting on Unpair. A real-socket JVM test in `RealMacE2ETest` (opt-in)
  ran the Android transport against the live Mac app and received an
  authenticated `ok`.
- Android emulator: the Google code scanner opened from the Scan button and
  backed out into a readable "Scanner didn't finish" state, with no crash. No
  real QR was scanned because the emulator has no usable camera path to the Mac's
  screen.
- No key material, QR contents or pairing payloads appear in app logs; only
  fixed reason codes are logged.

Not tested on real hardware: QR scan → successful pair, Keystore import on a
physical device, restart persistence on a phone, and Unpair rejection from a
physical phone. These are the main residual risks for this ticket.

## Verification command

```sh
cd mac && swift test
cd android && ./gradlew testDebugUnitTest

# Live cross-platform pairing-handshake check (Mac already holds the key):
#   the opt-in RealMacE2ETest uses TRAY_E2E_* variables; see record 08.
```

## Residual risks

- Android Keystore import of a supplied HMAC key is compiled and unit-faked but
  not exercised on a physical device. If a device rejects imported HMAC keys, the
  UI reports `keystore_failed` and pairing is not saved (no silent fallback), but
  pairing would be unusable there.
- The Mac retains an expired offer key in memory until the pairing window closes
  so it can return an authenticated `pairing_expired`. This is memory-only and
  window-scoped; closing the window or quitting clears it.
- An unknown pairing ID is intentionally indistinguishable from a wrong key (no
  response), so the phone reports "rejected / pair again" rather than a separate
  "unknown ID" state.
