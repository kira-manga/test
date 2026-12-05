# Frozen cases — stock-transfer RPC workflow

Version `stock-transfer-rpc-workflow-v1`; freeze state FROZEN at `2026-11-04T08:40:51Z`.
Every case and variant
starts NOT RUN. Source aliases and the exact section map are in README.md.
Fixture fields are descriptive acceptance data, not an invented wire schema.
Wire requests must use unchanged existing public carriers and identities.

## Common execution rules

Reset the complete synthetic fixture independently before each variant. Save the
initial committed stock/value, transfer-history, original-operation, audit and
outbox cut. For a failed business operation, assert **zero stock, carrying-value,
transfer/business and committed-success effects** attributable to it. Safe refusal
audit and typed error details follow original production rules; no invented count
of refusal audit entries is imposed. Existing unrelated history remains intact.

Successful transfers conserve total original quantity/value and preserve source
SKU, exact position revision, lot, company-owned custody, selected qualified
serial, unit, reason and original actor/device/branch/operation/key/body/profile.
Read results are authorized projections, never grounds for broadening authority.
Read refusal/malformed input must be distinguishable from a valid empty result.

Supporting groups are L0/L1 contract/navigation checks. Label all such evidence
SUPPORT ONLY even when it passes. Production groups are complete L2/L3/L4/L5
paths: actual production storage, original Master/selected Client, authentic
employee/session/admission and protected original intent-journal custody. Read
durable state through an independent fresh connection or authorized ledger view;
command replies and mocked call counts alone are insufficient. Compare published
identities and retained bytes to the existing authoritative public baseline.

For each production group run applicable protected same-device and selected-
Client adapters. Use every agreed platform role per Q §4.3 and README.md's minimum
OS rule. Native L4/L6 runs cover installed Windows/macOS, Android, physical iPhone
and iPad; keep deferred runtime entries separate from required non-device L2/L3
results. Arabic/RTL and English/LTR apply to UI cases. No central substitute runs.

## ST-RPC-GS1 — closed attachment support

### ST-RPC-S01 — fixed profile, procedures, Transfer-only execute and compatibility

Sources: W “Fixed selection and existing identities”; B §5.1, §6, §10; T §8;
Q-SEC-07, Q-NAV-01, Q-RES-13. Fixtures: F-ST-RPC-BASE, F-ST-RPC-WIRE.
Layer/profile: L0/L1 support; deterministic N4/N7 input probes; platform-neutral.

Actions: select trusted STOCK_TRANSFERS composition; invoke the three exact
version-1 procedure names with their appropriate unchanged carriers. Submit the
valid `stock.normalized.write/2` Transfer. Separately alter/request another profile,
use a legacy transfer command, present any actual valid non-Transfer body under
the same normalized key, use the wrong procedure/carrier/version, and exercise
the malformed/boundary input recipes. Repeat the existing public supplier,
warehouse/report identity and retained-format baseline checks.

Expected: only `pos.stock-transfer.read/1`, `pos.stock-transfer.execute/1` and
`pos.stock-transfer.lookup/1` serve their fixed roles. Input cannot select or widen
the profile. Execute admits only the normalized Transfer and a company-owned
RELEASED source; denied bodies/legacy keys do not reach business execution through
this attachment. NeverReinvoke and bounded original carriers remain unchanged.
Existing routes, normalized command identity and retained formats compare exactly
to their existing public baseline. No malformed request is successful or widens
scope. A support probe proves selection only, not native registration or security.

### ST-RPC-S02 — read allowlist and warehouse-only configuration

Sources: W “Fixed selection and existing identities”; CFG-06; B §6; C §2;
Q-SEC-07. Fixtures: F-ST-RPC-BASE, F-ST-RPC-READ, F-ST-RPC-WIRE.
Layer/profile: L0/L1 support; N4 malformed reads; platform-neutral.

Actions: exercise each allowed read family using existing public keys: stock item,
quantity, exact position, separately authorized cost, transfer detail and transfer
cost, normalized profile and value history. Query configuration for warehouses.
Attempt every actual non-warehouse configuration category and one unrelated valid
read route under this attachment. Request the missing SKU, then malformed IDs,
truncated/oversized input and incompatible carriers.

Expected: only the expressly listed read families are admitted. Configuration is
restricted to warehouses and returns no users, supplier, policy, company or report
data. An unavailable item is unavailable/missing, not an invented zero balance.
Malformed/refused reads are failures, not successful empty lists. Quantity-only
access exposes no cost/value/margin/transfer-cost data. Authorized cost reads
remain subject to their own grant. No read or refusal changes business state.

