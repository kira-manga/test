# Installer attempt transfer — frozen cases v1

Design ID: `installer-attempt-transfer`. Version: 1. Status: **NOT RUN**.
Inputs and stable variant keys are in [fixtures.json](fixtures.json).

## Requirements and anchors

The staged correction contract below is normative for this pack. The original
anchors establish its security/lifecycle scope; they do not independently specify
the three-operation sequence, a 30-second budget or exact scratch lengths.

| Ref | Required observable contract |
| --- | --- |
| IAT-R1 | Preserve the original request, action, bootstrap, allocation, root and installer identity, exact login, credential/delegation revisions and unrenewed same-boot action expiry. |
| IAT-R2 | Durably count and read back a failed-attempt reservation before any PBKDF2 or HMAC derivation. Already-counted attempt/cooldown/reservation state is never refunded or reissued by abandonment. |
| IAT-R3 | Preparation is read-only, owns the admitted password copy and clears that copy before delivering disposable salt/verifier scratch. Failed partial copying, preparation or delivery clears every disposable owned buffer. |
| IAT-R4 | Each operation has independent native admission and its original 30,000 ms budget; nested work never rearms it. No native Approval or grant crosses operations. Reservation/prepared results are private, exact and one-use. |
| IAT-R5 | Final admission owns independent scratch. Final completion freshly checks original native/key/custody/account/reservation/boot/current-issuance conditions, exact login and a constant-time verifier match; it preserves existing success/failure penalty, signing, retention and full-readback requirements. |
| IAT-R6 | Clear is terminal/idempotent; transfer/use versus clear is synchronized. Scratch is exactly 32-byte salt and 32-byte verifier with nonnegative boot/elapsed metadata. Cancellation cannot erase already admitted independent scratch. |
| IAT-R7 | Partial failure, failed admission and terminal close clear disposable buffers while preserving counted attempts, cooldown, reservation and an uncertain original grant. No implicit reissue/refund, weakened policy, changed format/timestamp or new Master-auth behavior. Retained-grant recovery remains existing-only. |

