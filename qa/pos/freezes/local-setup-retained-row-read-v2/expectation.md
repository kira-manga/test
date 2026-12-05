# Retained setup row read / recovered setup references — frozen expectations v2

Scope: independent targeted qualification of the source correction at `6f3c6059`
(plus the test baseline `2c396ff4` and freeze `5c7617a3`). Test-only. No native
SAS/AOSF/APSL result, device result, durable master commit or production authority
claim is made. Frozen before wiring or executing the new cases.

This version narrows three residuals reported by the prior independent review; it
does not change the v1 expectations in `../local-setup-retained-row-read-v1`.

## Frozen observable expectations

- **RR2-01 partial installation availability.** Availability is `AVAILABLE` when at
  least one installed setup command/read is present, not only when every setup
  command and read is present. An installation with only ACK and go-live commands
  is available; an installation with no setup command/read is `NOT_IMPLEMENTED`.
- **RR2-02 own-capability actions.** With only ACK/go-live installed, ACK and go-live
  still stage/execute under their own current PERFORM grants while the detail and
  retained-row reads are absent. A settle command that is not installed returns
  `NOT_STAGED`/`NOT_IMPLEMENTED` even when its ADMINISTER grant is present and
  stages no journal entry. A missing ACK PERFORM grant returns `DENIED`. Missing
  installed reads make checkpoint/retained-row reads unavailable; availability
  never grants an action by itself.
- **RR2-03 retained completion fingerprints.** A committed catalog or opening
  completion recovered by direct lookup or resume carries the exact submitted
  input row count and input-manifest digest decoded from the actor journal's
  retained original request. It does not substitute the effect-result
  `manifestDigest`. Recovered metadata cannot be supplied or changed by the
  caller or by the current editor draft.
- **RR2-04 draft partition clearing.** A recovered committed catalog completion
  clears the catalog draft only when the current catalog draft preview equals the
  recovered submitted count/digest; otherwise the whole catalog draft is kept.
  A recovered committed opening completion compares stock and float independently:
  the matching partition may clear while the changed partition remains. Explicit
  zero is represented by count 0 with no digest and matches only an empty current
  partition. Unknown/missing completion fingerprints never clear a draft. A
  terminal rejection preserves drafts.
- **RR2-05 recovery presentation.** Direct lookup/resume of an older completion
  after later editor input preserves the newer/changed drafts; a matching current
  draft is cleared. An optional checkpoint-read failure does not erase recovered
  rows or drafts.
- **RR2-06 aggregate membership cross-check.** Retained-row discovery additionally
  cross-checks complete native aggregate membership at the same immutable BEFORE
  cut. A missing source claim, an orphan aggregate, a missing member, an invalid
  member binding/key/schema, unavailable enumeration or a corrupt aggregate-key
  page makes the whole read unavailable; it must not yield an apparently empty,
  truncated or partial manifest.
- **RR2-07 bounded aggregate pages and legacy streaming.** Aggregate enumeration is
  strictly ascending and bounded to pages of at most 100 keys with exact cursor
  advance; claims alone are never accepted as complete membership. Valid rows for
  other installations are streamed without a cumulative legacy-row capacity cap,
  while one current installation remains capped at 1024 rows per kind.
- **RR2-08 boundaries.** JVM tests run production handlers/scans/gateway/controller
  over synthetic or controlled ports. Native row membership, real master
  authorization/commit, durable journal storage and devices remain unverified.

Planned source tests: retained-row read class, gateway class, controller class,
and the existing provenance/handler classes only where the changed membership
affects them. Frozen before test wiring/execution; no outcome is claimed until the
targeted commands and results are reported.
