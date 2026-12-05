# Android lifecycle storage/binding/history — supplemental frozen expectations v2

Status: **INDEPENDENT SUPPLEMENT v2. FROZEN BEFORE NEW TEST WIRING.**
Source under review: `a0344127` (root correction on `d44fad6a`/source `fd464601`)
against inherited `51371e9e`. Production changes reviewed: `d44fad6a` and `a0344127`.

This file is a narrow, separately versioned supplement to the already frozen
[EXPECTATIONS.md](EXPECTATIONS.md) (v1, source `dcd3b056`). It does not replace v1,
change LCR-004/ALCR-027, activate the conditional APSL v2 design packet, or turn any
`NOT_RUN` native/device case into a pass. It covers only the new delta: interrupted
intent recovery, the separate STOP-binding namespace, exact lifecycle history evidence,
and the historical Boolean boundary.

## Why v2

v1 was frozen and executed for the earlier lifecycle ingress and intent retention. The
new production adds:

- an explicit recovery entry for a complete canonical `.new` intent write;
- a second fixed Android private namespace, `ukkera.local-master-stop-binding.v1`;
- exact runtime-history evidence (`ukkera.runtime-master-lifecycle-evidence/v1`) and
  historical session/account/admission/issuer joins in the scanner;
- source-compatible five-argument `LocalMasterLifecycleAudit` data construction whose
  new device/generation/admission/issuer fields are null;
- `AuthorizationEvaluator.historicalLocalEmployeeAllows(...): Boolean` instead of a
  returned `AuthorizationDecision`/`AuthorizedAction`.

v1 remains unchanged. The 18 v1 JVM methods are being rerun separately at `a0344127`;
this supplement does not repeat them.

## Exact supplemental vector

The twelve original coordinates and both lifecycle digests are unchanged from v1:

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
| STOP request ID | `00000000-0000-4000-8000-000000002013` |

Frozen digest values:

- coordinates: `e7d8d13b8c25557502d84e6d8dfead64f51ab6725154461cbe7bc0c98e03a174`
- STOP request: `39cff46dc003253e5b2d73c68ebb102e17ee0265f769876dad889a11508c2121`

Additional synthetic history join values, fixed independently of the implementation:

| Field | Value |
| --- | --- |
| lifecycle actor (first original) | `00000000-0000-4000-8000-000000002012` |
| session | `00000000-0000-4000-8000-000000002020` |
| issuer context | `00000000-0000-4000-8000-000000002021` |
| boot | `00000000-0000-4000-8000-000000002090` |
| account revision | 4 |
| session generation | 5 |
| admission revision | 6 |
| policy revision | 7 |
| observed elapsed millis | 1500 |
| action | `STOP` |

## Supplemental expectations

### ALR2-S01 — Explicit complete-`.new` recovery reuses the original request

An ordinary intent read must not promote a `.new` remnant. It is `Unresolved`, not
`Absent`, and must not write, clear or mint a new request ID. The explicit recovery
entry (`settleInterruptedWrite`) may promote only bytes that decode as one complete
canonical `ukkera.local-master-lifecycle-intent/v1` record. The promotion must use the
exact verified bytes, force/read back the canonical record, return the same request ID,
action, installation, coordinates digest and request digest, and must not call the
ordinary replace path with a fresh intent. A complete canonical `.new` promoted after
control loss is reused exactly; no fresh-ID adoption is allowed.

### ALR2-S02 — Partial, foreign, unreadable and `.bak` remnants stay Unresolved

Partial/truncated bytes, a foreign profile, tampered digests, an unreadable remnant, a
`.bak` remnant, or a mixed `FILE`/`.new`/`.bak` namespace must produce `Unresolved`.
The recovery entry must not commit, clear, replace or truncate them. An empty verified
namespace is `Absent`; a complete canonical canonical `FILE` without a remnant is
retained unchanged. Recovery never becomes a new-request constructor.

### ALR2-S03 — STOP binding is a separate exact STOP record

