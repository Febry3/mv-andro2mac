# 07: Readable failure states

**What to build:** Every failure the user can hit is named in plain language on the
phone, with a sensible next step, and the Mac survives hostile or broken input
without crashing or touching the clipboard. This ticket completes the error
taxonomy and the connection limits; it does not re-implement transport.

**Blocked by:** 05 (needs the full send path and both item types).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/07-failure-states.md`.

- [ ] The phone surfaces: not paired, Mac not found, permission denied, too large,
      unsupported type, timeout, rejected — and "rejected" suggests pairing again.
- [ ] The protocol's `unsupported_type`, `invalid_payload` and `clipboard_failed`
      codes each map to a distinct readable message.
- [ ] Pairing failures — expired offer, reused offer, unknown pairing ID — are
      reported distinctly and never look like a successful pair.
- [ ] The Mac closes on malformed headers, unknown pairing IDs, oversized `ctLen`,
      truncated bodies and slow senders; it does not crash and does not write the
      clipboard.
- [ ] The Mac enforces a 10-second idle read timeout, a 60-second whole-connection
      timeout, and at most four concurrent connections.
- [ ] No error path logs keys, QR contents or payload data.
- [ ] Each state is demonstrable by forcing it, and the record lists how each was
      forced.