## ST-RPC-GS2 — retained-intent support

### ST-RPC-S03 — original identity, custody and uncertainty

Sources: W “Original recovery and custody”; OWN-02, REL-04, UX-06;
B §2.1, §4.2, §5.1–§5.3; T §8; Q-SEC-04, Q-RES-02, Q-NAV-07.
Fixtures: F-ST-RPC-BASE, F-ST-RPC-INTENT, F-ST-RPC-FAULT.
Layer/profile: L1 support; N3/N4/N5 deterministic fault events; platform-neutral.

Actions: review and durably retain the original normalized intent before allowing
dispatch. Inject failure before that save; separately lose the reply, cancel
waiting, fail post-reply retention, recreate the UI and reconnect to the same
original Master. Recover using the original identity. Attempt adoption by another
actor, another device for the same actor, and a successor with matching visible
coordinates but no original authenticated journal custody. Change body, revision,
key, operation or profile under the retained retry.

Expected: no dispatch precedes the exact durable save. Loss/cancellation/failed
retention/recreation preserves unresolved original identity and uncertainty.
Recovery neither creates a replacement Transfer nor silently treats the same
retained operation as fresh. Lookup prepares/proposes/replays no business work.
Adoption or identity mismatch refuses without disclosure or business effects.
Device transport authentication alone cannot authenticate journal custody. Legitimate
restart with original custody is distinct from a newly created successor.

### ST-RPC-S04 — displayed terminal result clears only after matching durable ACK

Sources: W “Original recovery and custody”; CFG-07; B §5.3; C §2;
Q-RES-02, Q-NAV-03, Q-NAV-07. Fixtures: F-ST-RPC-INTENT, F-ST-RPC-FAULT.
Layer/profile: L1 support; N4/N5 retention/ACK events; platform-neutral.

Actions: recover and retain the original terminal result, display it, then send
its matching ACK and confirm durable matching completion. Independently try wrong
operation/profile/result identity, notification ACK, unknown/non-terminal result,
failed terminal retention, failed ACK storage, lost ACK reply and duplicate ACK.

Expected: only the displayed genuinely retained terminal result clears after
matching durable ACK is known. All nonmatching, unretained, nonterminal or uncertain
ACK paths preserve the original unresolved/display state as applicable; a lost
reply requires resolution of that same ACK, not presumed success. Duplicate
matching ACK adds no business effect. Notification ACK grants no authority and
cannot clear transfer custody. Stock/value/required history and other unresolved
operations remain intact. This case adds no permission-removal policy for ACK.

## ST-RPC-GS3 — shared inventory workflow support

### ST-RPC-S05 — exact position, active destination, editor and immutable review

Sources: W “Business and current Master authority”; STK-04, STK-05, CAT-05;
B §2.1, §4.5; O §8, §11; Q-NAV-01, Q-NAV-03–Q-NAV-07;
Q-UX-01–Q-UX-05. Fixtures: F-ST-RPC-BASE, F-ST-RPC-INPUT, F-ST-RPC-UI.
Layer/profile: L1 navigation/editor support; N3/N7 events; Arabic/RTL and English/LTR.

Actions: Inventory item → exact current source position → active destination →
exact quantity/reason → immutable review. Inspect destination candidates. Edit
before dispatch and inspect the new review; attempt stale/duplicate callbacks
after retained submission. Exercise clean/dirty/review/unknown/result Back,
tab/toolbar/Desktop key/Android Back/iOS gesture input recipes, account switch,
recreation and destination invalidation. Request a missing item directly.

Expected: destination candidates contain only active warehouses in B1 and exclude
W1; the exact valid set is W2 and W4. Source, inactive W3, B2 W5 and C2 W6 are
unselectable; direct-ID input cannot bypass validation. The reviewed quantity,
reason and original exact source revision are immutable for submission/recovery.
Later edits or callbacks cannot rewrite retained intent, repeat submit or retag
its actor. Invalid quantity/position/destination has no effects and actionable
safe feedback. Back/account switch/recreation protects pending intent and private
state; an unavailable item never shows a fictional zero balance. Native gestures
and installed UI correctness remain production/runtime obligations.

### ST-RPC-S06 — separate quantity/cost and original-result disclosure grants

Sources: W “Fixed selection and existing identities”, “Original recovery and
custody”; CFG-05, CFG-06; B §6; C §2; Q-SEC-06, Q-NAV-07.
Fixtures: F-ST-RPC-BASE, F-ST-RPC-AUTH, F-ST-RPC-READ.
Layer/profile: L1 disclosure support; N7 activation events; both UI languages.

