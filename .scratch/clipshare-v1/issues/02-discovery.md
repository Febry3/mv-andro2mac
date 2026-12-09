# 02: The phone finds the Mac on the LAN

**What to build:** With both apps installed, the Mac advertises itself on Bonjour
and the phone's Home screen finds it automatically on the same Wi-Fi, with no IP or
port entered. The Mac menu bar shows whether it is advertising. The phone does not
pair yet — this ticket ends at "Mac found".

**Blocked by:** 01 (needs the protocol core and a shared understanding of `macId`).

**Status:** ready-for-agent

**Definition of done:** a fix record exists at
`.scratch/clipshare-v1/fixes/02-discovery.md`.

- [ ] `macId` is 16 random bytes, created once, survives restart, and is treated as
      public.
- [ ] The Mac advertises `_clipshare._tcp`, instance
      `ClipShare-<first 4 hex of macId>`, TXT `v=1` and `id=<macId, base64url,
      unpadded>`, on an OS-chosen port.
- [ ] Discovery exposes no user name, device name or other identifying text.
- [ ] Android discovers the service, matches by `id`, and shows the Mac within a
      bounded timeout; failures show a not-found state, not a hang.
- [ ] A `MulticastLock` is taken only while discovering on versions that need it,
      and discovery stops when the screen is left or the app pauses.
- [ ] The Mac menu bar has status, Pair phone, Unpair and Quit; Unpair is disabled
      while no key exists.
- [ ] The local-network prompt is explained, and a denied permission produces a
      readable state rather than a crash.
- [ ] Demonstrated on a real phone and the Mac on the same Wi-Fi: the Mac appears,
      and disappears when the Mac app quits.
