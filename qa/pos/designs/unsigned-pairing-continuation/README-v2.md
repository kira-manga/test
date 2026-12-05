# Known-empty initial response allocation — v2 addendum

Frozen specification **UPRC-v2**, 3 November 2026. The two cases in
[cases-v2.md](cases-v2.md) and their [fixtures-v2.json](fixtures-v2.json) are
frozen before execution. All common, genuine native/integration, installed
platform and owner variants are **NOT RUN**; no tested revision is recorded.

## Requirement correction and retained version

[Continuation requirement U4](../../contracts/LOCAL-UNSIGNED-PAIRING-CONTINUATION.md#observable-requirements)
now explicitly states:

> A genuinely retained initial response allocation with no response signing
> intent is eligible with an exact retirement whose old challenge has no
> possession response; absence of P alone is not unfinished signing. Missing
> native allocation/source evidence is unavailable, not a known empty slot.

UPRC-v1 UPRC-05 grouped an absent response with unfinished signing and required
zero allocation calls. That grouped refusal is too broad for this expressly
eligible initial state. This addendum corrects only that subset and the matching
`previous-response-absent-or-unfinished` fixture classification. The completed-P
positive path, unfinished/uncertain signing refusals and all other v1 expectations
remain applicable. All three v1 files and their original expected outcomes are
preserved unchanged.

The new eligible input requires actual retained initial allocation evidence,
native knowledge of no response signing intent, and exact native R whose old C
has no P. A missing file, null application field, clock, journal label or missing
native source supplies none of those facts. No old P is fabricated or signed to
satisfy the former positive-path prerequisite.

## Scope and verification boundary

UPRC-V2-01 freezes known-empty eligibility, explicit intent ordering and
original-only recovery. UPRC-V2-02 freezes missing-source, unfinished/uncertain
signing and exact-retirement mismatch refusals. These cases reuse v1 B0, G0,
platform/network variants and observation rules with the stated known-empty
input alternative; they do not redesign native formats or other continuations.

All U1–U8 controls remain required: same target/native key/preparation/official
SDK acquisition, exact predecessor binding, current native Master authority,
2,187,264-byte inclusive R bound, 256 total response allocations, immutable old
request/deadline/history, fresh explicit actions and zero authority/business
grants. R import/review remains DATA.

Controlled common tests establish mapped eligibility, ordering and refusal only.
Actual native initial state, root signature, exact no-P predecessor, SDK custody,
durability and final allocation require genuine non-device integration #59.
Windows/macOS/Android/iPhone/iPad installed prerequisites and runtime variants
remain #63, owner acceptance #61. Missing adapters/sources remain unavailable;
central work remains held. Preserve this v2 and v1 when recording later results
or any separately justified requirement revision.
