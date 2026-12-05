# Catalog successor and restart cases — candidate 1

Every case and every variant below has status `NOT_RUN`. Inputs and expected
states are defined in `fixtures.json`; source IDs resolve in `sources.json`.
These are semantic observable contracts, not procedure names or database schema.

## Shared setup and observations

Use the synthetic company, branch, admitted devices and separate identities in
`F-CSR-BASE`. The company head creates approved originals through the real native
owner. A current admitted branch employee/session separately holds activation
permission; signature approval is not employee/session/device authorization.
Use current real Master policy even when the Client retains a stale policy or
misses its notification. Known complete empty original history is a legitimate
bootstrap precondition; missing/unavailable history is a different state.

`P1` and `P2` retain the same exact SKU/product IDs, SKU code `000012`, barcodes,
base/source IDs, QUANTITY tracking, RETAIL fulfillment, scales, flags and unit
definitions. Only publication ID, increasing catalog/SKU revisions, conversion
version/rate and the semantic standard price differ. The existing predecessor
for `P2` is `P1`. Do not give the same conversion version a different rate.

Before and after a mutation, observe from an independently opened committed-state
connection/projection: active publication and exact definitions/conversion/price,
activated history, immutable native original outputs, operation result/actor,
receiving and sales documents, on-hand/reserved/available quantity, stock value,
collections and physical cash. Inspect durable audit and downstream identities
where present; do not claim success only from the command response. After a
restart, dispose of the old runtime/connection and reconnect with current trust.

The fixture's composite sales flows assign different stable IDs to applicable
state-changing phases. A quote/lock, collection and finalization cannot reuse
one operation ID for different payloads. If a real public command combines those
stages atomically, its final commit ID applies to that command and unused phase
IDs produce no operation. The active publication expectation is scoped to the
target SKU; unrelated catalog entries stay intact.

For every rejected operation, apply `ORACLE-NO-EFFECT` from the fixture. The
active catalog and all stock/money/document values equal the stated baseline.
No implicit native signing/retry, price replacement, unit reclassification,
historical rewriting, duplicate issue/receipt, new sale or payment is permitted.
Safe original rejection/audit bookkeeping is permitted. A rejected request's
safe error must not expose another tenant's records. Full history faults do not
authorize empty-registry fallback or destructive restoration.

Use deterministic barriers at observable receive/validate/commit/response
boundaries, bounded timeouts and saved schedules, not sleeps or retry-until-green.
At an unspecified crash cut the allowed states are exactly all-before or
all-after; a deliberately selected before/after cut has the single state named
by the case. If an executor cannot select a required cut through a real supported
boundary, record that variant as blocked rather than claiming a weaker pass.

## CSR-001 — valid higher successor retains exact authority

Status: `NOT_RUN`. Layers: L2/L3/L4. Profiles: local N1/N2 and N7.
Sources: S-OWNER, S-CATALOG §6, S-PUBLIC “Signed definitions and compatible
values” / “Authoritative admission and immutable history”; CAT-02/03/08/09.

Start at `S0`. Obtain current complete native and durable activated history.
Create original `O1` for `P1`; activate it using `A1`. Assert
`S1-ACTIVATED`: exactly `P1` is active; conversion version 1 is `12/1`; price is
EGP `3.25`; unit IDs/codes/dimensions/scales and all identity/flags are exact;
stock is zero and physical cash is `10000` minor units. Original `O1` is native,
authenticated and immutable.

Complete `RECEIVE-1` and `SALE-1` to establish `S1-BUSINESS`. Obtain native approved
original `O2` for `P2`, then activate `A2` with predecessor `P1`. Assert
`S2-ACTIVATED`: exactly `P2` is active; rate is canonical `10/1` at conversion
version 2; price is exactly EGP `4.10`; unit definitions, immutable SKU identity
and flags remain exact. Both `O1` and `O2` and both activated versions remain
retained. Activation itself changes no quantity, value, collections or cash:
stock `12`, value `2400`, sales/collections `3900`, cash `13900` minor units.
`RECEIVE-1` still records `24` base units and `SALE-1` still records `12` base
units at EGP `39.00`, with original actors and conversion version 1.

## CSR-002 — new documents use version 2; old receipts survive restart

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: local N1/N2, N4/N5.
Sources: S-ACCEPT CAT-02, STK-05/06, REL-04; S-CATALOG §§3/6;
S-BLUEPRINT §§2.1/4.3; S-QUALITY §§2/5/6.

