# Fix record: 07 Readable failure states

## Problem

Failures were not named end-to-end, and a hostile or broken client could hang or
crash the Mac.

## Fix

- Android has one `FailureReason` taxonomy with a plain title and next-step
  message for every user-visible state: not paired, Mac not found, permission
  denied, too large, unsupported type, unsupported source, timeout, rejected,
  invalid pairing code, scanner unavailable/permission/failure, local read
  failure, Keystore failure, and each protocol error.
- `rejected` explicitly suggests pairing again and the Share result offers "Open
  Tray"; "Not paired" does the same. No automatic retry or offline queue exists.
- The protocol's `unsupported_type`, `invalid_payload` and `clipboard_failed`
  codes map to distinct messages; `pairing_expired` and `pairing_reused` have
  their own messages and never look like success.
- Mac handling closes silently on malformed prefixes, unknown pairing IDs,
  oversized `ctLen`, authentication failure and truncation, and closes after a
  readable timeout for slow senders. It does not crash and does not write the
  clipboard on any of those paths.
- Limits: idle read 10 s, whole connection 60 s, at most 4 concurrent
  connections. Excess connections are cancelled immediately. Android enforces a
  10 s connect timeout, a 10 s idle read timeout and a 60 s watchdog that closes
  the socket.
- No error path logs keys, QR contents, nonces or payloads; only fixed reason
  codes.

## Evidence

Mac (`swift test`, 57 tests):

- wrong key, flipped ciphertext byte, flipped header byte, replayed request,
  unknown pairing ID, oversized `ctLen` (body never read), truncated body and
  Unpair all produce no response and an untouched fake clipboard;
- length mismatch, unsupported image MIME and clipboard failure produce the
  correct encrypted error codes;
- expired offer → `pairing_expired`; used offer / already-paired ID →
  `pairing_reused`; label over 128 bytes → `invalid_payload`;
- `testServerRefusesAFifthConcurrentConnection` holds four live connections and
  proves the fifth is closed before the idle timeout;
- `testIdleReadTimeout` proves a silent server causes `.timedOut` in ~0.3 s with
  an injected short timeout.

Android (`testDebugUnitTest`, 63 pass + 1 opt-in skip):

- duplex-pipe exchange: authenticated ok; authenticated `unsupported_type` maps
  to `UNSUPPORTED_TYPE`; silent close maps to `REJECTED`; missing greeting maps
  to `MAC_NOT_FOUND`; oversized response length is rejected before allocation;
- ShareReader tests cover too-large, unsupported, `file://`, own provider,
  denied/IO read failures;
- emulator: unpaired Send shows "Not paired" and a path to Open Tray; a
  `file://` image shows "Can't read that item"; no crash.

How each state can be forced (for a reviewer):

| State | Force |
| --- | --- |
| not paired | fresh install, tap Send |
| Mac not found | quit Tray, tap Send |
| permission denied | deny ACCESS_LOCAL_NETWORK on API 36+ |
| too large | share >1 MiB text or >20 MiB / >50 MP image |
| unsupported type | share image/gif, or `file://` |
| timeout | start the Mac app, block its accept path / use a silent listener |
| rejected | Unpair on the Mac while the phone still holds the key, then Send |
| unsupported_type | send a request with `mime=image/gif` via the test client |
| invalid_payload | send a header whose `length` disagrees with the payload |
| clipboard_failed | inject a throwing ClipboardSink in `ConnectionHandlerTests` |
| pairing_expired | scan a QR after its 120 s offer lifetime |
| pairing_reused | scan the same QR twice, or pair with an already-paired ID |
| five connections | open five sockets; the fifth has no greeting |

Not tested on a physical device: timeout, permission denied and all pairing
failures were not forced on hardware. The emulator exercised not-paired and
unsupported-source; the Mac tests exercised the hostile inputs.

## Verification command

```sh
cd mac && swift test --filter ConnectionHandlerTests
cd mac && swift test --filter ServerLimitTests
cd android && ./gradlew testDebugUnitTest
```

## Residual risks

- An **unknown pairing ID** is intentionally silent for security, so it cannot
  be reported distinctly from a wrong key. The phone's actionable state is
  "rejected — pair again". This is a deliberate conflict resolution in favour of
  the "no response on authentication failure" rule.
- Android's on-pause cancellation reports `timeout` for a send interrupted by
  rotation/backgrounding. This is safe (no queue) but not a precise reason.
- A phone on a network that silently drops LAN packets may report timeout rather
  than permission denied on some OEM builds.
