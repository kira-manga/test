# Fresh target-device pairing — first-transfer requirements

**Approved first-transfer scope; expectations frozen 2 November 2026. All cases NOT RUN at freeze.**
Scope: #49 public I → original Master M → C → target T → P → M pairing and
exact-original handoff. No implementation or runtime evidence is assessed.

## Authorities and requirement sources

- R: this first-transfer workflow and the existing native binary profile listed below.
- N: `qa/pos/contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md`.
- O: `qa/pos/contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md`.
- W: `qa/pos/contracts/LOCAL-RETAINED-DEVICE-ADMISSION-WORKFLOW.md`.
- B: original `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§1, 2.1, 4.1–4.2, 5.
- Q: original `POS_TEST_AND_QUALITY_PLAN.md` §§2–5, 7, 9–11.
- A: original acceptance OWN-01/02, REL-04/07/10, CFG-02, UX-06/07.
- `OWNER-DIRECTIVE.md` and `OWNER-DEVICE-VERIFICATION.md`: independent frozen
  expectations, genuine production integration, explicit unrun gaps, central hold.

The profile below is the required contract, not a runtime verification result.
The existing wire limits are defined in `LocalDevicePairingProfileV1` and
`LocalDevicePairingProfileV2` in `core/security/commonMain`.

## Selected concrete profile — no outstanding D1–D5 decision

| Area | Required profile |
| --- | --- |
| Public artifacts | Reuse existing canonical typed native I (identity), C (challenge), P (possession response) bytes unchanged; no invented envelope, JSON reframing or signature |
| Full document byte bounds | I: **16,384**; C: **2,113,536**; P: **2,048**. Each is an independent inclusive maximum; native syntax/authority validation still applies |
| Carrier | Bounded full-data document import/export on the supported platforms; no mandatory single QR or clipboard and no invented OS API. Cancellation/partial I/O is not successful transfer |
| Native retention | Existing **4 MiB (4,194,304-byte)** native retention may refuse an otherwise syntactically valid large C within its document bound. The document maximum is not a storage-capacity guarantee |
| Timing | Master original preparation deadline: **300,000 ms**. Operation watch: **30,000 ms**. Preserve native elapsed/final-boundary/reboot/counter policies; a watch ending is not rollback, proof, closure or renewed expiry |
| Capabilities | Capability codes 0–64 exact ASCII `[A-Za-z0-9._-]` codes each 1–64 bytes. This permits zero through 64 requested codes; syntax never grants permission |
| AppId/name | Nonblank, 1–255 valid UTF-8 bytes/characters, no normalization or prohibited controls. Preserve exact spelling/bytes rather than trimming, case-folding or replacement decoding |
| Private name | Name is local/private target acquisition metadata and **absent from public I/C/P**. It is not a public association fact or a protected Master name |
| Target source | Existing target-native `prepare/open/read/acquire/recover/respond/recoverPossession`; existing known-unsigned/retirement APIs remain unchanged but their workflow implementation/tests are outside this increment |
| Master source | Actual original SDK-bound client `prepare(requestId, I)` and `prove(actualOriginal, P)`, with retained refs/native reviews. Only actual exact-original native **TARGET_PROVED** permits handoff eligibility |
| Application retention | Small durable intent metadata binds target inputs and the exact Master request before effects; native retained refs/bytes remain authoritative. No mandatory extra independently persisted UUID or duplicate large envelope is invented |

D1–D5 from the preceding unapproved draft are resolved profile details, not owner
approval blockers. The selected existing typed profile supplies the wire/native
boundary; this document does not design cryptography, retention layouts or enums.

## Required observable choreography

1. **Distinct T, explicit local input review.** M is the actual original
   operational branch Master/protected owner, never the target. T is a different
   fresh target device, never another activated Master. T explicitly reviews the
   requested branch, capabilities, AppId and private acquisition name. Caller
   branch DATA, labels, defaults, editing and refresh grant no authority/effect.
2. **Retain target input intent before effects; prepare/acquire the original.**
   Acknowledged small durable metadata binds the reviewed target-role inputs and
   action/operation identity before fresh native preparation or SDK acquisition
   effects. Failed/pending retention prevents those effects. Complete the original
   target preparation and actual target-owned official SDK acquisition before
   offering I. Do not prescribe an internal preparation/open/acquisition order
   beyond native policy. Retain/recover the exact actual original refs and native
   reviews; never borrow a Kit or trust supplied SDK strings.
3. **Export/import I; retain exact M request before preparation.** Public I uses
   N's existing V2 descriptor/domain/canonical syntax, installed facts and distinct
   native P-256 / SDK X25519 identities. M imports/reviews exact I as DATA. A separate
   explicit preparation action durably binds its original request to I, complete
   requested native admission and actual M branch/root/installation/authority
   before `prepare(requestId, I)`. Preserve the returned original C/deadline/ref.
4. **Transfer full C; complete native target review; explicit possession.**
   T reviews C's complete original public context against its retained original
   preparation/acquisition and actual native/SDK correspondence. The private name
   is shown, if appropriate, only as T's local metadata, never as a field from C
   or authenticated Master metadata. Import/review signs nothing. An explicit
   possession action with acknowledged exact original signing-intent binding
   precedes `respond`; only the original retained P is exportable as completion.
5. **Transfer P; original M alone confirms.** `prove(actualOriginal, P)` joins P
   to the original C/I/request and current required native authority/expiry. Public
   signatures, copied rows, target claims or application terminal labels cannot
   confirm TARGET_PROVED. Missing/conflicting/unavailable original source evidence
   stays unresolved/unavailable. Report actual source outcomes accurately; do not
   label exported I, retained P, capacity refusal or watch timeout as admission.
6. **Handoff, not dispatch.** Only matching actual native TARGET_PROVED makes
   that same retained original eligible for W's separate workflow. Transfer,
   restoration, proof success and retained review cause zero head approval and
   zero admission. Fresh named-head approval and admission remain separate explicit
   actions under W/O; this contract neither revises nor executes their frozen cases.
7. **Recover existing originals only.** Lost/throwing/cancelled replies at each
   effect, busy/lock/Back/account switch/restart and missing public/journal records
   preserve exact original inputs/refs/uncertainty. Use existing-only native
   read/recovery/re-export, not another preparation, acquisition, proof attempt or
   uncertain signing. Exact completed I/C/P re-export is read-only and byte-identical.
   This increment offers no known-unsigned continuation/retirement action. After
   uncertainty or expiry, users remain recovery-blocked for new effects; existing
   read/re-export is not permission to sign again. Original IDs and the original
   deadline do not change.
8. **Refusal/unknown cleanup remain honest.** Native capacity refusal is not
   successful proof and never creates a replacement. If actual SDK reconstruction
   differs from the retained original, refuse before trusted use, close only its
   owned resources and preserve the original. An unknown close is unresolved, not
   confirmed closure, released ownership or recovered identity. Never borrow/adopt
   another Kit or turn cleanup into fresh acquisition.
9. **Master timing remains Master authority.** T never compares M's elapsed
   expiry against T's wall/elapsed clock. Native M expiry/current authority gates
   protected advancement, including final admission under O. A 30,000-ms watch,
   target clock jump/reboot, restart or retry cannot renew the 300,000-ms original
   deadline. Missing authoritative outcome has no target-time fallback.

## Original binding and observations

Fixtures in `../designs/fresh-device-pairing-workflow/fixtures.json` are fixed **synthetic logical correlations**, not
production fields, authenticated identities, native wire bytes or signatures.
Public binding covers original scope, M root/installation/authority, target native
device/key/revision zero, preparation/acquisition, installed facts, actual SDK
AppId/PeerId/fingerprint/canonical QR, requested capabilities, action/request and
original challenge/deadline. The private target name belongs only to the retained
local acquisition inputs. Equal labels/AppId never join different native/SDK
originals. Exact native canonical bytes, not re-created display tuples, transfer.

[Frozen cases](../designs/fresh-device-pairing-workflow/cases.md) specify 12 independent cases. Observe acknowledged intent ordering,
exact byte transfer, original source/ref reviews, effect/signing attempts,
existing-only recovery, close uncertainty and unintended calls. A thrown/lost
effectful invocation still counts as attempted; UI labels do not supply its result.
All FDPW cases stop at handoff: implicit head/admission, second Master, employee
session, private RPC, business, stock and money effects are zero.

## Verification limits

Known-unsigned retirement/explicit continuation remains separate unfinished #49
work, not an acceptance case or an implemented/tested feature of this increment.
Future requirements must preserve actual exact-original native unsigned eligibility,
full review, explicit intent/action, original IDs/deadline and no uncertain signing;
they require separate independent design/freeze before implementation/execution.
This transfer workflow does not claim complete #49 or local readiness.

Only document/JSON consistency may be checked at this design stage. Controlled
application ports can later establish choreography/binding/refusal controls, not
native custody, actual Kit correspondence, real retention/SQLite durability,
protected history, signature verification, Master authority or settlement.
Required genuine non-device integration is #59; installed lifecycle/SDK/document
variants on Windows/macOS/Android/iPhone/iPad are #63; owner acceptance is #61.
Record actual adapter/OS/device prerequisites there. None is run or passed here.
O names Android API24/API31+ runtime profiles; this contract establishes neither
adapter nor SDK availability/qualification at those minima. Windows/macOS and
iPhone/iPad minimum OS/architecture support is likewise unqualified here and must
come from actual compatible official native/SDK/document adapters, not this contract.
Use synthetic local data, offline N0/N1/N2 controls and relevant N4/N5 faults;
no real remote service or central work is authorized. No RPC/new-device
authentication, borrowed Kit, upstream #540 work or maintained SDK fork is added.