From `S2-ACTIVATED`, receive `RECEIVE-2` (two cartons at EGP `20.00` per carton)
using version 2, then sell `SALE-2` (one carton) using the current version 2 and
price. Assert `S2-BUSINESS`: receive quantity `20`; new sale quantity `10`,
payable/net/collected `4100`, tax/discount/charge `0` minor units; no change;
on-hand/available `22`, reserved `0`, stock value `4400`; cumulative
sales/collections `8000` and physical cash `18000` minor units.

Restart the Master and native owner, reconnect with current authorized sessions,
re-establish current complete history and inspect with a fresh connection.
Assert the same `S2-BUSINESS` and exact old receiving/sale snapshots: `24`/`12`
base units, costs `4800`/`2400`, sale `3900`, conversion version 1 and price
`3.25`. `O1`/`O2` proposal bytes, action/key IDs and signatures equal their original
captured values. There are exactly two business receiving effects and two sale
effects, not an additional effect caused by reopening.

Repeat with duplicated receiving/sale responses and original operation retries
after the restart. Counts and all values remain `S2-BUSINESS`; original source,
issue, document, collector and operation identities are recovered.

## CSR-003 — a locked original quote is not silently reinterpreted

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: local N1/N2, N4/N5/N7.
Sources: S-ACCEPT TAX-03, RET-09, REL-04; S-CATALOG §§3/5/6;
S-QUALITY §2 invariant 5 and §6.

Start at `S1-RECEIVED`. Quote and enter collection for one carton under `P1`,
creating `LOCKED-OLD`: quantity `12`, price `3.25`, payable `3900`, reservation
`12`, conversion version 1 and original quote actor. Before collecting, activate
`P2`, then restart. Recover this same locked operation with permitted current
authorization. It remains `12` base units / `3900` payable; it is not converted
to ten units or repriced to `4100`, `3250` or `4920`.

Collect exactly `3900` cash and finalize once: on-hand/available `12`, reserved
`0`, value `2400`, cash `13900`. A new line created after `P2` activation uses
version 2: one carton is `10` base units at EGP `4.10`, payable `4100`. Finalizing
that new sale once leaves on-hand `2`, value `400`, cumulative sales/collections
`8000`, cash `18000`. The old lock/receipt retains its original promise and
conversion; no current-price read can rewrite it. This specifies retention, not
a return workflow or an uncommitted-order repricing policy.

## CSR-004 — quote and successor activation observe one consistent history

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N4/N7, local N2.
Sources: S-PUBLIC “Authoritative admission and immutable history”;
S-QUALITY §5 concurrent delivery, Q-RES-01; S-ACCEPT CAT-03/STK-05.

At `S1-RECEIVED`, race a fresh authoritative one-carton quote with valid `A2`.
Force each serial order separately, then the simultaneous schedule. A quote
before the activation cut is exactly `QUOTE-P1`: version 1, `12/1`, quantity
`12`, unit price `3.25`, payable `3900`. A quote after the cut is exactly
`QUOTE-P2`: version 2, `10/1`, quantity `10`, unit price `4.10`, payable `4100`.
The simultaneous quote matches one complete allowed row. Mixed rows are invalid:
`12 × 4.10 = 49.20` and `10 × 3.25 = 32.50` EGP are explicit forbidden totals.
Quoting/activation alone changes no stock or money.

After `P2` is durably active, a fresh new-line request for one carton and barcode
`000000000012` receives `QUOTE-P2`, even if the Client missed the activation and
still displays the old cache. A request explicitly bound to stale predecessor
`P1` must fail with a safe stale-version conflict; it cannot finalize a new line
from Client-supplied old rate/price. Preserve all leading zeros.

## CSR-005 — duplicate successor and older activation recover without rollback

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N4/N5, local N1/N2.
Sources: S-OWNER; S-QUALITY §2 invariant 3, §5, Q-RES-02;
S-ACCEPT REL-04/TAX-01; S-PUBLIC “Verification boundaries”.

At `S2-BUSINESS`, restart, then retry exact original `A2` and `A1` identities and
payloads through currently authorized sessions, with different transport request
IDs. Each returns/recovers its original committed result and actor. `A1`'s old
result describes its original `P1` activation; a separate current catalog read
still returns `P2`. There remains one effect for each original activation and
no second native original/signature, receipt, issue or payment. Every business
value stays `S2-BUSINESS`.

