# Cases — return absent expectation v2

Version `return-absent-expectation-v2.0`; **FROZEN / all whole cases NOT RUN**. Record executions separately. PA/PS/R/Z/H, source keys and alias rules are in [README.md](README.md). Unless stated otherwise, use valid current owner/session/device/returns permission/Master authority, exact C0, and assert Z independently.

### RAEX2-001 — canonical omission and exact nonnull compatibility
Layer: L0/L1; L2 stored-body companion. Sources: PUB Request and compatibility; Q §3, Q-DB-02, Q-RES-02/13.

Use the exact `wire.omitted`, `wire.legacy_7`, `wire.legacy_zero` and `wire.maximum` fixtures. Omitted command encodes exactly without the entitlement member and decodes to null. The supplied 7 and 0 remain nonnull numeric values and re-encode byte-for-byte in the existing field order; 0 is never an omission sentinel. The signed-64 nonnegative maximum remains exact, without floating-point rounding. Procedure/action identity remains existing `sales.return.case.write` / `QUALIFY`; no fields are added to existing nonnull bodies/events. Preserve a genuine previously stored nonnull body/identity/result across reopen (G2). An old Master may refuse the newly omitted form fail-closed, R/Z; do not rewrite it to zero or guessed revision or require mixed-version acceptance.

### RAEX2-002 — noncanonical null and invalid encodings refuse
Layer: L0 and L3 direct boundary. Sources: PUB Request and compatibility; Q-SEC-07.

Submit every fixed `wire.invalid` byte body independently: explicit JSON null, unknown/duplicate field, wrong ordering/spacing, uppercase UUID, missing case revision, string/fractional/negative/overflow revision scalars. Decoder refuses each (G1), R/Z. Repeat explicit-null against absent and genuine-present profiles. No invalid body is silently normalized into an executable omitted request. Canonical absent entitlement is the omitted member only.

### RAEX2-003 — missing binding still requires binding
Layer: L1 guard slice; L2/L3 actual runtime. Sources: PUB Authoritative outcome; OPS §8.1; RET-10; Q §5.

Use NO-BINDING, exact C0 and omitted expectation; then reset with supplied 7. Both refuse exactly `RECEIPT_BINDING_REQUIRED`, R/Z. NotAvailable, null and a caller revision neither create a binding nor a pending assessment.

### RAEX2-004 — complete genuine-absence pending workflow
Layer: L2/L3 whole workflow; L4 offered-form companion. Sources: PUB all behavior sections; OPS §8.1; POLICY §5; RET-01/11/12/13; Q-SEC-02, Q-DB-03.

In N1/N2, retain an unrelated genuine synthetic sale/receipt. Use the supported return workflow to record/bind the distinct missing original reference, claim/evidence and requested remedy; read authorized case C0/K0. Optional receipt lookup yields NotAvailable. Open the labelled pending assessment, fresh-submit canonical omitted QUALIFY and let the actual Master independently prove absence. Fresh committed reads must show PA/Z, matching C1/current case/durable result, unchanged complete claim/remedy/owner/actor, and no target original/entitlement/witness/digest. Repeat protected one-device and real admitted RPC paths. Group clothing/defect/food merchant-error/promised-policy claim inputs: preserve their original facts/rights/remedy, never blanket-deny food error, invent deadline/eligibility or restore ingredients.

### RAEX2-005 — absent original keeps legacy supplied body
Layer: L2/L3. Sources: PUB Request and compatibility; OPS §8.1; POLICY §5; Q-DB-02, Q-RES-02.

On PROVED-ABSENCE submit the unchanged legacy nonnull command with supplied 7 and exact C0. Preserve its canonical body/operation identity and established absent-original result. Its unused caller value cannot become an observed entitlement or entitlement witness/digest/rights. Assert observed revision absent, actual absence and Z. Other legacy result fields, including expected-entitlement representation, compare to the authentic fixed baseline (G2), not an invented null/present oracle. Retry cannot rewrite supplied 7 to omission.

### RAEX2-006 — genuine-present revision guard and source pending
Layer: L1 fixed values; L2/L3 whole workflows. Sources: PUB Authoritative outcome; OPS §§3, 8.1; RET-01/09; Q §5.

Create the genuine synthetic sale/receipt through production workflow, record/bind the claim, read C0/E0; qualification authority remains unavailable. Independently reset for each input:

| Entitlement expectation | Exact result |
| --- | --- |
| Omitted despite genuine original | `REVISION_CONFLICT`, R/Z |
| Stale 6 when fixed pure original is 7; genuine E_OLD where available | `REVISION_CONFLICT`, R/Z; true stale production construction gap G3 |
| Supplied 0 when fixed pure original is 7; separately valid E0+1 production mismatch | `REVISION_CONFLICT`, R/Z; no conversion to omission |
| Correct observed E0 (pure 7) | PS/Z; no eligible/accepting source |

