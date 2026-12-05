# Android authenticated STOP/RESUME — supplemental frozen expectations

Source under review: `dcd3b056` (`e4a9b15f` + `37342beb` + `24874eaf` + `dcd3b056`)
on `t3/9f276c0c`. This file was frozen before the new JVM tests were written or run.
It is a concise supplement to the independent APSL v2 design packet named by
`apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/androidpersistedstopv1/BINDING.md`
(`qa/pos/designs/foundation-android-persisted-stop-lifecycle-v2`, commit `5d8d96c4`).
It does not create a new design packet, change that packet, replace LCR-004/ALCR-027,
or turn any `NOT_RUN` runtime case into a pass.

## Exact supplemental vector

All twelve coordinates and the request ID are fixed for the new digest/codec checks:

| Field | Value |
| --- | --- |
| allocation | `00000000-0000-4000-8000-000000002001` |
| organization | `00000000-0000-4000-8000-000000002002` |
| company | `00000000-0000-4000-8000-000000002003` |
| branch | `00000000-0000-4000-8000-000000002004` |
| installation | `00000000-0000-4000-8000-000000002005` |
| assignment | `00000000-0000-4000-8000-000000002006` |
| device | `00000000-0000-4000-8000-000000002007` |
| storage instance | `00000000-0000-4000-8000-000000002008` |
| storage key | `00000000-0000-4000-8000-000000002009` |
| pepper key | `00000000-0000-4000-8000-000000002010` |
| target signing key | `00000000-0000-4000-8000-000000002011` |
| first actor | `00000000-0000-4000-8000-000000002012` |
| request ID | `00000000-0000-4000-8000-000000002013` |

Independently computed with Python `hashlib.sha256` over the exact production text
(`ukkera.local-master-lifecycle-coordinates/v1` plus one `\n` and each field; request
form adds `\nSTOP\n<requestId>` after the request-domain line):

- coordinates digest: `e7d8d13b8c25557502d84e6d8dfead64f51ab6725154461cbe7bc0c98e03a174`
- STOP request digest: `39cff46dc003253e5b2d73c68ebb102e17ee0265f769876dad889a11508c2121`

The canonical intent bytes for this vector are exactly:

```text
ukkera.local-master-lifecycle-intent/v1
STOP
00000000-0000-4000-8000-000000002013
e7d8d13b8c25557502d84e6d8dfead64f51ab6725154461cbe7bc0c98e03a174
39cff46dc003253e5b2d73c68ebb102e17ee0265f769876dad889a11508c2121
00000000-0000-4000-8000-000000002001
00000000-0000-4000-8000-000000002002
00000000-0000-4000-8000-000000002003
00000000-0000-4000-8000-000000002004
00000000-0000-4000-8000-000000002005
00000000-0000-4000-8000-000000002006
00000000-0000-4000-8000-000000002007
00000000-0000-4000-8000-000000002008
00000000-0000-4000-8000-000000002009
00000000-0000-4000-8000-000000002010
00000000-0000-4000-8000-000000002011
00000000-0000-4000-8000-000000002012
```

(with a final LF).

## Supplemental expectations

`ALR-S01` — The lifecycle intent/request digests cover all twelve coordinates and
the action plus request identity. Changing any one coordinate, the action, or the
request ID changes the relevant digest and must make `matches()` false.

`ALR-S02` — A lifecycle intent record is canonical and self-verifying. Empty,
oversize, truncated, non-canonical, duplicate-coordinate, unknown-action,
foreign-profile, tampered-coordinates-digest, or tampered-request-digest bytes
must be refused. A refused read is `Unresolved`, never `Absent`.

`ALR-S03` — `LocalMasterLifecycleIntentStore.retain` forces the complete record and
verifies exact readback before returning. It must not replace different retained
bytes. A verified process-loss reopen through a new store instance returns the
same request ID, action, coordinates and digests.

`ALR-S04` — The coordinator's retained-intent reconciliation must verify exact
full-twelve coordinate binding before it may clear a terminal intent or reuse a
non-terminal one. A retained foreign intent, a different action, an unresolved
read, or a failed clear must dispatch and clear nothing. Reuse is exact; no new
request ID is minted.

`ALR-S05` — A `MASTER_LIFECYCLE` audit is a separately versioned, immutable,
single-row event profile. Encoding/decoding preserves action, installation,
coordinates digest, request digest, policy revision, actor, session and account
revision exactly. Wrong binding/profile/kind/action/coordinate/request fields are
refused; the event cannot substitute for an ordinary auth event.

`ALR-S06` — Protected lifecycle authorization must read current enabled account,
active session, admitted device/peer, current policy revision and an explicit
`MASTER_LIFECYCLE`/`ADMINISTER` grant in the same protected writer transaction as
session revocation. Missing/revoked/stale facts must not commit an event. A
permission refusal is a non-committed fail-closed result; it must not append an
audit row.

`ALR-S07` — Same-ID replay is accepted only when scope, event kind, installation,
actor, action, coordinates digest and request digest all match. A different action
or a foreign/other-kind event with that ID is `IDENTITY_CONFLICT` and appends no
second event. The returned receipt preserves the original event's immutable
account/policy revisions. Request ID equal to the installation ID is refused.

`ALR-S08` — Coordinator STOP must obtain a committed lifecycle receipt before it
writes the launch STOP/retires. The durable request intent precedes pre-start
authentication/dispatch. RESUME must refuse a non-STOP launch, reuse the exact
retained request, close the held pre-start owner successfully, force and read
back RUN, and only then clear the intent and attempt operational reopen/publication.
Any close/binding/RUN failure leaves STOP/uncertainty and must not claim RUN.

`ALR-S09` — Ordinary Android service destruction, `ACTION_RETIRE_SETUP`, binder
`retireSetup()` and non-intentional coordinator retirement must never write STOP.
Only the authenticated lifecycle ingress may create STOP. A second observer joins
the one cached retirement/native close; no second close or new writer is issued.

`ALR-S10` — The native history scanner's ROLE_TRANSITION lane must join the exact
original (all twelve coordinates), event/request ID, action digest, actor/session,
purpose tag and intent request/actor/digest with no operation ID or resources.
A mismatched coordinate digest, request digest or actor/purpose join is malformed.

## Honest test boundary

The new JVM tests exercise real common codecs/stores plus the real Room lifecycle
service over a real SQLite database. The Android runtime tests drive the real
service/coordinator/native composition but remain compilation-only until executed
on an isolated installation. Controlled storage/ports are called controlled; they
are never described as native filesystem, OS process death, real Master, admitted
RPC, device or owner acceptance. No native close attempt/confirmation count, OS
force-stop/process-death/shutdown, physical phone/tablet, LCR-R1/R2 sale
arithmetic, or whole APSL case is claimed by the JVM work.
