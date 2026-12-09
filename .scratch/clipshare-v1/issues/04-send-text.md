# 04: Send text to the Mac clipboard

**What to build:** Sharing a link or any `text/plain` item from Android opens a
preview; a single Send tap delivers it over the paired connection and the Mac puts
the exact text on the clipboard. The phone reports success only after an
authenticated `ok`. Cancel sends nothing and nothing is queued.

**Blocked by:** 03 (a stored pairing key and a working handshake).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/04-send-text.md`.

- [ ] `ACTION_SEND` with `text/plain` is accepted and opens the Share screen with a
      preview; opening the screen never sends anything.
- [ ] Send performs one connection: the Mac's 36-byte greeting, derived c2s/s2c
      keys, a fresh client nonce and IV, one authenticated request, one capped
      response.
- [ ] Header and payload validate: header ≤ 4 KiB, text ≤ 1 MiB, `length` equals
      the payload, only `text/plain`.
- [ ] The Mac writes the clipboard only after authentication and validation, uses
      `prepareForNewContents(with: .currentHostOnly)`, and preserves UTF-8 exactly,
      including emoji and long links.
- [ ] The phone shows success only after decrypting `{"status":"ok"}`; any other
      outcome leaves the Result screen in a failed state with no automatic retry.
- [ ] A wrong key or tampered request makes the Mac close without a response and
      leaves the clipboard unchanged.
- [ ] Demonstrated on real hardware: share a URL and an emoji sentence, then paste
      with ⌘V and get byte-identical text.
