# Frozen cases — Master-bound device pairing v1.0.0

**All cases and variants: NOT RUN.** Symbols, native prerequisites, rejection
baseline and layer/profile rules are in `README.md` and `fixtures-v1.json`.
No case can pass from a synthetic accepting verifier, saved DATA label or an
unverified original. Each required parameter/member expansion remains NOT RUN
until its own frozen binding and actual outcome are recorded.

Source abbreviations:

- **MB**: `contracts/master-bound-device-pairing-v1.md`, numbered rules, additive
  preamble, **Application transfer** and final gate paragraph.
- **MO**: `contracts/master-original-data-v1.md`, **Immutable original**,
  **Native history compatibility**, **Verification boundaries**.
- **NS**: `contracts/new-device-branch-namespace-v1.md`, branch derivation,
  shared/native/Master refusal and historical-readability bullets.
- **OR**: `requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, cited Q-SEC/Q-RES
  gates, §§2–5, 9–10, 14 and 16; `POS_AGENT_TASKS.md`, T08/T09 and T32–T35;
  `POS_ACCEPTANCE_SCENARIOS.md`, cited IDs and **Completion evidence**;
  `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§1, 4.1 and 4.2.
- **OD**: `requirements/OWNER-DIRECTIVE.md`, local scope and mandatory independent
  production integration, preservation, uncertainty and platform split.

## MBP-01 — Additive originals and history are not upgraded

**Refs:** MB preamble, §§2,5; MO Native history compatibility; NS historical bullets;
OR REL-08, Q-RES-13, T08/T09. **Layers:** L1 support; L2/L3 required.
**Fixtures:** `F-LEGACY`; genuine original V1/V2 and native revision2–5 bindings.
**Variants:** `MBP-01-V1`, `MBP-01-V2`, `MBP-01-NO-MASTER` (NOT RUN).

**Actions:** Read each original through its already authorized DATA/history path;
exercise its unchanged original-purpose behavior only where already permitted.
Attempt to use a retained legacy original lacking Master DATA in the new
Master-bound import/advancement profile. Repeat after recovery/reopening.

**Expected:** Original V1/V2 bytes, explicit consent, purposes, deadlines, history
and earlier expected outcomes remain exact. No new export path is introduced.
Legacy readability is not new SDK authority. The new profile refuses missing
original Master before new effects, without upgrading/re-signing a retained action
or changing revision2–5 to revision6. No retrospective claim of non-acquisition.

## MBP-02 — Check exact authenticated record6 before every Master effect

**Refs:** MB §§1,2,5,6; MO Immutable original/Native history compatibility;
NS independent Master rule; OR Q-SEC-01/05/09, CFG-02, T08/T09.
**Layers:** L1 equality support; actual L2/L3 required; L5 stage/race variants.
**Fixtures:** `F-M1`, `F-D1`; all original-member and protected-stage expansions.
**Variants:** `EXACT`, `MISSING`, `LEGACY`, `MEMBER-MISMATCH`, `STALE-CURRENT`,
`WRONG-NAMESPACE` under the `MBP-02-` prefix (NOT RUN).

**Actions:** With genuine current authenticated record6 `M1`, prepare `D1` and take
each permitted protected Master advancement. Independently repeat preparation
and each advancement with a missing original, revision2–5, one changed complete
original member, a stale original after authenticated current identity changes,
and a noncanonical/wrong-branch/device-suffixed AppId. Preserve the definition's
other valid inputs. For member substitutions include name, native descriptor,
acquisition identifier, every allocation member and each of AppId/PeerId/
fingerprint/QR; equality of fingerprint or three transport fields cannot hide
the changed fourth/name/other original member.

**Expected:** Only the exact current complete original can advance, and only with
all other unchanged head/branch/possession/security gates satisfied. Recheck before
each effect, not merely preparation. Every missing/mismatched/legacy or
namespace-incompatible variant refuses before a new protected intent, capture,
signature or deadline change. Supplied plausible DATA never authenticates the
current record, restores custody or authorizes repair. Pre-existing originals
remain unchanged. Canonical same-branch AppId equality alone is insufficient.

