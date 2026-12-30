# Tray Protocol v1

This document is the wire contract shared by the macOS app and the Android app.
It is normative. The machine-readable vector in `test-vector.json` is the
executable form of the parts of it that can be fixed: key derivation, the request
prefix, request sealing and response sealing. Both apps must reproduce the vector
byte for byte.

The four-byte magic is `CLP1` for historical wire compatibility with the original
ClipShare handoff that produced the canonical vector. It is not user-visible and
never appears in discovery or logs.

## Constants

| Name | Value |
| --- | --- |
| Magic | ASCII `CLP1` (4 bytes) |
| Pairing key `K` | 32 bytes |
| Pairing ID `pid` | 16 bytes |
| Server nonce | 32 bytes, fresh per connection |
| Client nonce | 32 bytes, fresh per connection |
| AES key | 32 bytes (AES-256-GCM) |
| IV | 12 bytes, fresh for every encryption |
| GCM tag | 16 bytes |
| Request prefix | 68 bytes |
| Server greeting | 36 bytes |
| Response prefix | 16 bytes |

All integers on the wire are unsigned 32-bit big-endian. Readers consume exact
byte counts and never assume packet boundaries.

## Key derivation

```
c2sKey = HMAC-SHA256(K, "tray/v1/c2s" || serverNonce || clientNonce)
s2cKey = HMAC-SHA256(K, "tray/v1/s2c" || serverNonce || clientNonce)
```

The derived keys exist in memory for one connection only. They are never
persisted.

## Connection

One TCP connection carries exactly one request and at most one response.

1. Client connects to the host and port resolved from Bonjour.
2. Server immediately writes the **greeting**: `magic || serverNonce` (36 bytes).
3. Client derives `c2sKey` and `s2cKey`.
4. Client writes **one request**:
   - `prefix68`: `magic || pid || clientNonce || requestIv || ctLen`
     where `ctLen` is the length of the ciphertext **including** the 16-byte tag.
   - `ciphertextAndTag`: `ctLen` bytes.
5. Server reads the prefix, rejects `ctLen` over the limit **before allocating**
   the ciphertext buffer, then reads exactly `ctLen` bytes.
6. Server decrypts with `c2sKey`, AAD = `serverNonce || prefix68`.
7. Server validates the header and payload. Only after authentication and
   validation may it touch the clipboard.
8. Server writes at most one response, then closes:
   - `respCtLen` (4 bytes) `|| responseIv` (12 bytes) `|| ciphertextAndTag`
     where `respCtLen` again includes the tag.
9. Client reads exactly the response prefix and body, decrypts with `s2cKey`,
   AAD = `serverNonce || clientNonce`.

The server closes silently — no response at all — on:

- an unknown pairing ID;
- a wrong key or any authentication failure;
- a flipped header or ciphertext byte;
- a replayed request (the fresh server nonce makes the tag fail);
- an oversized `ctLen`;
- a truncated or timed-out request;
- a malformed prefix.

After the client has authenticated, protocol-level validation failures are
reported as an encrypted error response (see below).

## Request plaintext

```
headerLength (4 bytes) || headerJson (headerLength bytes, UTF-8) || payload
```

- `headerJson` has exactly the keys `type`, `mime`, `length`, in that order, with
  no spaces: `{"type":"text","mime":"text/plain","length":5}`.
- `length` is the payload length in bytes, not characters.
- `headerLength` must be between 2 and 4096 inclusive.
- `ctLen` must be at least `4 + 2 + 16` and at most
  `4 + 4096 + 20 MiB + 16` = 20,975,636 bytes.

### Types

| `type` | `mime` | payload | limit |
| --- | --- | --- | --- |
| `text` | `text/plain` | UTF-8 text | 1 MiB |
| `image` | `image/png`, `image/jpeg`, `image/webp`, `image/heic` | encoded image | 20 MiB |
| `pair` | `text/plain` | phone display label, UTF-8 | 128 bytes |
| `pull` | `text/plain` | empty (0 bytes) | 0 bytes |

Validation is exact:

- unknown `type` → `unsupported_type`;
- `text` with any other MIME, `image` with an unlisted MIME, `pair` or `pull` with
  any other MIME → `unsupported_type`;
- `length` different from the actual payload length → `invalid_payload`;
- payload over the type limit → `invalid_payload`;
- `headerLength` over 4096 or malformed JSON → `invalid_payload`;
- extra or missing header keys → `invalid_payload`.

A `pair` request is only accepted while a matching unexpired, unused pairing
offer exists (see pairing below). A successful `pair` stores the key and pairing
ID on both sides and stores the phone label as a display-only value.