Race two exact `A2` retries over separate admitted Clients and run the same-device
adapter variant. Both recover the one stored outcome. A *fresh* operation that
tries to activate predecessor `P1` after `P2` is active is the stale-version case
in CSR-015; it must not be confused with recovery of the original `A1`.

## CSR-006 — changed payload cannot reuse an original operation across restart

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N4/N5.
Sources: S-QUALITY §2 invariant 3, Q-RES-02;
S-BLUEPRINT §§2.1/5.1/5.4; S-PUBLIC “Verification boundaries”.

From `S2-ACTIVATED`, restart, then submit original `A2` with one independently
varied semantic field: price `4.11`, rate `11/1`, different publication ID,
different target/predecessor or different originating employee. Use
`V-PAYLOAD-*`, one at a time. Reject the mismatch; where the same authorized actor
retains the operation ID with changed content, the stable family is
`OPERATION_PAYLOAD_MISMATCH`. A wrong actor receives only a safe authorized error,
not another actor's result. The original `A2` result and all values remain
`S2-ACTIVATED`. An exact retry by the original currently authorized actor still
recovers the original result; a payload mismatch cannot poison it.

## CSR-007 — activation committed before lost response survives restart

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: N3/N4/N5, local N2.
Sources: S-ACCEPT REL-04, UX-06; S-QUALITY Q-DB-03/04, Q-RES-02/09;
S-PUBLIC “Verification boundaries” / “Read-only native snapshot boundary”.

At `S1-BUSINESS`, obtain `O2` and the current complete history. Persist original
`A2` identity/payload before sending. Commit `A2` at the Master, drop its response,
then terminate/reopen the Master and native owner before any retry. The Client
holds an unknown outcome with the original identity, not a new activation or
signing request. Current owner snapshot is initially unavailable until the owner
has actually re-established a current completed view; a previously held object
cannot authorize fresh activation.

Using permitted current trust, query/retry only the original `A2`. Recover
`COMMITTED` with the original publication/actor/result and assert
`S2-ACTIVATED`. All originals and activated history survive. Recovery performs
no second native signing operation and no second activation/business effect.
Run lost-response-only, Master-restart, native-owner-restart and both-restart
variants separately; do not roll them up before all required variants execute.

## CSR-008 — interruption before activation commit has no business effect

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N4/N5.
Sources: S-ACCEPT REL-10; S-QUALITY Q-DB-03/06, §5 failure before commit;
S-PUBLIC “Verification boundaries”.

At `S1-BUSINESS` with approved `O2`, select each supported pre-commit failure cut:
storage unavailable, write failure, process termination, cancellation before the
durable commit, or truncated request before accepted parsing. Observe from a
fresh runtime that `P1` remains active and all quantities/money/documents equal
`S1-BUSINESS`; no success is reported. The client may have an explicit unknown
outcome if its transport cannot distinguish rejection; lookup must not invent a
committed effect. A known rejected operation remains rejected. For a provably
not-recorded original, retry that same identity/payload only after current
history/authorization are available; if it commits then assert exactly
`S2-ACTIVATED` and one activation effect. Do not silently replace a durable
rejected operation with a new identity to make this test pass.

## CSR-009 — native original lost response and pre-activation restart

Status: `NOT_RUN`. Layers: L3/L5. Profiles: N3/N4/N5/N7, local N2.
Sources: S-OWNER; S-PUBLIC “Read-only native snapshot boundary” /
“Authoritative admission and immutable history” / “Verification boundaries”;
S-QUALITY §5/Q-RES-02.

At `S1-BUSINESS`, retain the original native request identity for `O2`. Select a
native completion cut after the real original is committed but before its
response arrives, then restart the native owner and Master before branch
activation. A read-only snapshot lookup never signs, retries, creates another
original or activates `P2`. Recover the original native result using its real
supported original-recovery path, with the same original request identity.
`O2`'s exact proposal/action/key/signature is recovered once, and `O1` is unchanged.

Until real native recovery/refresh establishes a current completed snapshot with
all required originals and no unresolved intent, `A2-HISTORY-PROBE` is denied with
`ORACLE-NO-EFFECT(S1-BUSINESS)`. Once original recovery is complete, the complete
snapshot includes original `O1` and `O2`; valid `A2` produces exactly
`S2-ACTIVATED`. The original native request identity is unchanged; the definitely
rejected admission probe is not silently reused as the later successful
activation. A native intent that remains genuinely unresolved is the held
variant: snapshot unavailable, activation denied, no automatic re-signing or
implicit owner decision. Exact native recovery procedure names are U-HISTORY-01;
an unavailable real binding is blocked, never a fake native-owner pass.