## MBP-03 — Target explicitly selects and immutably retains one complete challenge

**Refs:** MB §§2,3,5,7; MO Immutable original; OR Q-SEC-01/05, T08/T09.
**Layers:** L4 review; actual L2/L3 signing/retention; L5 reordered inputs.
**Fixtures:** `F-D1`, `F-C1P1`.
**Variants:** `REVIEWED`, `NO-CONSENT`, `CHANGE-MASTER`, `CHANGE-TARGET`
under the `MBP-03-` prefix (NOT RUN).

**Actions:** Present the complete original `C1`, including `M1` identity, exact
acquired name and complete target association. Explicitly accept or decline the
target response. After genuine native retention of `C1/P1`, attempt to substitute
another Master/name or target association for the same retained action, including
a discovery presentation with the old fingerprint.

**Expected:** No response/native selection signature without complete explicit
review and consent. An accepted native-signed retention records exactly the
selected original `C1/P1/D1`, not remote-Master proof. Same-action substitution
does not replace/repair/re-sign the selected original or refresh its deadline;
later imports must continue to match it. The choice cannot be silently updated
from discovery or UI state. Distinct genuinely new actions are not misclassified
as same-action retries, nor used to upgrade this retained action.

## MBP-04 — One exact original approval/root chain imports and revalidates

**Refs:** MB §§1–7; MO Immutable original; NS Master AppId rule;
OR Q-SEC-01/05/10, T08/T09; domain §§1,4.1/4.2. **Layers:** actual L2/L3 required.
**Fixtures:** `F-M1`, `F-C1P1`, `F-CHAIN`, `F-E1`.
**Variants:** `MBP-04-LOCAL`, `MBP-04-OFFLINE` (NOT RUN).

**Actions:** Obtain target original possession and explicit named-head consent for
the same `D1`. Obtain its approved original `A1` under the existing single original
root endorsement and canonical original `R1`. Explicitly import the pair after
original target `C1/P1` exists; obtain existing-only qualified native readback.

**Expected:** Verify all frozen joins and both actual original root-document and
endorsement signatures. `M1` matches its complete original allocation and branch
AppId, while remaining distinct from the target; shared branch AppId is expected,
not an identity collision. Retained bounded immutable evidence links exactly to
native `C1/P1`; readback revalidates that evidence and current custody and identifies
only the selected original Master. No second root-signing ceremony, substitute
identity, history-plaintext export or changed outer V2 admission purpose is used.
Successful DATA parsing or a fabricated signature cannot satisfy this case.

## MBP-05 — Every approval/root join and both signatures fail closed

**Refs:** MB §§2,4–7; MO complete original/QR rules; NS Master namespace rule;
OR Q-SEC-01/05/07/09/10, CFG-02, T08/T09.
**Layers:** L1 coherence support; actual L2/L3 signature/retention required.
**Fixtures:** `F-C1P1`, `F-CHAIN`; one changed axis per independent run.
**Variants:** `JOIN-AXIS`, `ROOT-SIGNATURE`, `ENDORSEMENT-SIGNATURE`,
`UNAPPROVED`, `NONCANONICAL`, `MASTER-IS-TARGET`
under the `MBP-05-` prefix (NOT RUN).

**Actions:** Supply otherwise complete evidence with one changed exact challenge,
possession, root fingerprint, root-document digest, root/key/founding identifier,
organization/company/branch, complete allocation member, Master original member
or target association. Include same display name/fingerprint but different
original; wrong canonical branch/AppId; Master equal to target; unapproved original
certificate; noncanonical original root announcement; and independent invalid
root-document and endorsement signature variants. Where a test needs a differently
signed genuine original, acquire it through qualified production, not forgery.

