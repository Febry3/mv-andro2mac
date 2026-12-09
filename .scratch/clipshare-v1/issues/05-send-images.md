# 05: Send images safely

**What to build:** Sharing a screenshot or camera photo opens the Share screen and
delivers the image, which pastes correctly into Preview and a chat app. Only the
four allowed image types are accepted; the phone rejects anything else before
sending. The Mac validates dimensions, applies orientation, strips metadata, and
writes a clean PNG.

**Blocked by:** 04 (reuses the share flow, result screen and transport path).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/05-send-images.md`.

- [ ] `image/*` share intents open the Share screen with an image preview.
- [ ] Only `image/png`, `image/jpeg`, `image/webp` and `image/heic` are sent; other
      types are rejected before any connection with a clear unsupported-type error.
- [ ] Only `content://` URIs are read; `file://` and the app's own provider are
      rejected.
- [ ] The 20 MiB payload and 50-megapixel limits are enforced while reading, before
      large allocation, with a clear too-large error.
- [ ] The Mac preflights dimensions with ImageIO before full decode, refuses
      over-limit images, applies orientation, and re-encodes to PNG with no
      metadata such as location.
- [ ] The clipboard is written only after the image is fully validated and encoded;
      failure leaves it unchanged.
- [ ] No payload touches disk, and any temporary data is removed immediately.
- [ ] Demonstrated on real hardware: a screenshot and a camera photo both paste
      correctly into Preview and a chat app, and the pasted file has no location
      metadata.
