# Frozen known-empty initial-allocation cases

**UPRC-v2**, frozen 3 November 2026; both cases and all layer variants **NOT RUN**.
Correction scope is in [README-v2.md](README-v2.md). Inputs are fixed in
[fixtures-v2.json](fixtures-v2.json). Reuse v1 B0/G0, attempt counting, immutable
originals and execution boundaries; v1 files remain unchanged.

**Sources:** clarified U Observable requirement 4; U1–3, 5–8; N Complete original
context and Persistence/recovery; F choreography 2, 4, 7–9; O/W admission and
current-authority separation; B §§1, 2.1, 4.1–4.2, 5; Q §§2–5, 7, 9–11.
**Original references:** OWN-01/02, REL-04/07/10, CFG-02, UX-06/07;
Q-SEC-01/04/05/06/09, Q-DB-02/03/04/06, Q-RES-02/12, Q-NAV-04/06/07.
**Layers:** controlled common mapped review/eligibility/intent/recovery; genuine
native state/signature/lineage/SDK/durable integration #59; compatible installed
Master/target roles #63; owner acceptance #61. **Profiles:** N0 local control,
N1/N2 WAN unavailable, N4 lost/duplicate/concurrent reply, N5 storage/restart.
Each layer/profile keeps its own actual result; none is passed by this freeze.

## UPRC-V2-01 — Genuinely retained known-empty initial slot is eligible

**Inputs:** EMPTY-INITIAL. T0 retains actual original A0 under unchanged B0;
native original review proves no response signing intent or unfinished response
attempt. Actual terminal R0-EMPTY binds the original root/identity/C0 and its
native no-P state. The old challenge has no possession response. Current native
authority, original custody and all other U/v1 eligibility requirements are met.

**Actions and exact expected results:**

1. Import/review exact R0-EMPTY as DATA, its complete C0 and the same native initial
   allocation/context. Review shows the known-empty original rather than claiming
   completed possession. **0 allocation attempts, 0 new P and 0 authority grants**.
2. Explicitly request a successor allocation. Hold or fail acknowledged durable
   INT-T-EMPTY-ALLOC1 binding T0/A0/C0/R0-EMPTY and the native known-empty context:
   **0 calls while acknowledgment is pending/failed**.
3. Acknowledge that exact original intent. The known absence of P must not itself
   refuse the action: **1 explicit allocation attempt** is permitted. Only actual
   native verification of the original root signature, exact C0/no-P state and
   retirement lineage can complete **1 A1**. Total allocations become **2**, with
   **1 successor**. No old P is synthesized, signed or substituted.
4. Completion preserves old I0/C0/R0-EMPTY/A0, the native key/device/preparation/
   SDK acquisition, and the original no-response history. **0 automatic response,
   Master preparation, proof, approval or admission calls**. A new response needs
   actual completed A1 plus separate C1 review and acknowledged signing intent.
5. Independently lose/throw/cancel the allocation reply or restart after its
   attempted invocation. Preserve the exact no-P original and attempt; **0 second
   allocation calls, 0 fresh preparation/acquisition and 0 fabricated old P**.
   Exact retained A1/R0-EMPTY recovery keeps total allocations **2**, not 3. Pending,
   unknown, absent or conflicting lookup stays unresolved; it does not re-establish
   empty-slot eligibility or authorize a replacement.

G0 holds in every step. Common mapped eligibility does not establish actual
native no-signing state, signature, SDK custody or durable recovery; those cases
remain NOT RUN until separately executed.

## UPRC-V2-02 — Missing source and uncertain signing are not known empty

**Inputs/actions:** Independently vary EMPTY-INITIAL as below. Review and request
the continuation through normal and direct action paths. Preserve the exact
original; inspect attempted calls separately from completed native effects.

| Original observable state | Exact expected result |
| --- | --- |
| P absent only in application/public files, with actual A0/source absent, unsupported, conflicting or unavailable | Unavailable, 0 fresh allocation calls/effects; no inference of a known empty slot |
| Actual initial allocation exists, but response signing is unfinished, pending, attempted with unknown outcome or unavailable | Blocked/original-only recovery, 0 fresh allocation calls/effects; no new response signing or replacement |
| Existing successor-allocation signing intent/attempt is pending, unknown, lost or conflicting | Preserve it and use existing-only lookup; 0 second allocation calls/effects |
| Application has no P file, but native original response may already have completed | Recover exact original response/outcome only; do not classify as empty, create another P or allocate from absence |
| R0-EMPTY no-P context conflicts with native actual C/response history, or R covers another origin/identity/initial allocation | No completed successor allocation; earlier authoritative conflict prevents a call; if conflict is found at final native verification, at most 1 already explicit attempt and 0 completed effects |
| Different native target/key/preparation/SDK acquisition, missing original retirement or unknown custody/close | Unavailable/refused under original binding rules, 0 completed allocation; no adopted Kit, identity, original or confirmed-close claim |
| Exact allocation-intent write failed, unavailable or unacknowledged | 0 allocation invocations |

Every row preserves old bytes, original no-P/possible-P uncertainty, deadlines,
identity and G0. Missing evidence stays missing; uncertainty stays uncertain.
No zero-length P, copied label, absence query, timeout or restart may stand in
for actual known-empty native state. The completed-P v1 path remains available
only when its own exact genuine original prerequisites are established.
