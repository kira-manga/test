# LAN discovery and numeric fallback

Supporting verification for [#272](https://github.com/ukkera/kmp-apps/issues/272)
on the existing P2pKit 0.8.0-rc13 integration. Each isolated LAN had an actual
Master and two paired Client application processes. A fourth SDK-only process
used a distinct key, the same synthetic AppId and the same display name. The
discovery run checked that all four network namespaces had no default route.

- In the discovery run both Clients rejected the other Host and connected
  using the approved Master's current opaque discovery candidate. Client 2
  first retired its old SDK generation and verified that its old candidate
  could not be selected in the replacement.
- In the numeric run the genuine Master was serving with advertising disabled.
  Each Client observed the other Host, then received an SDK authentication
  refusal at that Host's explicit address. Both retired those attempts before
  connecting to the same approved Master by its actual numeric endpoint.
- Both runs denied the pre-login current-session, read, snapshot, execute and
  lookup calls. Each Client's first actual login used generation 1. Both
  observed the live Master update, and all four processes confirmed close.
- The read-only post-close census in each run found one setup acknowledgement,
  two custodian changes and one planned drawer change. The rejected cash
  commands produced zero retained results or business writes.
- The focused LAN setup suite passed 29 checks. Gradle reused the unchanged
  243-check local RPC suite with zero failures, errors or skips.

The first discovery attempt completed both Client updates and Client closes,
then received an unconfirmed SDK Host close with two Hosts sharing the Master
JVM. The separately versioned test gives the additional Host its own process
and confirms each closure individually. That topology change does not establish
the cause of the original close failure. The initial numeric run also passed.

## Original endpoint reuse and Master relocation

The separate relocation run used the existing partition and cold-restart
runner. Client 2 received the Master update while Client 1 was disconnected.
Client 1 caught up and recovered the exact committed metadata result after
reconnect. Its existing-only Client restart succeeded.

After confirmed Master close, an independently keyed Host took the former
Master's exact IP and port. Both restarted Clients received an SDK
authentication refusal at that endpoint. Each confirmed the old SDK
generation's close before using the same native pairing at the reopened
Master's new IP. Both signed in, refused their old cursors and read the updated
state. Client 1 recovered the same result again. The post-close census found the
six intended cash-configuration results and four drawers. Seven native
application closes and the separate SDK Host close were confirmed.

The 22 wire tests covering malformed and oversized supplier RPC input passed.
The supporting mappings are self-authored. The frozen LAN-S03/S09 cases and
the earlier intermittent reconnect failures remain preserved. This run
establishes the shared LAN deliverable. OS discovery permission denial and
installed Android, Windows and macOS execution remain in the
[physical-device campaign](https://github.com/ukkera/kmp-apps/issues/61).