**Expected:** Every changed/missing join or invalid signature refuses before new
approval/root evidence, signature, repair, replacement or deadline refresh.
Unapproved/noncanonical originals do not become acceptable through a plausible
label, discovery fingerprint, the other valid signature or matching branch text.
Keep previously retained `C1/P1` and any valid evidence exact. Verification ordering
and error text are not prescribed; complete verification and no protected effects
are. Actual cryptographic verification is mandatory for signature variants.

## MBP-06 — Identical import and readback never recapture or refresh

**Refs:** MB §§5,6 and Application transfer; MO successor preservation;
OR Q-RES-02/12, REL-04, T08/T09. **Layers:** actual L2/L3; L5 required.
**Fixtures:** `F-CHAIN`, `F-E1`, already established genuine first retention.
**Variants:** `SERIAL`, `CONCURRENT`, `LOST-REPLY`, `RESTART`
under the `MBP-06-` prefix (NOT RUN).

**Actions:** Once the original import is genuinely retained and custody known,
import the identical canonical bytes twice, concurrently retry identical input,
and perform repeated existing-only readback. Lose the first successful reply and
recover only its same evidence; repeat after supported process restart and later
clock readings. Record a reproducible concurrency schedule, not sleeps.

**Expected:** Exactly the original bounded evidence and links survive. After
established retention, identical imports are capture-free: zero additional
capture/signature/acquisition, no second root ceremony, no refreshed deadline and
no duplicate admission/business effect. Readback revalidates, not repairs. A lost
reply does not prove absence; while native outcome/custody is uncertain report no
verified success and create no replacement attempt. Only recovered qualifying same
evidence with known custody can produce verified readback. No clock/timeout renews
an expired permission or deadline; original deadlines and admission gates remain.

## MBP-07 — Missing, changed or uncertain native evidence is not repairable

**Refs:** MB §§5,6; MO Native history compatibility/Verification boundaries;
NS legacy rule; OR Q-SEC-01, Q-RES-02/10, REL-10, T08/T09/T32.
**Layers:** actual L2/L3; L5 native storage/ownership/lifecycle failure.
**Fixtures:** `F-C1P1`, `F-CHAIN`; isolated genuine native fault/legacy fixtures.
**Variants:** `MISSING`, `PARTIAL`, `ALTERED`, `LEGACY`, `OTHER-ACTION`,
`UNKNOWN-OUTCOME`, `UNKNOWN-CUSTODY`, `LOST-OWNERSHIP`, `CAPACITY-REFUSAL`
under the `MBP-07-` prefix (NOT RUN).

**Actions:** Request import or existing-only readback with missing/partial/changed
approval/root evidence, no original Master, linkage to another native action,
uncertain prior retention, uncertain actual-close/custody or no current native
ownership. Exercise the qualified existing native capacity-refusal condition for
the requested new retention. Use disposable synthetic integration fixtures and
supported fault injection; do not construct a supposedly authenticated original.

**Expected:** No verified success from missing/partial/legacy/other-action or
unknown state. No new repair, replacement, signing, recapture, deadline refresh or
implicit ownership transfer. Preserve the exact existing original and any actual
committed evidence; an uncertain prior operation remains uncertain until qualified
existing-only revalidation resolves it. Never assert that an earlier uncertain
write definitely had no effects or that a requested close actually completed.
Current ownership, capacity refusal and actual-close rules are unchanged; copies
of DATA cannot acquire native keys or justify a new holder.

## MBP-08 — DATA and even verified selection grant no operating authority

**Refs:** MB §§1,3,6,7 and Application transfer; MO Verification boundaries;
OR Q-SEC-01/02/09/10, OWN-01, T08/T09; domain §1 and Device/DeviceEnrollment.
**Layers:** L1 DATA support; actual L2/L3 guards; L4 presentation.
**Fixtures:** `F-D1`, `F-E1`; separately genuine `V1` for the second variant.
**Variants:** `MBP-08-DATA-ONLY`, `MBP-08-VERIFIED-SELECTION` (NOT RUN).

