# 06: Arrival panel at the notch

**What to build:** When an item arrives, a small non-activating panel appears at
the notch for about three seconds, saying "Text from phone" or "Image from phone"
and "Copied · ⌘V". It never shows the content and never takes focus. On Macs or
displays without a notch it falls back to top-centre.

**Blocked by:** 05 (both item types must be able to arrive).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/06-notch-panel.md`.

- [ ] The panel appears for both a text and an image arrival and disappears after
      roughly three seconds.
- [ ] It is borderless and non-activating: typing in another app is not interrupted
      and focus does not move.
- [ ] It shows only the item type and the copy confirmation — never the text, the
      image, a preview, a filename or the sender's content.
- [ ] Placement derives from `NSScreen.safeAreaInsets` and the auxiliary top areas,
      with a top-centre fallback when there is no notch; external displays are
      handled without a panel at an impossible coordinate.
- [ ] Rapid arrivals replace or queue without leaving a stale or stacked panel.
- [ ] Demonstrated on the real notched MacBook, plus one non-notch display if
      available.