Receipt-backed form keeps E0. Preserve original paid 114-per-unit/228-total allocation, tax/cost and sale owner even after current catalog price changes to 150. Do not fabricate acceptance authority.

### RAEX2-007 — partial/corrupt/failed original evidence is not absence
Layer: L2/L3 fault variants. Sources: PUB Authoritative outcome; OPS §8.1; POLICY §5; Q-DB-02/03/06, Q-RES-08.

Start with a genuine production base and preserve it. Independently fault a disposable copy: receipt present/entitlement absent; entitlement present/receipt absent; mismatched original producer/result; corrupt original allocations; protected original read denied or storage/I/O failure. Omitted QUALIFY fails/refuses (G1), R/Z; none creates PA, PS, repaired entitlement, evidence witness or eligible decision. Also test supplied-correct expectation against the two partial profiles. Cancellation propagates rather than converting a failed read into NotAvailable or proved absence. Empty/null caller values and ad hoc authenticity flags never replace proof.

### RAEX2-008 — current authority and selling-branch matrix
Layer: L2 protected adapter and L3 direct requests; L4 privacy companion. Sources: PUB Authoritative outcome; OPS §§2, 8.3; POLICY §1; OWN-01/02/03/10; RET-02; CFG-05/06; Q-SEC-01/03/04/06/09.

On exact-C0 absent-profile requests independently vary unauthenticated/admitted-only/service identity; wrong owner; returns deny; expired/revoked/disabled session/account; unadmitted/retired/wrong-branch device; wrong branch/company/organization employee; inactive/retired/stale Master authority. All refuse under current authority, R/Z, without private case/receipt/history disclosure. Repeat bound original from selling branch A at branch B: reject/identify selling branch in permitted projection, never make branch B rights; other-company guessed IDs disclose no receipt. An actual locally activated revoke is enforced even when the form/session was previously valid; pending central intent is not locally activated policy.

### RAEX2-009 — exact case CAS and concurrent original proof
Layer: L1 CAS slice; L2/L3 deterministic races. Sources: PUB Authoritative outcome; OPS §§2, 12; Q-RES-01/02, Q-DB-03.

Use barriers, not sleeps. Case race: read C0; a separate authorized edit/ownership change commits; target still submits C0 and refuses `REVISION_CONFLICT` or current-owner denial if ownership changed (error precedence unspecified), with state equal to the competing committed cut and no target event/effect. Original race A: lookup NotAvailable, genuine original commits before target Master check, omitted request refuses `REVISION_CONFLICT`, R/Z. Race B: target proves absence/commits PA before genuine original arrives, PA remains its exact historical outcome, no automatic qualification or acceptance. All schedules must match a permitted serial order; partial intermediate evidence cannot be accepted as absence.

### RAEX2-010 — distinct lookup outcomes and pending-only form
Layer: L1 shared-state slice; L2/L3 lookup boundaries; L4. Sources: PUB Shared application behavior; POLICY §§2, 5, 8; UX-05/06/07; Q-NAV-06/07, Q-UX-01/02/04.

Begin with a successful authorized bound pending case read containing C0/K0, evidence and requested remedy. Inject each distinct outcome:

| Receipt lookup | Exact observable requirement |
| --- | --- |
| NotAvailable | Offered pending form is labelled pending/evidence-policy-review; expectation absent and canonical submit omits it. Preserve successful case facts/remedy. No Master absence/eligibility/acceptance claim. |
| Denied or Error | Preserve successful case read/facts/remedy; report lookup failure, do not relabel it as proved absence, erase case data, silently submit or enable ACCEPT. Optional form availability G5. |
| Cancellation | Propagate cancellation; no NotAvailable substitute, hidden submit or pending result. |
| Session-ended | Retire workflow; stale callbacks cannot submit; private UI clears without deleting underlying case or protected original operation. |
| Genuine receipt/E0 | Existing receipt-backed form retains observed E0 and limited receipt projection; no guessed/zero/omitted replacement. |

Separately deny/fail the case read: a late NotAvailable callback cannot create an actionable authorized case from guessed/stale prior-user data. Arabic/English, RTL/LTR, compact/expanded, touch/keyboard preserve meanings and amounts; no untranslated implementation terminology is required in product prompts.

### RAEX2-011 — fresh submission never fills an unobserved revision
Layer: L1 submission slice; L2/L3 whole workflow; L4. Sources: PUB Shared application behavior; Q-RES-01/02, Q-SEC-06.