## CSR-010 — missing/unavailable history and stale completeness fail closed

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N5/N7, local N2.
Sources: S-PUBLIC “Authoritative admission and immutable history” /
“Read-only native snapshot boundary”; S-QUALITY §2 invariants 8/11;
S-ACCEPT CAT-08.

Use each `H-UNAVAILABLE-*` variant: initial snapshot absent, original ledger
absent/unavailable, failed owner refresh, unresolved native signing intent, or
previously captured complete snapshot held across a failed refresh/restart.
For initial admission use `S0` and `A1`; for successor admission use
`S1-BUSINESS` and `A2` with `O2` already approved. A signature, Client-supplied
snapshot or stale remembered completeness bit does not authorize admission.
Fresh activation is rejected; initial state stays `S0`, or predecessor state
stays `S1-BUSINESS`. History unavailable is not a complete empty registry.

Native snapshot read returns unavailable under the stated conditions and creates
no signing/retry/activation. After a healthy refresh genuinely restores the
complete original/activated histories, a new valid request may succeed under
current permission. Do not turn an earlier stable rejection into a commit under
its old operation identity. This case asserts admission safety, not an invented
policy that all reads or previously posted business operations must stop.

## CSR-011 — missing or truncated history cannot admit the successor

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N5/N7.
Sources: S-PUBLIC “Authoritative admission and immutable history”;
S-QUALITY Q-DB-02/06, Q-RES-08/09; S-ACCEPT CAT-02/08, REL-10.

At `S1-BUSINESS` with `O2` approved, use distinct isolated synthetic fault copies:
native history missing original `O1`; original content/signature truncated;
durable activated history missing `P1`; activated-history read unavailable;
or current active `P1` present while the retained predecessor evidence is
uncertain. Never alter retained real project evidence. Select the real native
storage/read and Master-history boundary, not a Client-created snapshot.

New `A2` must fail safely. `P1` and its retained documents/stock/money are not
reset, rewritten or promoted to `P2`. Any available result must disclose the
missing/conflicting dependency safely rather than claiming a complete registry.
Repair/recovery uses preserved synthetic original evidence and rechecks current
completeness; it does not fabricate `P1`'s original values or consume archived
patches. Missing/uncertain history is never a passing successor/restart result.

## CSR-012 — history conflicts cannot change unit meaning

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N7, local N2.
Sources: S-PUBLIC “Signed definitions and compatible values” /
“Authoritative admission and immutable history”; S-ACCEPT CAT-03/08;
S-CATALOG §6.

From `S1-BUSINESS`, independently use `V-UNIT-*`: existing unit ID with changed
dimension, changed maximumScale, changed exact code; new ID reusing an existing
normalized code; or conflicting authenticated native original history versus
durable activated history. The company-head approval is authentic but cannot
grant meaning redefinition. Validate definitions against one current complete
history at activation. Reject every conflicting candidate and retain
`S1-BUSINESS` exactly, including original unit definitions and legacy documents.

For the authenticated-history conflict fixture, the extra original is produced
by the real native owner and retained without branch activation. If the native
owner itself refuses its creation, preserve that observable refusal and record
the downstream fixture unavailable; do not replace it with an employee-made
“trusted” snapshot or claim the Master conflict experiment executed.

The valid unchanged definitions in `P2` are the positive control in CSR-001.
Equal-looking text, numeric interpretations or guessed label dimensions cannot
repair a conflict. Rejection must not mutate stock/money or invalidate a healthy
previous catalog merely to accommodate the attempted definition.

Repeat the authenticated-history conflict with a saved concurrent schedule:
pause `A2` after its earlier history observation, then complete the native
conflicting original/current history before the serialized activation cut.
`A2` must reject with `S1-BUSINESS`; old observed completeness cannot authorize
the new activation. In the reverse order, a previously committed `A2` stays
`S2-ACTIVATED` and its original result/documents are not rewritten; a subsequent
new definition-dependent admission must reject the now-conflicting history.
The conflict fixture's native-creation availability rule above still applies.

## CSR-013 — old conversion version cannot acquire a new rate or binding

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N7/N4.
Sources: S-PUBLIC “Signed definitions and compatible values” /
“Authoritative admission and immutable history”; S-ACCEPT CAT-02/03;
S-BLUEPRINT §4.3.

