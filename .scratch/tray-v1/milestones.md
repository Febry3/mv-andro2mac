# Tray v1 — milestone status

There is no Mac-only milestone plan in this repository. The ticket set
(`01`–`08`) is cross-platform: each ticket names both the Mac and Android work,
and the Android half is already implemented alongside the Mac half. This file is
a retrospective status map of the work that exists, not a replacement for the
original handoff.

| Milestone | Scope | Tickets | Status |
| --- | --- | --- | --- |
| M0 | Shared contract, project skeletons, build/test commands | 01 | Done |
| M1 | Wire codec, KDF, framing and limits on **both** platforms | 01 | Done |
| M2 | Mac receive path: Bonjour, pairing, Keychain, clipboard, images | 02–05 (Mac side) | Done |
| M3 | Android send path: NSD, QR pairing, Keystore, share sheet, images | 02–05 (Android side) | Done |
| M4 | Arrival panel, failure taxonomy, security/robustness review | 06–08 | Done |
| M5 | Real-device end-to-end validation | Spec testing seam 5 | **Open — blocked on a physical phone** |

## Evidence by milestone

- **M0/M1:** 58 Mac tests and 63 Android JVM tests reproduce the canonical
  vector; both apps build. See `.scratch/tray-v1/fixes/01-interop-gate.md`.
- **M2:** Mac advertises on Bonjour, advertises a neutral `Tray-<id>`, pairs over
  a real TCP handshake, writes text/images to the pasteboard, strips image
  metadata, and runs the notch panel. See records 02–06.
- **M3:** Android finds the live Mac on an emulator, opens the in-app scanner,
  imports the pairing key into Android Keystore, previews shares and sends only
  on an explicit Send tap. See records 02–05.
- **M4:** All documented failure states, timeouts, four-connection cap and the
  security matrix are covered; wire capture and log audit were run. See records
  07–08.

## M5 — what is actually left

The only unimplemented milestone is the manual real-device pass the spec calls
"the only place discovery, Network.framework, Keystore, Keychain, pasteboard and
the notch panel are proven".

Required hardware:

- A physical Android phone with USB debugging, on the same Wi-Fi as the Mac.
- The Mac app running and allowed in Local Network settings.

Scenarios to run:

1. Pair by scanning the Mac QR; restart both apps and confirm still paired.
2. Share a URL and an emoji sentence; paste on the Mac and compare exactly.
3. Share a screenshot and a camera photo; paste into Preview and a chat app;
   confirm orientation and absence of location metadata.
4. Unpair on the Mac; confirm the phone's next send is rejected and suggests
   pairing again.
5. Pair again; confirm the old phone/key is replaced.
6. Run the text send on a phone hotspot as well as home Wi-Fi.
7. Observe the notch panel: text and image, ~3 seconds, no focus change, no
   content shown.
8. Collect `adb logcat` and the Mac unified log; confirm no keys, QR contents,
   nonces or payloads.

No phone is attached to this machine (`adb devices` is empty), so M5 cannot be
executed yet. The fix records already mark every hardware-only item as a residual
risk rather than a claimed pass.

## Post-v1 extension

The native macOS living notch, tabbed Clipboard/Pairing pages and 12-item
clipboard gallery are implemented after v1. See
`.scratch/tray-v1/fixes/09-living-notch.md`. M5 (real Android hardware) remains
open.

## If your handoff has a different milestone list

If the original ClipShare/Tray handoff defines M0/M1 as Mac-only and later
milestones as Android work, that document is not in this repository. Share it and
I will map the existing implementation onto it, fill the gaps and continue from
the next open milestone.
