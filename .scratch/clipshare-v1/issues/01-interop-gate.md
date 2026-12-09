# 01: Interop gate — project skeletons and the wire contract

**What to build:** A developer can clone the repo, build the Mac menu bar app and
the Android app, and run two unit-test suites that produce identical bytes from one
shared test vector. The wire contract is complete: framing, key derivation,
request/response sealing and opening, header validation and every limit. No
discovery, pairing or clipboard yet.

**Blocked by:** None (can start immediately).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/01-interop-gate.md` covering the problem, fix,
evidence, exact verification command, and residual risks.

- [ ] Repository has `mac/`, `android/` and `protocol/`; the spec and a
      machine-readable test vector live in `protocol/`.
- [ ] Mac app builds for macOS 14+, launches as a menu bar app with no Dock icon,
      and declares App Sandbox with incoming connections plus its local-network and
      Bonjour usage keys.
- [ ] Android app builds with package `dev.febry.clipshare`, `minSdk` 29,
      `compileSdk`/`targetSdk` 37, `allowBackup="false"`, `INTERNET` only, and opens.
- [ ] Both test suites reproduce every vector value: `c2sKey`, `s2cKey`, the
      68-byte request prefix, the request ciphertext and tag, and the response
      ciphertext and tag.
- [ ] The codec round-trips a valid text request and a valid image request, and
      rejects a header over 4 KiB, a `length` that disagrees with the payload, an
      unknown type, and an oversized `ctLen` before allocating memory.
- [ ] A flipped ciphertext byte, a flipped header byte and a wrong key are rejected;
      there is no code path that sends plaintext.
- [ ] Stream reads consume exact byte counts and do not depend on packet boundaries.
- [ ] Build and test commands are documented, and the record states what was only
      compiled versus what ran.