At `S1-BUSINESS`, submit approved candidates `V-CONVERSION-*`, one at a time:
conversion ID/version 1 with rate `10/1`, changed product, changed source endpoint,
or changed target endpoint. Reject immutability/scope/endpoint conflicts before
activation and retain `S1-BUSINESS`. An evidence ID alone cannot authorize a
cross-dimension replacement. New version 2 `10/1` with the unchanged product and
authenticated COUNT endpoints is allowed by CSR-001; rejection of version 1
must not be misreported as prohibiting valid future pack changes.

Old receiving `24` and sale `12` remain version-1 snapshots through successful
version 2 activation and any failed candidate. No replay of historical receipt
arithmetic through the current `10/1` rate is permitted.

## CSR-014 — successor is not a casual stock-identity migration

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: N7/N4.
Sources: S-ACCEPT CAT-09/08; S-CATALOG §6;
S-BLUEPRINT §§4.3/5.4; S-PUBLIC “Authoritative admission and immutable history”.

Use the separate `S1-SOLD-OUT` fixture: receive `24`, then sell both original
cartons for `7800`; stock/value/reserved are zero, cash is `17800`, and original
tracked documents remain. An approved ordinary successor with tracking switched
off and no controlled migration/new-SKU workflow is rejected. It cannot make
another physical carton sellable or remove the historical tracking identity.
Attempt ordinary base-unit replacement or change of product identity under the
same already-used SKU using `V-IDENTITY-*`; reject without the specified
controlled migration/new SKU. Existing original snapshots remain exact.

The positive `P2` retains SKU/product/base/tracking/fulfillment and all flags.
This case does not invent the terms of a controlled migration or declare every
future fulfillment change permanently forbidden.

## CSR-015 — predecessor/version, scope and dependencies still matter

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: N4/N7.
Sources: S-PUBLIC “Authoritative admission and immutable history”;
S-ACCEPT TAX-01, CAT-03/08, TAX-07/OWN-01;
S-BLUEPRINT §§2.1/5.4; S-QUALITY §5.

At `S1-BUSINESS`, independently submit `V-ADMISSION-*`: stale expected
predecessor; catalog or SKU revision not higher than `P1`; wrong company/branch
or device; missing exact base/source definition; unsupported SKU precision
relative to the unchanged base definition; or unsigned unit definitions supplied
as Client activation hints. Reject with the relevant safe scope, conflict,
capability or dependency family and retain `S1-BUSINESS`. A valid signature never
substitutes for scope, current policy or complete dependencies.

At `S2-BUSINESS`, a *new* operation for old `P1` must not restore the old `12/1`
rate or EGP `3.25` price. Reject the stale predecessor/version and retain
`S2-BUSINESS`. Exact original `A1` recovery remains CSR-005. Do not assert an
unassigned rule for a fresh independent operation that targets the already-active
`P2`; its transport/activation-no-op semantics are outside this candidate.

## CSR-016 — current activation grants win over stale Client policy

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: N3/N4/N7, local N2.
Sources: S-CATALOG §1; S-PUBLIC “Authoritative admission and immutable history” /
“Read-only native snapshot boundary”; S-QUALITY Q-SEC-06, Q-RES-01;
S-ACCEPT CFG-03/05, CAT-08.

At `S1-BUSINESS`, `O2` and history are valid. Keep the Client's old activation
grant/cache/snapshot and miss its change notification, while the Master durably
removes the employee's activation grant under current policy. A fresh `A2` is
denied; `S1-BUSINESS` stays exact. Company-head signature, possession of a native
snapshot, a visible button, ADMIN-looking Client fields and an otherwise valid
session cannot restore the missing current activation permission.

For in-flight activation versus grant removal, force both cuts. If activation
commits first, state is `S2-ACTIVATED`, the removal remains durable, and fresh
activation afterward is denied. If removal commits first, activation is rejected
and state is `S1-BUSINESS`. The simultaneous schedule matches one complete
allowed serial outcome; no effect commits after a revocation-first cut. Preserve
the original actor in either outcome. Permission-only duplicate-result disclosure
is U-AUTH-01, not guessed; original-result reads use their independent current
authorization.

## CSR-017 — revoked session cannot disclose/reapply a lost-response result

Status: `NOT_RUN`. Layers: L2/L3/L4/L5. Profiles: N3/N4/N5/N7.
Sources: S-ACCEPT REL-04, CFG-05, UX-06;
S-CATALOG §1; S-BLUEPRINT §5.3; S-QUALITY Q-SEC-03/06/09, Q-RES-02/09.

