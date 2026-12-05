# Cancellation history and actual SDK-owner correction

28 October 2026, 11:26 UTC. **INCOMPLETE / NOT OWNER-READY.**

Source `f55e94cada33763cf2b8842765ee8f699473129ef60a11fc502ef2fc21fda4ea` (960 inputs; base `d78b86caad91875b4bac0bb4694f027a412f8d73`) contains ten reviewed cancellation
paths and two SDK-owner tool paths. Exact source and ownership are recorded in
[REVIEWED-SOURCE.json](REVIEWED-SOURCE.json) and [SOURCE-AND-OWNERSHIP.json](SOURCE-AND-OWNERSHIP.json).

## Implemented and checked

- Fresh cancellation captures its actual command/operator observation and exactly
  one immutable no-effect `ADMINISTRATION_CANCELLED` audit. Original request/key/
  operator/digest and race winner are preserved. Reads and prior winners remain
  capture-free/zero-write; cancellation neither asserts nor changes a target.
- A distinct bounded persisted profile joins genuine operator history, native
  protected-final authority, actual audit image and complete history/current/
  lineage/count/close checks. No target counter, credential, grant, session or
  device effect is inferred. Existing two-image codecs and schema7 are unchanged.
  Native purpose10/12 is not a generic device-effect authorization;11 stays denied.
- The actual `:p2p-sample-rpc` KMP/SDK36 owner is included in the strict SDK owner
  map. This fixes the prior owner omission, not SDK qualification or LAN admission.

| Actual local execution | Result |
| --- | --- |
| Gateway JVM, Desktop, Android Kotlin | PASS 368.418s |
| Selected pricing, inventory, sales, stores and UI regressions | 526 PASS, 81.341s; no failures/errors/skips |
| Affected security regressions | FAIL 43.687s; 139 executed, two unchanged historical assertions |
| Android local-testing assembly/signing | PASS 87.869s; packaging/signature/package checks passed |

Every accepted before/after source pair matches. The compilation recovered one
actual-RAM pause without lowering reserves. Test cases and expected results were
not changed. Security still has two five-versus-ten protected-table fixture/
expectation mismatches; no production tables were removed. The database test
compilation blocker at the obsolete raw-throttle callback is unchanged and was
not redundantly rerun. No unsafe API was restored or test dropped.

APK: `apps/pos/.workspace/delivery/android-local-testing/20261028T112607.816187Z/ukkera-pos-testing.apk`
SHA256 `b9a337282ac9abe46c5a3bb14aff156047f32771958c19253990910ab3eda1f7`; 27,535,865 bytes; isolated non-debuggable
`com.ukkera.pos.local.testing`, existing key reused. **Not installed/run; packaging
is not setup, checkout, native recovery, LAN or owner-testing acceptance.**

## SDK failure retained; further code stays isolated

Real producer `5dde4ea8…` passed the earlier lifecycle/version/owner failures, then
failed because Werror rejects the core expect/actual class warning; finalization
also found the generated private SDK `.knownPackages` cache. All raw evidence and
consumed source are retained. No producer receipts or dependency wiring exists.
The assigned correction preserves Werror/pins, explicitly enables the core
expect/actual feature, and strictly binds that one cache's before/after state.
A new source recipe/roster is required; the old recipe is not overwritten.

## Remaining scope and independent verification

[REQUIREMENT-STATUS.csv](REQUIREMENT-STATUS.csv) retains all105 features,141 original
scenarios and79 gates:318 local/mixed NOT_RUN,7 central-only deferred,zero complete
passes. New lifecycle/cancellation independent design and execution remain missing;
all22 independent opening cases lack compliant native/provisioned fixtures.
Source review is not test design. Current device-revocation code is isolated and
only targets truthful original-cohost revocation/denied startup; it will not
complete pairing or positive multi-device restart. Full local activities,
qualified RPC, native setup/login/checkout, durable recovery/backup/restore and
platform acceptance remain required. Central implementation **and verification
HELD**.4GiB free disk/6GiB actual available RAM; one owned heavy operation.
