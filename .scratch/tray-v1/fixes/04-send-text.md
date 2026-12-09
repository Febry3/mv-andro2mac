# Fix record: 04 Send text to the Mac clipboard

## Problem

There was no share-intent UI, no send path, and no clipboard write on the Mac.

## Fix

- Android registers `ACTION_SEND` + `text/plain` on the exported `ShareActivity`.
  Opening it reads and previews the text but never connects. Send is the only
  path to the network. Cancel finishes without sending, and there is no queue.
- Send performs one connection: greeting, derived c2s/s2c keys, fresh client
  nonce and IV, one authenticated request, one capped response. The response is
  read as its own 16-byte prefix plus ciphertext; the `respCtLen` check happens
  before allocation.
- Header and payload are validated exactly: header ≤ 4 KiB, text ≤ 1 MiB,
  `length` equals the payload, MIME is `text/plain`.
- The Mac writes the clipboard only after authentication and validation, uses
  `prepareForNewContents(with: .currentHostOnly)`, and writes the UTF-8 string
  exactly. It also sets no other content types for text.
- The phone reports success only after decrypting `{"status":"ok"}`. Any other
  outcome becomes a failed Result state with no automatic retry.
- A wrong key or any tampered byte makes the Mac close with no response; the
  clipboard is untouched.

## Evidence

- **Live cross-platform:** an opt-in JVM test ran the real Android
  `TrayTransport`/`TraySession` against the running Mac app. It got
  `SendResult.Ok`, and `pbpaste` returned exactly
  `Android Tray client E2E 👋`.
- **Mac live app:** a separate Node client used the same handshake and sent
  `E2E clipboard test 👋 https://example.com/a?b=c`; the Mac returned
  `{"status":"ok"}` and `pbpaste` was byte-identical.
- `swift test`: real-TCP text delivery, exact one-read framing, wrong key /
  flipped ciphertext / flipped header / replay all close with no response and an
  untouched fake clipboard; length mismatch and clipboard failure produce the
  correct error codes.
- Android JVM tests: vector request/response bytes, duplex-pipe text exchange,
  authenticated `ok`, authenticated error mapping, silent close → rejected,
  missing greeting → Mac not found, oversized response rejected before
  allocation.
- Emulator: sharing text showed the preview and Send; tapping Send while unpaired
  produced "Not paired" with no network permission prompt and no send on open.

Not tested: a physical phone sending through the real share sheet, and the
phone's autofill/paste into another Android app (out of scope).

## Verification command

```sh
cd mac && swift test
cd android && ./gradlew testDebugUnitTest

# Live Mac app: start the app, provision its Keychain pairing item, then run the
# opt-in test with TRAY_E2E_HOST/PORT/KEY_HEX/PID_HEX set.
# Inspect with: pbpaste
```

## Residual risks

- The Android send is cancelled if the activity pauses (including rotation); the
  user sees a timeout and must retry. No background send is intentional.
- `ShareController.send()` reads the pairing state, including a Keystore lookup,
  on the main thread before starting the IO send. It is a small operation but
  could jank on a slow device.
- Exact text is proven on this Mac and in the JVM transport; a physical phone's
  share-sheet extras were not available to test.
