# Fix record: 05 Send images safely

## Problem

There was no image share path, no image limits, and no safe image handling on the
Mac. A raw image could carry location metadata or be decompression-sized.

## Fix

- `image/*` shares open the ShareActivity with a downsampled preview. The
  original bytes are sent unchanged.
- Only `image/png`, `image/jpeg`, `image/webp` and `image/heic` are accepted;
  anything else is rejected before connecting with `unsupported_type`.
- Only `content://` URIs are read. `file://`, `https://`, empty/malformed URIs,
  and the app's own provider authorities are rejected.
- The 20 MiB stream limit is enforced while reading, and the 50-megapixel limit
  is enforced from `inJustDecodeBounds` before the full read. The reader holds
  bytes in memory only; nothing is written to disk.
- On the Mac, ImageIO preflights pixel dimensions before a full decode, refuses
  over-limit images, applies EXIF orientation with
  `kCGImageSourceCreateThumbnailWithTransform`, and re-encodes PNG with no
  metadata properties.
- The clipboard is written only after the image is fully validated and encoded.
  Failure leaves it untouched. The live sink writes a `public.png` plus a
  TIFF representation derived from the clean PNG.

## Evidence

- Mac unit tests create a 2×1 JPEG with orientation 6 and a GPS dictionary. The
  transcoder output is a 1×2 PNG (orientation applied) with GPS/orientation
  absent; a generated HEIC also transcodes to a readable PNG. A real WebP and a
  real HEIC file were also transcoded successfully through ImageIO on this Mac
  (ImageIO lists `org.webmproject.webp` and `public.heic` as source types).
  Unsupported MIME and garbage bytes are rejected.
- **Live Mac app:** a Node client sent the same 4×2, orientation-6 JPEG with GPS.
  The Mac returned `ok`; reading `public.png` from the pasteboard showed a 2×4
  image with `GPS = nil` and `ORIENTATION = nil`.
- Android JVM `ShareReaderTest` covers exact bytes, MIME selection, wildcard with
  no provider type (rejected), unsupported MIME before stream open, `file://` and
  non-content URIs, own provider (case-insensitive), 50 MP boundary, 20 MiB
  boundary, and IO/permission failures.
- Emulator: sharing a `file://` image was rejected with "Can't read that item"
  and no connection attempt.
- No payload is written to disk by either app; the Mac transcodes in memory and
  writes only the pasteboard.

Not tested on a physical phone: a real `content://` gallery/camera URI, HEIC
decode through the phone and ImageIO, and pasting into Preview and a chat app.
On the emulator, the shell could not grant a MediaStore URI read grant, so the
`content://` path is covered by the fake `ContentAccess` seam rather than a real
provider.

## Verification command

```sh
cd mac && swift test
cd android && ./gradlew testDebugUnitTest

# Live Mac image check: start the app with a known Keychain pairing, send an
# orientation/GPS JPEG through the handshake, then:
#   pbpaste -Prefer png > /tmp/clip.png   # or read public.png via NSPasteboard
# The PNG must have transformed dimensions and no GPS/orientation metadata.
```

## Residual risks

- A physical phone's provider may report `image/*` while also returning null from
  `getType`; that case is rejected as unsupported rather than sniffed from magic
  bytes. Providers that report a concrete MIME work.
- HEIC support depends on the device decoder and ImageIO; ImageIO HEIC/WebP
  decoding was verified on this Mac, but a phone-produced HEIC was not tested.
- `ImagePreview` may fail to render a preview for a valid but unsupported decoder
  format; the original bytes are still sent and the UI says so.
