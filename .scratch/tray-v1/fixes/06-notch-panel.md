# Fix record: 06 Arrival panel at the notch

## Problem

There was no confirmation on the Mac when an item arrived, and no way to show one
without stealing focus or revealing content.

## Fix

- Added a borderless, non-activating `NSPanel` (`canBecomeKey` and
  `canBecomeMain` are false, `ignoresMouseEvents`, `.nonactivatingPanel`,
  `.statusBar` level, joins all spaces). It shows only
  "Text from phone" / "Image from phone" and "Copied · ⌘V" — never the content.
- It is shown with `orderFrontRegardless()` and hidden after about three seconds.
  Rapid arrivals cancel the previous hide work item, update the label and restart
  the timer, so panels do not stack.
- Placement is a pure function of `screen.frame`, `safeAreaInsets.top`,
  `auxiliaryTopLeftArea` and `auxiliaryTopRightArea`, with a top-centre fallback
  and edge clamping. The controller picks the screen under the mouse.

## Evidence

- `ArrivalPlacementTests` (4 tests) assert notch-centre placement, top-centre
  fallback, an offset external display staying on that display, and edge
  clamping on a narrow screen.
- The Mac is a MacBook Pro Mac17,2 with a built-in Liquid Retina XDR display, so
  the notched placement inputs are real.
- **WindowServer verification:** while a live text arrival was processed, a
  Tray-owned on-screen window of 250×66 at X=631, Y=38 (center X=756, the screen
  midX, just below the 33 px menu bar) appeared at layer 25. The frontmost
  application remained "Dia" before and during the arrival, and five seconds
  later no Tray window was on screen. This proves the panel appears, sits at the
  notch/top-centre, does not activate Tray, and disappears.
- A screenshot was not obtainable (`screencapture` reported "could not create
  image from display"; osascript lacked assistive access), so the label text and
  exact three-second timing were not read visually.

Not screen-verified: the exact label text, the exact three-second interval, and
external-display placement. Appearance, placement, non-activation and hiding are
window-server verified on this notched MacBook.

## Verification command

```sh
cd mac && swift test --filter ArrivalPlacementTests
./scripts/build-app.sh && open build/Tray.app
# Send a text/image from a paired client while typing in another app; the panel
# should appear at the notch and not move focus.
```

## Residual risks

- The exact label text and the difference between ~3.0 s and ~3.2 s were not
  visually measured; the hide-after-five-seconds and non-activation behaviours
  were observed.
- An external display with an offset origin was unit-tested but not exercised
  live.
- The panel uses `.statusBar` level and all-space behavior; a full-screen app
  with unusual window levels could still occlude it on some macOS versions.
