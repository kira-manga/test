# New-device branch namespace — frozen v1.0.0

Every case/variant is **NOT RUN**. This small specification applies the
[new-device public contract](../../contracts/new-device-branch-namespace-v1.md)
to shared derivation, direct-call refusal and new authority. Original inputs:
[Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
§1 and §2 line 31 (scope/identity separation and canonical UUIDs);
[Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md),
§8 lines 166–176 (pinned identity and genuine transport);
[Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md),
§§3–5 and §9 Q-SEC-01/07/09 (layers, invalid inputs and rejected effects).
[Owner directives](../../requirements/OWNER-DIRECTIVE.md) and
[device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md)
retain synthetic-only local scope, independent frozen design and distinct
non-device/runtime/owner evidence.

## Versioned valid-new-input carrier

[fixtures-v1.json](fixtures-v1.json) fixes new canonical branch/device UUIDs and
the exact derived AppId, independently of previous workflow fixtures. The AppId
is **135 UTF-8 bytes = 24 prefix + 3 colons + 3 × 36 UUID bytes**. Device/private
name changes contribute **0** bytes to this namespace. A wrongly appended
device component has **172 = 135 + 1 + 36** bytes and still rejects.

This carrier supplies newly valid scope/AppId inputs under the new contract.
Other required inputs must satisfy their existing independently defined exact
validation; capability-code vocabulary is not invented here. An executor may
compose those already-frozen valid inputs with this separately versioned carrier
to rerun unchanged lifecycle assertions. Retain earlier fixtures/assertions and
outcomes unchanged. Results using this carrier qualify the new input version;
they do not relabel earlier results as PASS.

`H-COMPLETE` is a valid captured completed historical original under its actual
public codec/profile, including its formerly selected AppId. `H-PENDING` is a
retained SDK-bound intent with no acquired SDK identity. `M0` is the actual
Master original, with its retained AppId. `D-INCOMPATIBLE` is a structurally
valid retained SDK-bound definition whose namespace is known incompatible;
its other required fields come from valid public fixture prerequisites. A
model/candidate original never establishes native provenance. No literal fake
PeerId/key/QR is a valid snapshot. Missing public fixture facts block the
affected variants; they do not justify permissive defaults.

## Frozen cases

| ID; layer; original gate; contract lines | Inputs/actions | Exact observable expectations |
| --- | --- | --- |
| **NBN-01**; shared DATA L1 and UI L4 separately; Q-SEC-07; 7–14 | Enter fixed branch A; observe derived AppId. Change only device/private name, then select branch B. Enter empty or noncanonical scope; separately make other required input invalid under its existing public validation. | Branch A AppId equals the fixture's exact 135-byte string, unchanged by device/name. Branch B has its corresponding different exact AppId. Operator has no independent editable AppId input. Invalid scope/required input prevents submission; controlled preparation/acquisition call count is 0. Existing private-name/capability validation remains exact. |
| **NBN-02**; shared DATA/controlled gateway L1; Q-SEC-01/07; 15–19 | Bypass editor and directly call review/preparation and SDK acquisition with otherwise-valid carrier. Independently substitute branch B AppId, device-appended AppId, leading/trailing-space AppId, empty/missing AppId; also test exact matching branch A. Observe new-intent and native-acquisition boundaries. | Every mismatch/absence refuses before a **new retained-intent call** or **native-acquisition call**: both counts 0. No auto-correction/retry. Exact matching AppId is not rejected for namespace: namespace eligibility is true, while remaining guards and previously frozen lifecycle expectations stay unchanged. Equality alone creates no authority. Counters prove the controlled boundary, not actual native storage. |
| **NBN-03**; shared recovery DATA/controlled gateway L1; Q-SEC-09; 15–19, 31–35 | Recover `H-PENDING` for branch A with a nonmatching retained AppId and no acquired SDK identity. Attempt acquisition directly, repeat once, and inspect retained DATA. Separately recover an otherwise-valid pending intent with exact branch A AppId. | Incompatible pending intent refuses before beginning acquisition, new replacement intent or native effects; controlled new-intent/native-acquisition counts are 0 on each attempt. Existing intent stays exact; no regeneration, relabeling or silent retry. Matching pending namespace is eligible, but remaining guards and previous lifecycle expectations still apply. Corrective owner reissue/abandon workflow is unspecified. Actual restart/durability remains unverified by DATA checks. |
| **NBN-04**; shared Master namespace guard DATA/controlled L1; production L3 separately; Q-SEC-01/09; 20–27 | For requested branch A exercise the exact matrix below, using actual retained `M0` as required by the production variant. Also request NEW head approval/signature/admission for `D-INCOMPATIBLE` while inspecting its original DATA. | Namespace eligibility requires **both** exact equalities: definition = derived requested branch and definition = actual retained Master AppId. Every mismatch/absence refuses new SDK-bound pairing/approval/signature/admission; controlled calls for each new authority are 0. Incompatible definition remains inspectable exact DATA. Match grants no bypass of branch/admission/possession/current-head/security checks; a valid namespace with a failed existing guard still denies under that guard's existing oracle. Controlled models do not prove actual Master admission or native signature provenance. |
| **NBN-05**; historical codec DATA L0/L1 and controlled gateway L1; Q-SEC-09; 25–35 | Capture `H-COMPLETE` with a formerly chosen AppId different from branch A. Decode/read, inspect/load and export the original; compare retained fields and original wire bytes before/after. Read an already-completed original reply. Separately request NEW shared response, proof and successor intent for a known incompatible retained original/`D-INCOMPATIBLE`, with other required inputs valid. Observe new attempt-marker boundaries. | Completed original/read/export/reply stays available as exact DATA with unchanged AppId, fields and original bytes; reading/exporting is not new signing. Read/load/export invokes 0 new acquisition/intent/approval/signature calls: no codec rewrite, relabel, replacement acquisition, auto-retry or upgrade. Each NEW response/proof/successor route refuses before retaining a new attempt marker: count 0 for each marker, and no new response/proof/successor authority. Existing completed DATA/markers remain unchanged. Native new signing refusal is checked independently in NBN-06. Readability supplies no RPC compatibility/current admission/new approval authority. This preserves the existing valid historical format, not a new permissive decoder or a newly authorized response. |
| **NBN-06**; native production L2/L5, device L6 separately; Q-SEC-01/07/09; 18–19, 25–35, 37–40 | Directly invoke the real native new-target boundary with otherwise-valid carrier and wrong branch B AppId, bypassing shared checks. Independently observe actual new retained intent, key/SDK construction and signing boundaries. Separately invoke NEW native response and successor signing for a known incompatible retained original/definition; read an already-completed original reply. | New acquisition refuses independently **before all four new effects**: retained SDK intent, key construction, SDK construction and signing; each actual effect count is 0. Each incompatible NEW native response/successor operation refuses with 0 new signing effects; completed original replies remain readable exact DATA, not regenerated signatures. No new original/authority is claimed. Shared/test-double zero counts cannot establish these native results; genuine native/non-device production evidence and appropriate device variants are separate. No positive custody/hosting/LAN result follows from these negative cases. |

For NBN-04 the exact namespace matrix is:

| Definition AppId | Actual retained Master AppId | Requested branch | Namespace eligible |
| --- | --- | --- | --- |
| A | A | A | true, remaining guards required |
| B | A | A | false |
| A | historical incompatible value | A | false |
| historical incompatible value | same historical value | A | false |
| A | absent original | A | false |
| absent | A | A | false |

These are supplemental namespace checks mapped to original engineering gates,
not completion of those gates or any full business scenario. Controlled DATA
variants have no live network prerequisite; applicable production variants keep
N0/N1/N2 (WAN/standby absence cannot authorize incompatibility), N4 explicit
repeat/lost-response checks, and N5 restart/device lifecycle in their own layers.
No controlled repeat or reload is an actual process-restart result.

## Boundaries and unresolved public facts

Controlled shared tests may observe validation/derivation and refusal before
callbacks. An adapter that records zero native calls establishes only that
controlled route. Real retained-storage effects, original custody, native signing,
Master admission, LAN/RPC and restart need production integration. Record actual
platform/minimum OS and source/artifact revisions; Windows, macOS, Android,
iPhone and iPad obligations retain their applicable separate evidence. Non-device
production integration is tracked in #59; device execution in #63.

Unspecified facts: existing capability-code vocabulary and remaining exact-input
validation; public pending/completed historical codec/schema/fixture eligibility;
public response/proof/successor fixture eligibility; exact error-code names;
explicit owner remedy for incompatible unacquired intent;
production observability of native effect boundaries. Supply these as
requirements-only facts or genuine native fixture prerequisites. No inferred
capacity fields, authorization defaults, automatic migration or new connection
permission is allowed.

[freeze-v1.json](freeze-v1.json) binds cases, fixture values, dynamic composition rules and
expected outcomes before execution. Changes need a separately versioned
requirements-derived rationale retaining this version. Unrun, blocked, failed
and deferred checks remain distinct from PASS; no native result is published.
