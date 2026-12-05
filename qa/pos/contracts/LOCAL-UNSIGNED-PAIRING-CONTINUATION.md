# Known-unsigned pairing retirement and continuation

Scope: #49, continuing the first-transfer workflow on the same original Master
and same native target. This is a requirements profile, not completion evidence.
Existing I/C/P and native retirement certificate formats remain unchanged.

## Observable requirements

1. The original Master may explicitly retire only an exact retained pairing which
   its native authority proves known unsigned: no root pairing endorsement,
   uncertain signing, outstanding credential custody or submitted admission.
   Target possession may already be complete; it is not a Master endorsement.
   Review the complete original challenge, identity, native phase and intended
   retirement before an explicit action. Merely importing, reviewing, leaving,
   expiring or recovering never retires a pairing.
2. Acknowledged durable original-bound retirement intent precedes invocation.
   Lost/failed replies preserve that attempt; recover only its exact native
   retirement certificate. Never repeat uncertain signing or infer retirement
   from elapsed expiry, cached labels, absent files or an admission no-effect.
3. Export the byte-identical canonical native retirement certificate R through
   bounded document I/O. Its inclusive maximum is **2,187,264 bytes** (existing native profile).
   Cancellation, partial I/O, malformed or conflicting documents are not success.
4. The same target imports/reviews R as DATA, including the complete old challenge
   and matching identity. It explicitly requests a successor response allocation
   only after durable original-bound intent. The native target verifies the
   original root signature, exact previous challenge/response and retirement
   lineage. An unfinished target response or allocation-signing intent remains
   blocked. A genuinely retained initial response allocation with no response
   signing intent is eligible with an exact retirement whose old challenge has
   no possession response; absence of P alone is not unfinished signing. Missing
   native allocation/source evidence is unavailable, not a known empty slot.
   Imported signatures grant no head, admission, session or RPC authority.
5. Continuation preserves the old target key, device, preparation, SDK acquisition,
   identity and all original response/certificate history. Only a genuinely
   completed native successor response allocation permits a new response attempt.
   Recovery verifies the exact retained retirement and allocation without creating
   another allocation. Unknown outcomes/closure remain unknown and existing-only.
6. The original Master separately reviews/prepares a new request for the unchanged
   I after actual terminal retirement. Its new C must carry the exact predecessor
   retirement link. The target rejects C without that link or from another origin.
   Existing head/admission uncertainty remains blocked. Each new request has its
   own native deadline; the old request/deadline is never rewritten or renewed.
7. Subsequent I/C/P proof and retained-admission handoff follow the first-transfer
   contract. No retirement or allocation action approves, admits, authenticates,
   attaches RPC, revokes an admitted device or performs any business/stock/money
   operation. Current native Master authority independently gates every effect.
8. Repeated continuations are bounded by **256 total native actions/response
   allocations**, including the initial allocation (at most 255 successors). Preserve every predecessor; never reset, overwrite or truncate old
   uncertain work. Lock, concurrent click, Back, restart, timeout and account/owner
   changes cannot duplicate effects or bypass explicit fresh review.

## Verification boundary

Independent expectations must be frozen before execution. Controlled common
workflow tests verify only mapped binding, ordering and refusal behavior, not
native signatures, SDK custody or durable platform integration. Required genuine
non-device integration remains #59; emulator/simulator/physical variants remain
#63, owner acceptance #61. Central work remains held. Missing native adapters or
source evidence stays unavailable, never a successful fallback.

Sources: `LOCAL-FRESH-DEVICE-PAIRING-WORKFLOW.md` (first-transfer, recovery and
unsigned-continuation boundary), `LOCAL-NATIVE-SDK-ASSOCIATION.md` (identity and
retirement invariants), `LOCAL-ORIGINAL-DEVICE-ADMISSION.md` and
`LOCAL-RETAINED-DEVICE-ADMISSION-WORKFLOW.md` (admission/custody separation), original
`POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§1, 2.1, 4.1–4.2, 5 and
`POS_TEST_AND_QUALITY_PLAN.md` §§2–5, 7, 9–11.