Actions: as E1 with quantity/execute/recovery but no cost, read item/positions,
review, recover the original result and refresh quantities. Attempt cost, value
history/transfer-cost fields and alternate direct IDs. Use separately cost-
authorized E4 for independent permitted cost reads. For E1 independently remove
execute only, original-source quantity-read only, and original-result recovery
only; activate each change and inspect retained-result disclosure.

Expected: quantity permission alone exposes no costs/value/margins or exports.
Permitted costs are obtained separately and never derived from unauthorized result
fields. With exact original custody plus current source-SKU quantity and recovery,
Lookup may disclose the authorized original terminal projection even after fresh
execute is removed; it needs no new proposal. Removing either required read or
recovery grant prevents retained-result disclosure. E4's cost access does not
adopt E1's pending operation. Activation clears/invalidates sensitive cached views
under original policy and leaves committed effects unchanged. ACK authorization
after grant removal remains the bounded uncertainty in README.md.

## ST-RPC-GP1 — whole production attachment transfer

### ST-RPC-P01 — complete transfer, narrow refusals and refreshed projections

Sources: W business/recovery headings; STK-04, STK-05, STK-06, PUR-13, CFG-06;
B §2.1, §4.5, §5.2, §6; O §11; Q-DB-03, Q-SEC-02, Q-SEC-07.
Fixtures: F-ST-RPC-BASE, F-ST-RPC-AUTH, F-ST-RPC-INPUT, F-ST-RPC-WIRE.
Layers/profiles: complete L2/L3/L4/L5; protected local and real selected-Client
RPC; N1/N2 and N4/N7 stale/invalid variants; required platform roles and both UI
languages. Preserve wider inventory expectations by the earlier freeze link.

Actions: with existing normalized storage, complete Inventory → exact source →
active destination → quantity/reason → immutable review → durable original
submission → retained result Lookup → matching durable ACK → refreshed quantity.
Read authorized cost and ledger/result/audit/outbox independently from durable
storage. Reset for the small input/body refusal set: quantity, exact revision,
destination, company-owned RELEASED source and non-Transfer/legacy body exclusions.
Exercise UI and direct public requests; repeat the original accepted delivery.

Expected: W1 12.500 kg/value 10000 minor becomes 10.000/8000; W2 2.500/3000
becomes 5.000/5000. Transfer is exactly 2.500 kg and 2000 minor; total remains
15.000 kg and 13000 minor. Source average remains 8 EGP/kg; destination average
is 10 EGP/kg. Original lot/custody/unit/reason and stable operation/effects survive.
Stock, result, audit and outbox commit durably and atomically before success.
Duplicate original delivery adds no duplicate effects. E1 sees authorized quantity/
result without costs; E4 separately verifies costs. ACK clears only the matching
retained display and adds no stock. Listed refusals have zero business effects,
no silent rounding, source/revision substitution or broader body acceptance.
No WAN/standby dependency exists. Wider lot/serial, availability, cost/residual,
concurrency and transfer cases remain mandatory in the preserved earlier freeze.

## ST-RPC-GP2 — whole production authority, custody and disclosure

### ST-RPC-P02 — current Master checks and original-result recovery

Sources: W “Business and current Master authority”, clarified “Original recovery
and custody”; OWN-01, OWN-02, CFG-05, CFG-06, CFG-07;
B §4.2, §5.1–§5.4, §6; C §2; T §8;
Q-SEC-01, Q-SEC-04, Q-SEC-06, Q-SEC-07, Q-SEC-09, Q-RES-01.
Fixtures: F-ST-RPC-BASE, F-ST-RPC-AUTH, F-ST-RPC-INTENT.
Layers/profiles: complete L2/L3/L4/L5 real adapters; N1/N2/N3/N4/N7;
required platform roles, both languages on UI runs.

Actions: establish the original E1 retained/committed intent through P01. Probe
read/execute/lookup using every frozen wrong-session/device/actor/scope/custody
variant. Authenticate legitimate transport with wrong original journal custody.
Use deterministic barriers for revocation before execution and at business commit.
Then separately commit P01, lose its reply and activate each disclosure-grant
variant. Lookup the exact original result without preparing new business work.
Activate cost removal with a sensitive view/subscription open; try stale Client
grants, alternate endpoints and notification ACK. Inspect serialized fields,
UI/cache state and independent durable records.