The lifecycle request namespace and the STOP-binding namespace are independent. The
binding record must be a canonical lifecycle-intent record whose action is `STOP` and
whose twelve coordinates, installation, coordinates digest and request digest match the
current original. Its force/readback must be exact; different retained bytes must not
be overwritten. Clearing may remove only the exact matching retained identity. The
coordinator must force this binding after the committed STOP receipt and before the
launch STOP projection, must verify it before any pre-start RESUME authentication, must
report an old STOP without a binding explicitly as `STOP_BINDING_UNSUPPORTED`, and may
clear it only after a forced RUN readback that matches the same twelve coordinates. A
new STOP may replace a different binding only when the durable RUN projection already
matches the same original (root correction `a0344127`). These coordinator ordering
claims are source-qualified in this review; the JVM tests exercise the real common
store/binding bytes, not an admitted native pre-start owner.

### ALR2-S04 — History evidence is exact, canonical and separately profiled

`RuntimeMasterLifecycleEvidenceV1` is a separately versioned immutable record with
profile `ukkera.runtime-master-lifecycle-evidence/v1`. Encoding/decoding must preserve
scope, event ID, actor, session, account revision, action, installation, both digests,
policy revision, device, session generation, admission revision, issuer context and
observation exactly. The codec accepts only canonical JSON within its size bound.
Foreign profile, non-canonical JSON, unknown/truncated/oversize bytes are refused.
`event()` must reconstruct the same `MASTER_LIFECYCLE` event; `matchesEvent` must be
true only for that exact canonical event and false for any changed field. The scanner
must require this evidence at the event and lineage cuts in addition to the non-null
audit metadata; metadata presence alone is not enough.

### ALR2-S05 — Legacy null audit fields are data only, not history authority

The source-compatible five-argument `LocalMasterLifecycleAudit` construction keeps
device, session generation, admission revision and issuer context null. Such an event
may round-trip as protected DATA, but it must not match full history evidence and must
not enter the exact historical lifecycle join. This review makes no migration or old-
format acceptance claim: lifecycle v1 is a new unmerged profile.

### ALR2-S06 — Historical grant evaluation returns only Boolean

`AuthorizationEvaluator.historicalLocalEmployeeAllows(...)` must return a primitive
Boolean, never `AuthorizationDecision`, `AuthorizedAction` or another authority object.
It is true only for an explicit exact `MASTER_LIFECYCLE`/`ADMINISTER` grant with an
enabled account and admitted device in the supplied historical cut; an absent, denied,
wrong-scope or wrong-permission grant, a disabled account, or an unadmitted device is
false. The caller still owns the exact session/active/account/credential/admission/
generation/issuer/access-currentness/policy joins.

### ALR2-S07 — Historical lifecycle joins are not non-null checks

For a genuine first original or enrolled employee, the chronological replay must join
the event to an active session with that actor/scope/device/generation, the current
historical account revision and credential, an admitted device at the exact admission
revision, a live issuance window with the exact issuer context and credential revision,
the exact policy revision, and the explicit lifecycle grant. A non-null field or a
self-consistent audit is insufficient. The scanner's request/original/intent equality
must also bind event ID, action, installation, both digests, actor, no operation ID and
no resources. The full native scanner and native-seeded replays require a real native
session/read cut; they are not fabricated or replaced by a JVM mirror here.

### ALR2-S08 — Codec and scanner capacity remain explicit

The evidence codec is bounded at 64 KiB and rejects larger input before decoding. The
new scanner-level evidence map is an addition to the existing bounded history profile;
its accounting and clearance are reviewed and reported separately. No capacity or whole
history admission claim follows from the JVM codec tests.

## Honest boundary

The new JVM tests exercise the real production intent store/codec, the real protected
lifecycle evidence codec/event codec, the real historical Boolean evaluator, and a
controlled storage port labelled as controlled. Actual Android `AtomicFile`/`Os`
recovery, the full native scanner, native-seeded chronological replay, OS process death,
force-stop, device/shutdown and owner acceptance are **NOT RUN**. A controlled storage
port is not native filesystem evidence. No E3, APSL, device or product-readiness
completion is claimed.