Commit `A2` at `S1-BUSINESS`, lose its response, then durably revoke the entire
originating session before retry or result lookup; restart in separate variants.
The revoked session cannot perform fresh activation or read the protected
original result. Deny safely, preserve `S2-ACTIVATED`, and retain the unresolved
Client identity rather than relabeling it or requesting another signature.

A separately current, admitted supervisor with the explicit result-recovery
grant queries original `A2`. Recover its exact committed publication, actor and
result, with no reactivation or business effect. The recovery actor/audit is
separate from original activation actor. Revocation-first in-flight activation
is rejected with `S1-BUSINESS`; commit-first followed by revocation retains
`S2-ACTIVATED` and permits only current authorized recovery. This uses whole-
session revocation for the definite no-disclosure oracle, not removal of
activation permission alone.

## CSR-018 — snapshot copies are read-only and cannot provide new authority

Status: `NOT_RUN`. Layers: L3/L5. Profiles: N5/N7.
Sources: S-PUBLIC “Read-only native snapshot boundary” /
“Signed definitions and compatible values”; S-QUALITY §2 invariants 2/5/8.

At `S2-ACTIVATED`, capture a current completed native snapshot and immutable
originals. Attempt caller-side changes to remove `O1`, alter `P2` price, change
unit maximumScale or replace signature bytes where the returned public type
permits mutation; immutable returned values must disallow those changes. A subsequent
native read exposes the unchanged retained originals; it has not accepted or
re-signed the caller's alterations. A fresh protected activation cannot treat
those Client-supplied copies as authoritative history or signed unit hints.

Invoke snapshot reads repeatedly before/after restart, unavailable refresh and
unresolved signing intent. They never sign, retry, create an original, resolve
the held intent or activate a branch. After restart/failed refresh an old held
snapshot cannot prove current history or permission. All active catalog,
stock/money/documents remain at their named baseline. Record unavailable
snapshots separately from a genuinely complete empty snapshot.

## CSR-019 — truncated/corrupt delivery cannot partially install a successor

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N3/N4/N5/N7.
Sources: S-PUBLIC “Signed definitions and compatible values” /
“Canonical publication fixture contract”; S-QUALITY Q-SEC-07, Q-DB-03/06;
S-ACCEPT REL-10/CAT-08.

At `S1-BUSINESS`, use `V-DELIVERY-*`: truncate authenticated publication bytes,
drop a unit-definition field/list segment, corrupt signature-covered rate or
price bytes without signing, split/truncate RPC before a complete accepted
request, or deliver an unsupported/invalid extension value. Reject invalid
content/complete-request admission safely; an uncertain transport response is
not success. `P1`, stock/money and historical documents remain exact.

If a deliberately selected response-only truncation occurs *after* valid `A2`
commit, use CSR-007: recover original `A2` and `S2-ACTIVATED`. The two outcomes
must not be conflated. No partial unit list, partial price install, implicit
COUNT default or wrapping revision is accepted, and the executor cannot derive
expected canonical bytes from the encoder under test.

## CSR-020 — unrelated legacy originals remain unknown, not reclassified

Status: `NOT_RUN`. Layers: L2/L3/L5. Profiles: N5/N7, local N2.
Sources: S-PUBLIC “Signed definitions and compatible values” /
“Authoritative admission and immutable history”; S-CATALOG §6;
S-QUALITY §2 invariant 5, Q-DB-02.

Use `F-CSR-LEGACY`, a separately provisioned synthetic company history containing
`P-LEGACY`: ordinary QUANTITY/RETAIL, unknown raw base unit ID, no
`unitDefinitions`, `canSell=false`, no prices/conversions and no return promise.
Create `P1`/`P2` with their different, authenticated EA/CTN definitions and apply
the same valid successor sequence. Restart and compare the exact retained
legacy canonical publication/native original. Its additive field remains absent;
the raw unit has unknown authority, not inferred COUNT, and old documents are not
rewritten. Newly authenticated unrelated units do not become an inherited
registry for the legacy raw ID.

Then create an approved candidate that assigns a new COUNT dimension/code to the
already-used legacy raw ID. Reject this invention with no active catalog,
stock/money or original-history rewriting. The literal legacy golden in the
fixture is independently specified from the public field-order/default contract,
not produced by a production encoder. This is a focused preservation check,
not a claim that every legacy/platform compatibility gate has executed.