Expected: actual Master independently checks current employee, session, device,
policy and scope. Unauthorized work has zero effects and no private result/cost
leakage. Visible IDs, another actor/device, a same-coordinate successor or admitted
transport alone do not confer original journal custody or result adoption. If
revocation wins the commit cut, fresh transfer has zero effects; if valid commit
wins, exactly P01 remains committed and cannot be undone/replaced by revocation.
After activation every protected boundary uses current state. Execute-only removal
with exact original E1 custody and current source-SKU quantity plus recovery grants
permits the authorized retained result without mutation permission or a proposal.
Removing either required read or recovery prevents disclosure without erasing or
reexecuting effects. Cost removal denies/filter costs on direct reads/subscriptions/
cached views. Grant removal implies no automatic result clearance or ACK entitlement.
No central service is used; the protected local adapter has the same authority.

## ST-RPC-GP3 — whole production uncertainty, restart and ACK

### ST-RPC-P03 — original durable recovery and all-or-none boundaries

Sources: W “Original recovery and custody”; STK-06, REL-03, REL-04, REL-08,
REL-10, UX-06; B §2.1, §5.1–§5.3, §7; T §8;
Q-DB-03, Q-DB-04, Q-DB-06, Q-RES-02, Q-RES-04, Q-NAV-07.
Fixtures: F-ST-RPC-BASE, F-ST-RPC-INTENT, F-ST-RPC-FAULT.
Layers/profiles: complete L2/L3/L4/L5; genuine durable original Client journal,
Master and real RPC; N3/N4/N5. Actual power/device shutdown/native lifecycle
remain separate L6 records. Broader original concurrency/recovery obligations
stay mandatory by reference to the earlier transfer freeze.

Actions: run each frozen fault boundary in the complete attachment path: failed
pre-dispatch intent save; Master stock/result/audit/outbox/commit; lost request or
postcommit reply; Client terminal retention; matching ACK persistence/reply. For
postcommit loss, cancel waiting, Back, reconnect and actually terminate/restart
original Client and Master. Reauthenticate to the same original identities and
custody despite a changed transport incarnation. Lookup before further work;
recover and durably ACK the same result. Repeat original delivery and reject
changed body/key/profile under its retained identity. Read all independent ledger
components from fresh durable connections/reopened processes.

Expected: failed intent save dispatches nothing. A precommit abort has zero
business effects and no false success. A committed Transfer includes exactly P01
plus original result, audit and outbox before success; no partial required set.
Lost replies/cancellation/Back/restart/failed retention preserve original identity
and explicit uncertainty, never replacement, rollback or fresh Transfer. Legitimate
original custody and current disclosure grants recover P01; Lookup neither
prepares nor replays business work. Before-commit unresolved/not-recorded status
does not assert terminal success/rejection; only the same original intent may be
safely resubmitted. Duplicate original delivery adds no effects; identity/content
mismatch refuses. Failed result retention/ACK persistence/lost ACK reply never
claims genuinely retained/cleared success. Only known matching durable ACK clears
the matching displayed terminal result and adds no stock/value/business effects.
Actual process/durable restart is mandatory, not scheduler recreation. No failure
initializes missing storage, falls back to legacy or deletes unresolved evidence.

## ST-RPC-GP4 — production absence and unchanged compatibility

### ST-RPC-P04 — absent normalized authority, no fallback, legacy unchanged

Sources: W “Fixed selection and existing identities”, “Verification limits”;
REL-08; B §10; T §8; Q-RES-13, Q-SEC-07.
Fixtures: F-ST-RPC-BASE, F-ST-RPC-WIRE, F-ST-RPC-ABSENT.
Layers/profiles: L2/L3/L4 production composition/storage; both adapters; N1/N2/N5.

Actions: attempt the complete attachment workflow with genuinely absent normalized-
storage authority; directly request supported reads/execute/lookup, malformed
requests and legacy/non-Transfer bodies. Restart and repeat with original intent.
In a separate intact legacy fixture, run unchanged public supplier/warehouse/report
read/route and legacy retained-format baseline checks through their own routes.

Expected: normalized authority stays unavailable. No zero-stock fabrication,
automatic schema/authority initialization, adoption, legacy Transfer fallback or
business write occurs. Read refusal remains distinguishable from empty success.
Original unresolved intent is preserved as applicable. Existing legacy public
identities/carriers/retained bytes remain unchanged and their own authorized
workflows retain original expected behavior. This attachment never executes them.
If authoritative legacy baseline inputs are missing, record that exact gap rather
than inventing compatible identities or a passing legacy workflow.