**Actions:** Parse/review/store original-looking DATA and compare public transport
identity/name/discovery fingerprint. Separately obtain genuine `V1`. Without
independent admission, employee session, permission or network authorization,
attempt the exposed protected local operation/connection path for each state.

**Expected:** DATA comparisons neither prove custody nor authenticate the peer.
`V1` identifies intentionally selected original Master only, not remote hardware,
device admission, Master appointment, employee login, permission renewal,
networking or business authorization. Parse/import/readback alone triggers no
connection or protected business write. Protected direct paths still enforce all
separate guards; rejected attempts leave admission, sessions, grants and ledgers
unchanged. No public accepting verification callback substitutes for actual native
policy. A later trust composer may consume qualified `V1`, never raw challenge,
discovery fingerprint or unverified DATA in its place.

## MBP-09 — Application transfer preserves both exact originals and their bounds

**Refs:** MB Application transfer, §§4–7; MO bounded canonical DATA;
OR Q-SEC-07/10, T09/T32. **Layers:** L1 DATA; L4 actual export/import/review;
actual L2/L3 needed for the signature-altered refusal variant.
**Fixtures:** `F-CHAIN`, `F-E1`; known original component caps before execution.
**Variants:** `ROUNDTRIP`, `MALFORMED`, `PARTIAL`, `ALTERED`, `OVERSIZED`
under the `MBP-09-` prefix (NOT RUN).

**Actions:** The actual original Master exports its already approved `A1` and exact
`R1` together; target canonically parses and completely reviews the one binary DATA
document. Repeat with invalid framing/trailing bytes, a missing/truncated component,
changed original bytes, each component above its unchanged original cap, total
size above `certificateLimit + rootLimit + 1024`, and framing above 1,024 bytes.
For altered but structurally canonical signatures, attempt explicit native import
after retained `C1/P1`.

**Expected:** Roundtrip leaves **each** original component byte-for-byte exact;
it is one bounded DATA document, not a new root ceremony or plaintext native-history
export. Parsing/review/presentation does not verify signatures or grant trust.
Structural/partial/oversized inputs refuse. A structurally canonical but
signature-altered component may remain unverified DATA, but refuses native
retention/qualified success; parsing is not required to perform signature
verification. Total size `B+1` always refuses, where `B=Cmax+Rmax+1024`; size `B`
alone does not guarantee validity. All component/framing bounds remain mandatory.
No refusal overwrites existing originals, captures evidence or refreshes deadlines.

## MBP-10 — Application request and success are fenced by original C/P and readback

**Refs:** MB §§3–7 and Application transfer; OR Q-SEC-01/05, Q-RES-02/10,
REL-04, T08/T09/T32. **Layers:** actual L4 with production L2/L3; L5 recovery.
**Fixtures:** `F-C1P1`, `F-E1`, qualified existing-only native readback.
**Variants:** `NO-CP`, `REVIEW-ONLY`, `SAVED-LABEL`, `EXPLICIT-VERIFIED`,
`RECOVERY-MISSING` under the `MBP-10-` prefix (NOT RUN).

**Actions:** Import/review `E1` with no original C/P; with C/P but no explicit native
verification request; with an imported/saved success label but no qualifying
readback; and with exact C/P, complete review and explicit native request for the
same document. Restart presentation with missing or uncertain native evidence.

**Expected:** Native verification/retention is requested only after genuine
original C/P exists and the target explicitly requests that same document.
Parsing, review, a saved/imported label or a request return without qualified
readback never presents verified success. Only matching qualified native readback
of unchanged linked evidence/current custody can present selected-original-Master
success, still without authority elevation. Existing-only recovery cannot create
missing evidence, repair partial state, re-sign, choose another Master, refresh a
deadline or repeat a root ceremony. Unknown/missing recovery is not successful
presentation; old protected originals and all separate admission gates survive.
