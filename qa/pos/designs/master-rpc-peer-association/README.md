# Master RPC peer association — frozen v1

Expectations frozen on 3 November 2026, before harness wiring. Every case is
**NOT RUN**; no implementation revision or execution result is claimed.
[Cases](cases.md) and [fixtures](fixtures.json) form one specification. Preserve
this version; an independently derived correction requires a new version and
rationale, retaining the old expectations and results.

This is a small supporting design for #49/#50 and the assigned contract's F13
scope. It supports original T08/T09, OWN-01/02/03 and REL-03/04/06/08/09/10;
it does not establish completion of those whole scenarios.

| Slice | Cases | Evidence permitted |
| --- | --- | --- |
| Missing association / DATA refusal | MRPA-S01 | Bounded refusal only |
| Source error | MRPA-S02 | Bounded fail-closed/error-redaction behavior |
| Source cancellation | MRPA-S03 | Bounded propagation and no accepting publication |
| Legacy identity compatibility | MRPA-S04 | Controlled principal/peer adapter behavior only |
| Legacy physical compatibility | MRPA-S05 | Controlled fingerprint and exact-context behavior only |
| Genuine native/registry/Host integration | MRPA-G01..G04 | Separately required actual production integration; NOT RUN |

The supporting fixtures are synthetic DATA and controlled source observations.
They contain no native receipt, protected settlement witness or genuine Host
callback. Even a successful controlled legacy check is not qualified native
association, actual transport authentication or permission to serve private RPC.
The genuine fixture has empty evidence slots. Its cases are unavailable to that
fixture without an actual original native producer, protected current-schema
storage and suitable matching official SDK artifacts. Their existence or absence
in production has not been inferred from this design.

Source aliases used in the cases:

| Alias | Requirement and cited sections |
| --- | --- |
| PA | [Original Master RPC peer association](../../contracts/master-rpc-peer-association-v1.md), Observable requirements; Verification boundary |
| PH | [Exact physical-session ownership](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md), Observable requirements; Evidence boundary |
| AD | [Original local device admission](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md), Entry and authority; Atomic protected effects; Retry, interruption and recovery |
| ID | [Original RPC identity](../../contracts/LOCAL-RPC-IDENTITY-v1.md), Required behavior; Verification boundary |
| MA | [Owner Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), Master checks and stale Client state |
| OD | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), Test-design separation |
| DV | [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), completion and deferred-run rules |
| OT | [Original tasks](../../requirements/original/POS_AGENT_TASKS.md), T08; T09 |
| OS | [Original scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), Identity/order ownership; Runtime/synchronization/recovery |
| OQ | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–4, 9–10, 14; F-AUTH; Q-SEC-01/03/04/06/08/09; Q-RES-02/04/07/09/10/13 |
| OB | [Original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.2, 4.1–4.2, 5.4, 8 |

Run feasible S cases at L1 with controlled ports, without starting LAN or central
services. G cases require L2/L3 and applicable L5 failure schedules against actual
production native/storage/SDK paths. Do not replace a missing native producer with
a supplied admission, approval certificate, mock protected store or `current=true`.
Central implementation and verification remain held.

Installed runs apply the unchanged G expectations to Windows, macOS, Android,
iPhone and iPad roles. Record the foundation-confirmed minimum OS/architecture,
exact candidate, native/SDK prerequisites and N2/N3/N4/N5/N6 variants. Android
API24 and API31+ and physical iPhone/iPad require their own applicable runs; no
Desktop/JVM or simulator result qualifies them. Installed-device execution belongs
in #63 and owner acceptance in #61. Missing code or failed required non-device
integration is not deferred device testing. Record NOT RUN, BLOCKED, FAIL and PASS
distinctly, with the tested revision and actual evidence only when executed.
