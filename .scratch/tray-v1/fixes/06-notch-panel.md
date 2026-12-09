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
  the notched placement inputs are real; the panel code is compiled into the
  signed app.
- The live text and image receives in records 04/05 exercised the
  `ArrivalNotifyingSink` that calls the panel controller. A visual screenshot was
  not obtainable: `screencapture` reported "could not create image from display"
  and osascript was not allowed assistive access on this machine.

Not tested visually: actual panel appearance, three-second disappearance, focus
stays in another app, and external-display placement. Those are the residual
risks for this ticket. The placement math and the non-activating window
configuration are compiled and unit-tested, not screen-verified.

## Verification command

```sh
cd mac && swift test --filter ArrivalPlacementTests
./scripts/build-app.sh && open build/Tray.app
# Send a text/image from a paired client while typing in another app; the panel
# should appear at the notch and not move focus.
```

## Residual risks

- No visual/focus verification was possible in this environment.
- The panel uses `.statusBar` level and all-space behavior; a full-screen app
  with unusual window levels could still occlude it on some macOS versions.
- Rapid-arrival replacement is code-reviewed but not UI-automated.
