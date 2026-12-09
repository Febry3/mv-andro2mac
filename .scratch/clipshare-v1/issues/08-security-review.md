# 08: Security and robustness review

**What to build:** An independent pass over the finished v1 against the handoff's
security rules and required test list. Findings are fixed or explicitly accepted
with a rationale, and the evidence — packet capture, logs, failure tests, real
devices — is written down.

**Blocked by:** 06, 07 (the full feature surface and the error paths must exist).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/08-security-review.md`.

- [ ] Wrong key, flipped ciphertext byte, flipped header byte, replay, unknown
      pairing ID, oversized `ctLen`, truncated input and slow sender are all
      rejected, with the clipboard unchanged.
- [ ] Expired and reused pairing QR codes are rejected; after Unpair the old phone
      is rejected.
- [ ] A packet capture of a real transfer shows no readable text or image data.
- [ ] Logs from both apps are audited and contain no keys, QR contents or payloads.
- [ ] Keychain accessibility, Keystore non-exportability, sandbox entitlements,
      `currentHostOnly` pasteboard writing, image metadata stripping and the
      exported share activity's explicit-Send requirement are verified.
- [ ] Real-device runs on home Wi-Fi and on a phone hotspot are recorded, and the
      report separates compiled code from hardware-tested behaviour.
- [ ] Every finding is fixed or accepted with a written reason; no silent deferrals.
