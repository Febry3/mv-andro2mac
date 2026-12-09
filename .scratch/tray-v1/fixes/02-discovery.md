# Fix record: 02 The phone finds the Mac on the LAN

## Problem

Nothing advertised Tray on the local network, and the phone had no way to find a
Mac without an IP address or port.

## Fix

- `macId` is 16 random bytes, created once, stored in `UserDefaults`, and treated
  as public (`MacIdentity`). It survives restart and is unit-tested with a fresh
  defaults suite.
- The Mac advertises `_tray._tcp` with instance `Tray-<first 4 hex of macId>`,
  TXT `v=1` and `id=<macId base64url unpadded>`, on an OS-chosen port. The
  advertisement contains no user name, device name or other identifying text.
- Android uses `NsdManager` for `_tray._tcp.`, resolves candidates one at a time,
  matches the TXT `id`, and bounds the search at 10 seconds. It takes a
  `MulticastLock` only while discovering on API < 33, releases it on completion,
  and stops discovery on pause/navigation. `ACCESS_LOCAL_NETWORK` is requested at
  runtime on API 36+; denial becomes `FailureReason.PERMISSION_DENIED` with a
  readable explanation.
- Menu bar status shows paired state and advertising state, with Pair phone,
  Unpair (disabled when no key exists) and Quit.

## Evidence

- Mac advertisement observed with `dns-sd`:
  `Tray-26e5._tray._tcp.local.` with `v=1 id=JuXxAly_eVgG9mffBKXhWw` and an
  OS-assigned port. A direct TCP connection received exactly 36 bytes beginning
  `CLP1` followed by a fresh 32-byte server nonce.
- Android emulator (Pixel_10a, API 37, headless) with
  `ACCESS_LOCAL_NETWORK` granted launched and showed **"Found Tray-26e5"**
  automatically; this is the live Mac advertisement, not a fixture. A request
  with the permission denied produced the readable local-network failure state
  during the Android implementation run.
- `swift test` covers macId persistence and TXT encoding. `MacIdentityTests`
  proves a second load returns the identical 16 bytes.
- The Mac menu's Unpair item is bound to `state.paired`, so it is disabled while
  the Keychain has no pairing.

Not tested: a physical phone, a real hotspot, and a captured
advertise/disappear-on-quit trace. The emulator used the host network and found
the real Mac.

## Verification command

```sh
# Mac advertising
open mac/build/Tray.app
dns-sd -B _tray._tcp local.
dns-sd -L Tray-<id> _tray._tcp local.

# Android discovery (emulator)
adb shell pm grant dev.febry.tray android.permission.ACCESS_LOCAL_NETWORK
adb shell am start -n dev.febry.tray/.MainActivity
# Home screen shows Found Tray-<id>, or a bounded not-found state.
```

## Residual risks

- The `MulticastLock` cut-off is API < 33. Whether specific Android 13+ devices
  benefit from holding it is not hardware-verified.
- Discovery on a phone hotspot is untested; the Mac enables `includePeerToPeer`
  to give hotspot/AWDL paths a chance, but that is not proof.
- A physical phone may show different NSD timing; the 10-second bound and stop
  hooks are implemented and unit/emulator exercised.
