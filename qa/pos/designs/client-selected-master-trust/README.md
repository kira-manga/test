# Client selected-original Master trust

Frozen specification **CMST-v1**, 3 November 2026. Four compact cases in
[cases.md](cases.md), with [fixtures.json](fixtures.json), are frozen before
executor wiring. Every case/layer/platform variant is **NOT RUN**. No tested
revision or runtime evidence is recorded. Earlier QA artifacts remain unchanged.

The profile consumes existing-only original SDK identity/name and verified
approved-Master evidence from the exact native target and explicit pairing action.
It selects one original Master, preserves the Client name, waits for actual source
close, and checks actual reconstructed factory correspondence. It introduces no
external accepting store, raw role, networking, admission, employee session,
permission or business grant.

## Requirement and original mapping

| Key | Public requirement/source sections |
| --- | --- |
| C | [Client original-Master trust](../../contracts/client-selected-master-trust-v1.md), Existing-only native handoff; Single selected original; Verification boundary |
| M | [Master-bound pairing](../../contracts/master-bound-device-pairing-v1.md), requirements 1–7 and Application transfer |
| P | [Client original publication](../../contracts/client-original-publication-v1.md), requirements 1–5 and verification limit |
| N | [Canonical new-device namespace](../../contracts/new-device-branch-namespace-v1.md), exact AppId, original Master correspondence and historical readability |
| B | Original [domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.1–2.2, 4.1 |
| Q | Original [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–4, 9–10; Q-SEC-01/02/04/05/06/09, Q-RES-02/04/10 |
| A | Original [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02, CFG-02, REL-04/07/10, UX-06/07; original [T08](../../requirements/original/POS_AGENT_TASKS.md#t08--device-admission-and-local-human-authentication) |
| D | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), independent frozen design and actual integration; [device directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), truthful separate deferred execution |

Original references map scope, original attribution, identity separation and
recovery invariants. No bounded case passes a complete original business scenario.

## Fixed inputs and proof boundary

B0 uses synthetic canonical organization/company/branch IDs. Its expected AppId
is independently composed as:

```text
ukkera-pos.rpc.branch.v1:11111111-1111-4111-8111-111111111111:22222222-2222-4222-8222-222222222222:33333333-3333-4333-8333-333333333333
```

Both supported purposes, `RpcTrustPurpose.SelectedHosts` and
`RpcTrustPurpose.SelectedHostPreference`, assert exactly the same **one-element
set** containing the qualified original Master's fingerprint. `HostClients` is
the unsupported-purpose control. Preference supplies no authorization. Empty,
other-only or two-element sets refuse; exact singleton replacement is assertion
only, with zero pin/admission-state mutation.

CMST-01/02 require an actual qualified producer: complete original target SDK
descriptor/acquisition/preparation, native-verified approved certificate/root
evidence for that same target/action, actual source cleanup and the real SDK
factory/store. Source selectors freeze exact equality to those originals; real
generated fingerprints, documents and native IDs are recorded at setup, never
invented or edited to fit an outcome. A parsed challenge, copied fingerprint,
synthetic successful bridge or accepting external store cannot supply this proof.

CMST-03/04 are bounded supporting automation: public read FAILURE, held/uncertain
cleanup, temporary-waiter cancellation and late-publication fencing. Publicly
permitted synthetic descriptive DATA may exercise the publication fence only.
No synthetic qualified approval, successful selected trust or native role is
manufactured. A supporting PASS would qualify only the stated common behavior.

## Execution and preserved gaps

Use deterministic barriers and separate counts for read attempts/results,
source-close invocation/completion, factory construction/identity, trust assertions
and protected effects. Keep N0 healthy local control, N1/N2 WAN unavailable,
N4 duplicate/cancellation/concurrency and N5 cleanup/storage/lifecycle faults;
central services remain held and are not contacted by this design.

Genuine non-device production verification remains #59. Windows/macOS/Android
API24 and API31+/physical iPhone/iPad Client and original Master prerequisites,
compatible official native/SDK adapters and exact minimum OS remain #63, with
owner acceptance #61. Native custody/signatures/durable evidence, real SDK/store,
LAN/attachment/current admission/session/permission and restart remain required
unverified gaps. Identity-only factories make no selected-Master claim. Unrun,
blocked and failed are distinct from PASS; later corrections retain this freeze.