| Anchor | Source section and supplied scope |
| --- | --- |
| R-NT | [Native founding transfer freeze](../../freezes/native-founding-credential-transfer-v1/cases.md), B-NT-1–5; NCT-001–008: exact byte/profile, metadata, independent ownership and atomic cleanup expectations. Its frozen cases remain unchanged. |
| R-AUTH | [Production architecture](../../../../docs/pos/original-handoff/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §6: qualified expensive salted verifiers, persistent rate limits and protected authentication traffic; §9: named company-issued delegation for replacement/recovery. |
| R-IDENTITY | [Operational specification](../../../../docs/pos/original-handoff/POS_OPERATIONAL_SPECIFICATION.md), §2: branch-local protected credentials, distinct device identity and action-bound privileged approval. |
| R-STATE | [Domain blueprint](../../../../docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §3 and §4.2: protected credential/throttling persistence, restart survival, action identity and expiry/consumption state. |
| R-LIFECYCLE | Production architecture, §4.1 and §8: genuine OS termination/reopening behavior and preservation of unresolved original work while private transient state is cleared. |
| G-SEC | [Quality plan](../../../../docs/pos/original-handoff/POS_TEST_AND_QUALITY_PLAN.md), §9 Q-SEC-03/07/08/10: persistent guessing limits, bounded input, secret protection and qualified crypto. |
| G-DI | Same quality plan, §11 Q-DI-02: observable lifecycle teardown. |
| G-DB | Same quality plan, §7 Q-DB-02: preserve durable identities/security data and refuse corruption without reset. |

## Layers and observation rules

Portable cases exercise the actual unchanged scratch/data boundary with arrays and
byte observers. Prepare/copy/use/clear describe behavior, not required method names.
They create no native reservation, password-derived verifier, Approval or grant.
Native groups use genuine protected storage/keys, OS observations and production
entry points. All native groups run offline through the protected same-device path;
supported Android/API/hardware policies need their applicable separate variants.

Inspect actual owned arrays to establish erasure. Refusal or a snapshot cannot
prove zero transient copies or cleanup. If allocation/erasure observation is absent,
that assertion stays unverified. A production observation/failure boundary must
actually exist before wiring a native case; this pack creates none. Missing access
is an execution limitation, never permission to substitute a fake native service.
Constant-time comparison and private capability confinement also require relevant
source review; a timing sample or a successful rejection alone cannot prove them.

Use fresh inputs for each variant. Native fixture labels denote original records
created through ordinary production setup; pin actual identifiers/revisions before
execution and preserve them thereafter. Labels are not proposed storage formats.
Numeric penalty/work-factor schedules are deliberately not invented: the existing
qualified policy remains the oracle; this pack specifies conservation and stage
ordering, rather than claiming a new penalty-policy acceptance result.

## Portable supporting cases

### IAT-P001 — exact scratch admission

Refs: IAT-R6; R-NT B-NT-1/2, NCT-001/002; G-SEC.
Inputs: `IAT-F-SCRATCH`, `IAT-F-ZERO-METADATA` and every
`IAT-F-INVALID` variant.
Actions: prepare and observe one disposable execution copy.
Expected valid: exactly one observation with the complete 32/32 bytes and exact
metadata; caller arrays unchanged. Zero boot/time is accepted as data, without
claiming OS qualification. Expected invalid: refuse before any scratch copy,
zero consumer invocations, no returned transfer, and unchanged caller arrays.
No repaired lengths or replacement metadata are accepted.

### IAT-P002 — independent ownership and terminal cleanup

Refs: IAT-R6; R-NT B-NT-2/3/4, NCT-003/004/005; G-DI.
Input: `IAT-F-SCRATCH`.
Prepare P; copy to C; mutate caller arrays with `IAT-M-PATTERN`; clear P;
observe C; retire C; clear each again; attempt copy/use of cleared P and C.
Expected: C's one observation is the complete original fixture. Each retired
owned array equals `IAT-M-ZERO`; owned clear leaves caller mutations unchanged.
Repeated clear succeeds; later copy/use refuses with zero consumer invocations
and no returned copy. Caller mutation/P clear cannot erase C. This supporting
case proves neither native result one-use admission nor lifecycle invocation.

### IAT-P003 — synchronized copy/use versus clear

Refs: IAT-R6; R-NT B-NT-3/4/5, NCT-006/007; G-DI.
Input: fresh `IAT-F-SCRATCH` for each `IAT-S-PORTABLE` schedule.
Use two workers and explicit gates, without sleep-based ordering.
Copy/use completed before clear: exact original bytes; an independent C stays
exact after P clear. Clear completed before copy/use: refuse, no copy/result and
zero consumer invocations. Consumer entered before clear was requested: both
consumer reads are exact; cleanup may wait or clear only independent originals.
After joining, P is zero and terminal; retire C separately. Partial/zeroed success,
mixed pairs, post-clear winning consumption or a hang fails. A bounded harness
watchdog must be recorded; these schedules do not prove every interleaving.

## Genuine native groups

### IAT-N001 — durable reservation precedes derivation

Refs: IAT-R1/2/4; R-AUTH; R-STATE; G-SEC.
Input: `IAT-F-ORIGINAL`; variants `IAT-V-RESERVATION`.
Observe attempted derivations, durable attempt/reservation state and independent
readback at the original native boundary. Before successful durable reservation
readback, PBKDF2 invocation count = 0 and HMAC derivation invocation count = 0.
One successful reservation counts exactly one attempt and yields only its private,
exact one-use result. Reservation-write/readback failure yields no preparation
result or new grant and no derivation. Preserve the actually durable/uncertain
reservation and original cooldown; never refund, reset or automatically reserve
again. A current cooldown refusal also performs no derivation and no new attempt.

### IAT-N002 — admitted password ownership and read-only preparation

Refs: IAT-R1/3/4/6/7; R-AUTH; R-STATE; G-SEC/G-DI.
Inputs: original reservation, synthetic `IAT-F-PASSWORD`;
variants `IAT-V-PREPARATION`.
Mutating/clearing the caller password after preparation admission cannot change
the independently owned admitted password. Derive using the original native
profile/protected key policy. Every owned password character is zero before a
successful scratch delivery; the delivered pair matches the true native derivation.
Preparation performs no account/credential/delegation mutation, success-penalty
reset, signature/retention write, Approval or grant issuance.
Partial copy, derivation or delivery failure and terminal cleanup zero every owned
password/KDF/salt/verifier scratch buffer; no usable partial result survives.
Already durable reservation/attempt/cooldown state survives unchanged.

### IAT-N003 — fresh final checks and sole current issuance

Refs: IAT-R1/4/5/7; R-AUTH; R-IDENTITY; R-STATE; G-SEC/G-DB.
Inputs: original reservation and actual prepared result;
variants `IAT-V-FINAL`, `IAT-F-LOGIN`.
After preparation and before final completion, change exactly one listed original
binding/current condition per variant. Any mismatch, revoked/consumed reservation,
changed boot, expired original action or changed current issuance state refuses
a new grant. Exact native verifier match with a different login also refuses;
first-byte/last-byte verifier mismatch refuses alike. Fresh observations must
occur in final completion; an earlier preparation check is insufficient.
With all original/current conditions valid, only actual final verification applies
the unchanged success penalty and signing/retention flow, with full durable grant
readback before confirmed delivery. Other completed verification outcomes preserve
the existing failure transition without a second counted attempt. Record
qualified constant-time comparison review separately from runtime results.
Neither reservation nor preparation produces a current grant.

### IAT-N004 — private one-use handoff, cancellation and terminal close

Refs: IAT-R3/4/5/6/7; R-LIFECYCLE; G-SEC/G-DI.
Inputs: native results; variants `IAT-S-NATIVE`.
Try duplicate admission, admission under another original binding and reuse after
cleanup; zero successful reuses are allowed. Each result is consumed at most once,
and no native Approval/grant is carried into another operation.
Gate final admission before clearing/cancelling original prepared scratch:
already admitted independent scratch remains exact until its own retirement.
Gate close before admission: no admission or new grant, and scratch is zero.
For contested close/admission, allowed outcomes are refusal with no new grant or
admitted work whose eventual outcome obeys all fresh final checks; no partial
credential, duplicate completion/attempt, reissued result or hang.
Partial final-admission copying/delivery failure clears every partial owned copy.
All losing/abandoned disposable data is zero and terminal. Preserve counted
attempt/cooldown/reservation state and any already retained or uncertain original
grant; cleanup must not fabricate a refund or erase admitted durable work.

### IAT-N005 — original budgets, expiry, restart and retained recovery

Refs: IAT-R1/4/7; R-STATE; R-LIFECYCLE; G-SEC/G-DB.
Inputs: `IAT-F-BUDGET`, `IAT-F-ACTION-EXPIRY`;
variants `IAT-V-RECOVERY`.
Apply the budget fixture independently to each of the three native operations.
Elapsed 29,999 ms is still within its original 30,000 ms budget; at 30,000 ms it
cannot authorize protected completion. Nested entry at 29,000 ms leaves that same
deadline. A separately admitted later operation receives its own original budget,
without extending the pinned action expiry. With operation budget still valid
but original same-boot action at/after expiry, no new grant is issued.
Interrupt/reopen between stages and after final signing/persistence or lost
delivery. Scratch/result replay never renews expiry or authorizes a new grant;
durable attempt/cooldown/reservation and unknown original issuance remain intact.
Existing-only recovery may return the exact already retained original grant after
its existing native checks/readback; absent retained state yields no grant and
never invokes new issuance. Changed boot does not revive old staged authority.
No reset, silent refund, re-signing, replacement identity or unknown-to-success
conversion is accepted.

## Remaining verification

Every case/group remains NOT RUN. Portable success alone establishes none of
IAT-N001–N005, real OS/native metadata, the constant-time review, full security
gates, OWN-01/OWN-02, current Master authentication or owner/device acceptance.
Actual native observation/failure-boundary availability and existing policy
fixtures must be recorded during wiring; no new owner decision or weaker expected
result is inferred here.