Load the NotAvailable form and freeze original request C0/omitted expectation. Before fresh submit, independently make genuine original/E0 visible, change case revision/owner, or activate permission/session/device/Master revocation. Fresh submission revalidates case/current access. Missing or stale expectation after original appears is refused `REVISION_CONFLICT`; case/access variants refuse their current guard. A client precheck may stop the write while reporting the refused condition; transmitted requests must be independently refused by the actual Master, R/Z. Never silently fill E0/change body, remedy or operation identity. New deliberate receipt-backed assessment requires separate reviewed submission. Session-ended retires and cancellation propagates.

### RAEX2-012 — pending never supplies ACCEPT authority
Layer: L1 guard; L2/L3 direct bypass; L4 controls. Sources: PUB Shared application behavior; OPS §8.1; RET-10; Q §§2, 5.

Produce PA and separately PS. No eligible decision exists. Attempt ACCEPT through existing public protocol using current case/claim aliases and caller-guessed entitlement/decision values, and separately missing expectation. Refuse (G1), R/Z: no accepted document, reserved/consumed entitlement, refund liability/payment, restock, ingredient restoration, physical action or customer credit. Pending/NotAvailable UI never enables acceptance. Exact ACCEPT constructor details are a construction gap, not permission to manufacture an eligible source.

### RAEX2-013 — immutable retry and changed-body refusal
Layer: L2/L3. Sources: PUB Request and compatibility; PUB Shared application behavior; Q §2.3, Q-RES-02; REL-04.

Commit PA (and separately legacy supplied pending). Deliver identical operation ID/body repeatedly/concurrently, lose replies/reconnect and reopen storage: one exact original result/event, Z. Under that same ID independently try valid canonical changed bodies: omitted → supplied 7; supplied 7 → omitted; changed case UUID; changed expected case revision. Refuse payload mismatch (G1); original body/normalized identity/result/actor remain immutable, no second pending event or business effect. Duplicate touch/key/callback/recreation activity uses that same original logical operation; transport IDs do not replace durable identity.

### RAEX2-014 — commit faults, restart and authentic happy history
Layer: L2/L3 whole workflow; native/fault variants. Sources: PUB Required verification; OPS §12; Q-DB-03/04/06, Q-RES-02/09; REL-04/10.

Precommit: independently inject failure/cancellation at validate, pending case write, result/audit/outbox writes and immediately before commit. Fresh connection/process sees no committed success/event or partial target effects; no success response. Retry same request after fault removal yields exactly one PA. Postcommit: run actual workflow, withhold response after durable commit, kill/restart client/Master, freshly authenticate and recover original operation. Assert H/PA/Z and C1/current-result consistency. Native history closes exact H0 producer/result/effects/resources and authentic historical proved absence. Repeat PS genuine-original history with authentic BEFORE original, and legacy history with its exact supplied body/result (G2). JVM-only evidence cannot establish native closure.

### RAEX2-015 — historical absence survives later originals, current access still applies
Layer: L2/L3; native history companion; L4 privacy. Sources: PUB Shared application behavior; Q-SEC-04/06/09, Q-RES-02/09; OWN-02; REL-09.

Produce authentic H0/PA. Later independently commit genuine original and/or authorized case edit. Fresh current authorized recovery returns the exact old PA: request still omitted; historical expected/observed entitlement/digest still absent; original actor/remedy preserved; no filling E0, requalification or effect repetition. Then reset current-access variants expired/revoked/denied/wrong-owner/branch/company/device/Master authority: refuse disclosure, retain original protected body/result/actor and Z. Fresh valid same-actor session on another admitted same-branch device can recover H; the next ordinary user sees no prior private case frame. Null never grants history access.

### RAEX2-016 — null alone cannot authenticate broken native history
Layer: native L2/L3; fault variants. Sources: PUB Shared application behavior and Required verification; Q-DB-02/10, Q-RES-08/09.

Create and preserve actual authentic PA/PS H0 through case 014. Independently corrupt only a disposable copy: producer/body missing/mismatched; result changed/missing; case/resource BEFORE chain wrong; declared effects/resources missing/inconsistent; invented entitlement/stock/refund effect; historical original partial/corrupt despite null fields; no authentic absence closure although current rows empty. Native original recovery fails/refuses (G1), no authentic result disclosure, automatic replay, repaired rights or target effects. Exact real producer/result/effects/resources and authentic BEFORE original/proved absence must close together. Unsupported native fixture/API is G3/BLOCKED; do not create an authenticity boolean, synthetic qualified-source constructor or accepting fixture.
