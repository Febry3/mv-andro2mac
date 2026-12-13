# Fix record: 09 Living notch and clipboard gallery

## Problem

The Mac app only showed a transient "copied" panel after an item arrived. There
was no persistent notch extension, no way to browse previous clipboard items,
and no separate pairing surface in the notch.

## Fix

- Added `RecentItemsStore` in TrayCore: newest-first, 20-item count cap, 64 MiB
  payload cap, in-memory only. Text previews are collapsed to one line and
  clamped to 120 characters; images store a thumbnail and the normalized PNG for
  dragging.
- Added `ImageTranscoder.thumbnailPNG(from:mime:maxPixelSize:)`, sharing the
  existing validation, orientation and metadata-stripping path.
- Split `PasteboardSink` into `prepare` and `writePrepared`, then added
  `TrayClipboardSink`. The same normalized item is written to the pasteboard and
  handed to the gallery, so images are transcoded once.
- Added `NotchPlacement` in TrayCore: centers the extension below the menu bar
  with a configurable top inset and edge clamping.
- Replaced the transient arrival panel with `NotchPanelController`: a
  borderless, non-activating `NSPanel` one level above the menu bar
  (`mainMenu + 3`). The window is a fixed 360×392 transparent panel, but only
  the notch/panel shape is hit-testable, so at rest the hover target is the
  notch strip and the rest of the window is click-through. SwiftUI `.onHover`
  in the panel detects the pointer, so there is no mouse polling: a 0.3 s intent
  delay opens the panel, and leaving closes it after a 0.22 s grace. The window
  size never changes during the transition; the notch frame is animated with
  springs (0.4/0.82 opening, 0.2/1.0 closing), and the labels fade out in 0.06 s
  before the shape retracts, so text is never seen being clipped while it
  closes. The motion stays on the display's refresh rate, and content is clipped
  to the moving frame so it cannot leak over the menu bar.
- Added `NotchPanelView`: pure-black wrap bar with status in the left/right
  wings, a center spacer for the physical notch, Clipboard/System/Pairing tabs,
  a 20-item scrolling gallery, a CPU/memory/network/disk/battery System page, QR
  page, Clear/Unpair, and `.onDrag` providers for text and PNG rows. The expanded
  body begins below the menu bar, so content never sits under the camera.
- Pairing now has its own notch page. Selecting the Pairing tab reuses a live
  offer or creates one, pins the panel open, and shows the QR with countdown and
  Cancel. The existing Pair window remains as a fallback.
- `AppState` now owns the gallery/model/panel. Keychain loading moved off the
  main thread so the panel appears immediately; the shared state is created by
  `AppDelegate` because `MenuBarExtra` content is lazy.

## Evidence

- `swift test`: **69 tests, 0 failures**. New coverage: `RecentItemsTests`
  (capacity, newest-first, preview clamp, byte cap, clear) and
  `NotchPlacementTests` (below menu bar, top anchoring, flat inset, narrow-screen
  clamp). `ImageTranscoderTests` now also checks thumbnail size and metadata.
- `swift build` and `./scripts/build-app.sh` succeed; the app is ad-hoc signed
  with the existing sandbox/network entitlements.
- **Window server:** the only Tray window is a fixed clear 360×392 panel; only
  the notch-shaped content is hit-testable, so nothing blocks the menu bar or the
  content below it. Hovering the notch opens the panel, and moving away returns
  to the notch-sized content. The hover is window-driven, with no timer or
  global mouse poll.
- **Live authenticated text:** a real protocol client sent
  `Notch gallery test 👋 https://example.com`; the clipboard contained the exact
  text, the panel expanded, and the gallery showed 1 of 12. This was captured on
  the previous below-menu-bar layout; the gallery store/model is unchanged.
- **Live authenticated image:** a 64×40 PNG was accepted and appeared as a
  "Screenshot" row with its thumbnail (2 of 12), also on the previous layout.
- The keychain pairing labelled “Panel Test Phone” loaded asynchronously and the
  panel showed **Paired** without blocking launch.
- The collapsed and expanded panel states were captured with
  `screencapture -l`/`screencapture -R` for visual review.
- Re-signing the ad-hoc app can trigger a macOS Keychain password prompt for an
  existing test pairing. The keychain load is off the main thread so the wrap
  panel still appears; the user must choose **Always Allow** or **Allow** once.

## Verification command

```sh
cd mac
swift test
./scripts/build-app.sh
open build/Tray.app

# Window bounds
# (see .scratch/tray-v1/fixes/09-living-notch.md evidence)
```

## Residual risks

- **Tab clicks and drag-out were not manually automated.** The host has no
  accessibility permission, so synthetic `CGEvent` clicks are blocked. SwiftUI
  buttons and `.onDrag` compile and the rows contain the providers, but a manual
  click/drag into another app is still required.
- The pairing page QR was not visually captured; it uses the same local
  `QRCode` helper as the existing Pair window.
- The extension targets the notched built-in display. Multi-display
  repositioning and screen hot-plug behavior were not exercised.
- Hiding the scrollbar is intentional on the native side; the web prototype has
  a custom 2px thumb.
- Native icons still use SF Symbols. Hugeicons adoption on Swift/Compose remains
  pending.
- The gallery stores prepared PNGs up to a 64 MiB total cap; a single oversized
  image is kept rather than dropping the newest arrival.