A `pull` request is only accepted from an already-paired client (never an
unconfirmed pairing offer key). It asks the Mac for the latest non-sensitive
text or image on the Mac's clipboard.

## Response plaintext

For `text`, `image` and `pair` requests, response plaintext is JSON, UTF-8, with
no trailing newline (ciphertext capped at 4096 bytes):

```
{"status":"ok"}
{"status":"error","code":"unsupported_type"}
{"status":"error","code":"invalid_payload"}
{"status":"error","code":"clipboard_failed"}
{"status":"error","code":"pairing_expired"}
{"status":"error","code":"pairing_reused"}
```

`pairing_expired` and `pairing_reused` are authenticated pairing-only responses:
the server can only produce them when it still holds the key from the offer and
the request authenticated. They exist so the phone can tell the user what to do
instead of collapsing every failure into "rejected". Unknown pairing IDs, wrong
keys and tampering never produce a response.

### Pull response plaintext

For `pull` requests, the server writes the same encrypted response frame
(`respCtLen || responseIv || ciphertextAndTag`, key = `s2cKey`, AAD =
`serverNonce || clientNonce`), with `respCtLen` capped at
`4 + 4096 + 20 MiB + 16` = 20,975,636 bytes. The decrypted plaintext uses the
same length-prefixed framing as requests:

```
headerLength (4 bytes) || headerJson (headerLength bytes, UTF-8) || payload
```

- Text item: `{"status":"ok","type":"text","mime":"text/plain","length":N}` + `N` UTF-8 bytes (≤ 1 MiB)
- Image item: `{"status":"ok","type":"image","mime":"image/png","length":N}` + `N` PNG bytes (≤ 20 MiB, orientation applied and metadata stripped)
- Empty (clipboard empty or marked concealed/transient): `{"status":"empty"}` + 0 bytes
- Error: `{"status":"error","code":"<protocol_code>"}` + 0 bytes

The Mac never serves items marked `org.nspasteboard.ConcealedType` or
`org.nspasteboard.TransientType` on `pull`; if the current Mac clipboard is
sensitive, it responds with `{"status":"empty"}`.

## Discovery

The Mac advertises `_tray._tcp` over Bonjour (instance `Tray-<first 4 hex of
macId>`, TXT `v=1` and `id=<macId base64url unpadded>`).

Because some Wi-Fi networks filter client-to-client multicast, the Mac also
listens on UDP port 42424 for the exact ASCII request `TRAY-DISCOVER 1` and
replies by unicast with the ASCII line `TRAY-HERE 1 <port> <macId>`, where
`port` is its TCP listener port and `macId` is the same 16-byte public
identifier (unpadded base64url). Packets over 128 bytes, malformed lines and
wrong versions are ignored. Discovery results are untrusted; pairing still
authenticates with the QR key.

## Pairing

The Mac shows `tray://pair?v=1&mac=<macId>&pid=<pid>&k=<K>` where every binary
value is unpadded base64url. The QR is generated locally, expires after 120
seconds, is single-use, and is discarded when the pairing window closes.

The phone accepts this URI only from its in-app scanner; no `tray://` deep link
is registered.

Pairing uses the handshake above unchanged, with the key and pairing ID from the
QR. The phone connects to the service whose TXT `id` matches `mac`.

- An expired offer still authenticates for the sole purpose of returning
  `pairing_expired` until the pairing window is closed or the app quits.
- A request with `type=pair` whose pairing ID matches the already-stored pairing
  is answered with `pairing_reused`.
- After a successful pair the Mac overwrites any previous key. Unpair deletes the
  key immediately; the old phone then gets no response.

## Limits and timeouts

- Header JSON: 4096 bytes.
- Text payload: 1 MiB.
- Image payload: 20 MiB.
- Image pixels: 50,000,000.
- Response ciphertext (`text`/`image`/`pair`): 4096 bytes.
- Pull response ciphertext (`pull`): `4 + 4096 + 20 MiB + 16` = 20,975,636 bytes.
- Idle read timeout: 10 seconds.
- Whole connection timeout: 60 seconds.
- Concurrent connections: 4; excess connections are closed immediately.
- Phone connection attempt timeout: 10 seconds.
- Discovery timeout: 10 seconds (bounded, never a hang).

## Discovery

Bonjour service type `_tray._tcp`. Instance name `Tray-<first 4 hex of macId>`.
TXT record contains `v=1` and `id=<macId in unpadded base64url>`. The OS chooses
the port. Discovery data is untrusted; only the pairing key authenticates a
request.

The phone takes a `MulticastLock` only while discovering on Android versions
that need it and stops discovery when the screen is left or the app pauses.

## Logging rule

Keys, QR contents, nonces and payloads are never logged. A failure may log a
fixed reason code, connection counts and timings only.
