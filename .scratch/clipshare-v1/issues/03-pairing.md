# 03: Pair once with a QR code

**What to build:** The user chooses Pair phone on the Mac, scans the QR with the
phone's in-app scanner, and both sides end up holding the same pairing key. The
pairing survives restarts on both sides. The offer expires, works once, and is
discarded when the window closes. A new pairing replaces the old one, and Unpair
makes the old phone fail.

**Blocked by:** 02 (the phone must find the correct service instance).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/03-pairing.md`.

- [ ] The Mac creates a 32-byte key and 16-byte pairing ID in memory only and shows
      `clipshare://pair?v=1&mac=…&pid=…&k=…` with binary values in unpadded
      base64url.
- [ ] The QR expires after 120 seconds, is single-use, and is discarded when the
      pairing window closes.
- [ ] Android accepts the QR only from its in-app scanner and registers no
      `clipshare://` deep link.
- [ ] The phone sends the `pair` message using the v1 handshake to the service whose
      `id` matches the QR's `mac`, and imports the key into Android Keystore as a
      non-exportable HMAC-SHA256 key.
- [ ] The phone stores nothing until it has decrypted a valid `ok`; the Mac stores
      the key only after successful authentication.
- [ ] The Mac stores the key in Keychain with
      `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`; both keys survive an app
      restart.
- [ ] Expired, reused and unknown pairing IDs are rejected, with no response on
      authentication failure.
- [ ] A second pairing replaces the previous key on both sides; Unpair deletes the
      Mac key, and the old phone is rejected afterwards.
- [ ] No key material, QR contents or pairing payloads appear in logs.
- [ ] Demonstrated on real hardware: pair, restart both apps, still paired; unpair,
      old phone rejected.
