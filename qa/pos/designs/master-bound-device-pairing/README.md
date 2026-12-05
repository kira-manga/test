# Master-bound device pairing — independent specification v1.0.0

**All 10 cases and every variant are NOT RUN.** This directory freezes requirements,
not implementation, native acquisition, signature, storage, application or device
evidence. No genuine native originals, keys or signatures are supplied here.

## Scope and authority

The primary source is `qa/pos/contracts/master-bound-device-pairing-v1.md`, including
its **Application transfer** section. The additionally assigned
`master-original-data-v1.md` and `new-device-branch-namespace-v1.md` contracts provide
the original-DATA and branch-namespace rules. `freeze-v1.json` binds their exact
contents and the cited original requirements. It also binds `cases-v1.md` and
`fixtures-v1.json`; preserve this version when clarifying or correcting it.

This is additive local #49 identification work. Required production integration is
#59; installed Android API24/API31+ and other supported-platform verification is
#63; actual owner acceptance is #61. None is established by this specification.
Central implementation and verification remain held.

The coverage anchors are original tasks T08/T09 and T32–T35; security gates
Q-SEC-01/02/05/07/09/10; resilience gates Q-RES-02/10/12/13; and the applicable
identity/history/no-effect portions of OWN-01, CFG-02, REL-04/08/10. These are partial
obligations, not claims to complete those business scenarios or all 141 scenarios.

## Frozen symbolic fixture

`D1` is one complete new Master-bound definition, containing the complete target
SDK association and exact original Master DATA `M1`. `C1` is its original challenge;
`P1` is the target's original native-signed possession/retention of that challenge.
`H1` is explicit named-head consent to the same definition. `A1` is the approved
original certificate with the existing single original root endorsement. `R1` is
the canonical original root announcement. `E1` is the bounded binary DATA transfer
containing the unchanged bytes of `A1` and `R1`. `V1` is qualified native readback
linked to the already retained `C1/P1`, not a decoded or imported label.

These symbols name **required genuine originals**, not invented serialized objects
or proofs. The JSON's canonical synthetic branch identifiers are DATA-only
namespace examples. Native fixtures must be produced through qualified production
operations in isolated synthetic environments, never by fabricating authenticated
record6, private keys, root signatures or native custody. Before case actions, the
executor must save a concrete binding manifest with the exact original input
digests, original deadlines, scope/allocation, target action and qualified native
custody. Preserve that binding with each result; a different binding cannot inherit
a previous execution result. Unknown public formats remain prerequisites, not
permission to replace verification with an accepting callback.

## Independent observable oracles

- Compare the **complete** original values and, where canonical original bytes are
  exposed, their exact bytes. Fingerprint, name, AppId or a reserialized summary
  alone is not equality of `M1` or `C1/P1`.
- The authenticated current Master record must be revision6 and supply its exact
  complete original before preparation and before **each** protected Master
  advancement. A check made only once is insufficient.
- Target possession, named-head consent and the existing single root endorsement
  cover the same immutable `D1`. Native signing of target selection is not proof
  that the selected Master is authentic remote hardware.
- Import/readback must join the exact challenge and possession; root fingerprint
  and original-document digest; root/key/founding identifiers; organization,
  company, branch and complete allocation; original Master identity; and distinct
  target identity. Verify both root-document and endorsement signatures through
  the qualified production policy and actual native operations.
- The AppId is exactly `ukkera-pos.rpc.branch.v1:<organizationUuid>:<companyUuid>:<branchUuid>`.
  Master and target in the same branch share it; their device/acquisition identity
  remains distinct. The complete allocation includes all twelve reserved
  identifiers; an original acquisition identifier is distinct from all twelve.
- Retained approval/root evidence is immutable, bounded and linked to that same
  native `C1/P1`. Identical import after established retention is capture-free.
  Existing-only readback revalidates evidence **and current native custody**.
- Parsing/review/saving DATA is not signature verification. Even `V1` does not
  admit a device, appoint a Master, authenticate an employee, renew permission,
  authorize networking or grant a protected business operation.

### Rejection and recovery baseline

Before each attempted action save qualified independent views of the existing
original identity/retention, `C1/P1`, approval/root evidence and links, deadlines,
native acquisition/capture/signature effects, admission/session/permission state
and any relevant business ledgers. Do not introduce history-plaintext export to
obtain those views. Observe actual production storage/key effects, not just a
return value or a mocked call counter.

For an operation whose required state is known missing/mismatched, expect refusal
before new protected effects: no new preparation/capture/signature, replacement,
repair, identity/record upgrade, deadline refresh, admission or business write.
Preserve all pre-existing evidence. Read-only review and permitted refusal
diagnostics are not protected effects. **An earlier uncertain write is not asserted
to have had no effects:** retain its unknown outcome and any actual committed
evidence; do not use uncertainty to recapture, repair or report verified success.

## Layers, variants and evidence

Use L1 only for DATA/equality/framing support. L2 requires actual production native
key/storage/readback; L3 requires the actual local Master/target boundary; L4 tests
the actual application transfer/review/request/presentation workflow. L5 covers
the listed duplicate, concurrency, response-loss, restart, custody and failure
variants. L0/API review separately verifies shared policy placement and the absence
of a public accepting verification callback; it is not a native pass.

Use a healthy local LAN baseline and applicable N1/N2 offline, N4
duplicate/reordered/lost-response/concurrent and N5 restart/I/O/lifecycle profiles.
Do not claim N0 real-central-stack coverage while central verification is held.
Repeat applicable native/application cases on installed Android API24 and API31+
and supported Windows/macOS/iPhone/iPad variants. Record the exact OS/role/revision;
simulator evidence does not replace physical iPhone/iPad qualification. Full local
integration and #63/#61 rollups remain NOT RUN until their required layers actually
run. A DATA-only or controlled-gateway observation is supporting evidence only.

## Unresolved prerequisites — do not improvise

1. Genuine authenticated Master record6 and target native `C1/P1`, current ownership,
   qualified custody, original approved `A1/R1` and the single-root consent chain.
   A second distinct original Master/target is needed for substitution variants.
2. Public original complete-allocation/target-association schemas, all twelve
   reserved identifiers, protected Master advancement names and original V2
   purpose/admission rules. Enumerate every member/stage before execution; unknown
   members/stages are not omitted or marked inapplicable.
3. Public original certificate/root codecs, canonical signature messages,
   algorithms, domain/digest rules and qualified original-root verification
   context. There are no manufactured message bytes or accepting verifier here.
4. Preserved genuine V1/V2 original wire/history/deadline bindings and qualified
   legacy revision2–5 originals. Their earlier freezes and results are unchanged
   and were not used as implementation-derived design inputs.
5. Exact unchanged certificate/root document byte limits and public canonical
   transfer framing. The known envelope bound is their sum **plus 1,024 framing
   bytes**; neither component cap nor framing encoding is invented. A size at the
   bound is not proof of structural or cryptographic validity.
6. Qualified native capacity/ownership/actual-close/unknown-outcome conditions and
   non-invasive effect observations. Preserve existing lifecycle rules; this
   specification does not create a new recovery/acquisition API or reinterpret
   a timeout as an absent write or completed close.
7. Real production integration/application environments and every required
   installed/physical platform. Absence is a verification gap, never a pass.

Record concrete source revision, binding, schedule, layer/platform/network,
observed effects and outcome only after execution. Corrections require a new
independently derived frozen version with rationale; never weaken this version to
fit an implementation or overwrite an earlier failure.
