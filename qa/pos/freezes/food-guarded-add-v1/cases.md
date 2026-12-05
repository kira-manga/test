# Guarded FOOD Add cases v1

**READY FOR FREEZE — every case NOT_RUN.** Fixtures are synthetic and independent. No application, central service, build or workflow was executed to author these expectations.

## Sources and terms

- **G.ADD / G.REPRESENTATION / G.WIRE / G.RESULT / G.PREVIEW**: [LOCAL-FOOD-GUARDED-ADD](../../contracts/LOCAL-FOOD-GUARDED-ADD.md), “Observable behavior,” “Additive public representation,” and “Public payload fields” (wire, result and preview paragraphs).
- **A.CURRENT / A.KITCHEN / A.ORIGINAL**: [LOCAL-FOOD-ACTIVITY-AUTHORITY](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md), “Current authority,” “Drafts and kitchen capability,” and “Original evidence and compatibility”; [owner kitchen directive](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md).
- **R.PROFILES**: [routing declarations](../../contracts/LOCAL-KITCHEN-ROUTING-DECLARATIONS.md), “Existing command profiles”; [routing behavior](../../contracts/LOCAL-KITCHEN-ROUTING-BEHAVIOR.md), “Fresh Start/Ready and saved operations.” Only command-profile and saved-identity declarations apply here.
- **O.DECIMAL / O.COMMAND / O.VERSION**: original [domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§2.1, 5 and 10.
- **O.PRICE**: original [operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §3; [company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§3 and 6.
- **O.KITCHEN**: original operational specification §§5–6; domain blueprint §4.4.
- **Original IDs**: [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md).
- **Q gates / layers / N profiles**: original [test and quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§3–7, 9–11; Q.SEC07 means Q-SEC-07, and likewise for the other abbreviated gate citations.
- **Current read authority**: [protected read public behavior v1.1](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md); original [production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) §3.1 and §§5–8.
- Mandatory independence and production verification: [OWNER-DIRECTIVE](../../requirements/OWNER-DIRECTIVE.md), “Test-design separation.”

`fixtures.json` names exact identities and golden bodies. “UNCHANGED” means the entire `baseline.stockMoney` snapshot, existing owner/service/portions and prior quotes are unchanged by the refused/staging operation. Recording an authorized rejection/audit is not a stock or money effect. Post-Add Master revision increments and semantic-digest goldens are UNBOUND; stored-result revision must equal the independently observed durable original exactly.

Focused cases use L1 public codec/client/renderer bindings. They establish only that layer. Their mutation-dispatch count is **0**. Production families use real Master, production SQLite and fresh committed reads; run applicable cases through both the protected same-device adapter and genuinely admitted encrypted LAN RPC. Integration APIs and unspecified refusal codes are UNBOUND. All families are NOT_RUN.

## Focused public cases

### GFA-001 — canonical concrete guarded payload — NOT_RUN

**Layer:** L1. **Sources:** G.WIRE, O.DECIMAL. **Original/gates:** STK-05, CAT-03, Q-SEC-07.

Encode the exact `requests.guarded` selection, then decode and re-encode `wireGoldens.guarded`. Expect literal golden equality: outer `ACTIVITY_PROTECTED_ADD`; concrete request fields in declared order; no inner discriminator/activity; revisions and quantity.scaled decimal JSON strings; scale integer 0. Portion order and exact IDs/quantity/“No salt” note survive. Empty modifierIds and itemNote remain `[]` and `""`. No dispatch.

### GFA-002 — optional field compatibility encoding — NOT_RUN

**Layer:** L1. **Sources:** G.WIRE. **Original/gates:** Q-SEC-07, Q-NAV-01.

Construct `optionalDefaultConstructionInput` with null lineId and empty seatNote; expect the same `wireGoldens.guarded`. Encode/decode `requests.optionalGuarded`; expect `wireGoldens.optionalGuarded`, with nondefault lineId then seatNote after itemNote and exact modifier ID. Do not claim commercial-line compatibility from this codec case: the existing business compatibility rule is UNBOUND here and remains mandatory in GFA-015.

### GFA-003 — current Add form2, empty and nonempty checks — NOT_RUN

**Layer:** L1 client staging. **Sources:** G.ADD, G.REPRESENTATION, G.WIRE. **Original/gates:** OWN-03, UX-06, Q-NAV-03.

Stage the supported unpaid restaurant empty fixture and café nonempty fixture with only kitchen sending unavailable. Expect saved formVersion 2, `sales.food.stock` v2 and `ACTIVITY_PROTECTED_ADD`; restaurant body equals its golden, café changes only the exact target order/service-bound selection coordinates. Existing café portion is not resubmitted. Save the chosen original actor/operation/body once. Missing guarded command support cannot silently stage form1 or an unprotected Add; that refusal code is UNBOUND. No dispatch or Master mutation.

### GFA-004 — explicit form1 and unchanged Create version — NOT_RUN

**Layer:** L1. **Sources:** G.REPRESENTATION, G.PREVIEW, R.PROFILES. **Original/gates:** REL-08, Q-NAV-01.

For each saved form1 profile, expect its exact `legacyStock` (`PREPARATION` containing polymorphic `ADD`) or `legacyFood` (`sales.food.write` v1 / `ADD`) golden, formVersion 1 and original operation ID. Existing Create preview remains form1. Form1 staging is not permission to execute a fresh legacy bypass; GFA-015/GFA-017 govern admission/recovery. No dispatch.

### GFA-005 — advisory Add preview versions and invalidation — NOT_RUN

**Layer:** L1 preview. **Sources:** G.PREVIEW, O.PRICE, O.DECIMAL. **Original/gates:** TAX-01, PRC-01, STK-05.

Preview Add form1 and form2 with the same two exact portions: EGP minor `30000`. Preserve the requested form version and selection identity. Preview the measured selection: `1250000` at scale 6 = 1.25 kg, at minor `2500`/kg, so exact quoted minor `3125`. Change selection quantity or note; the prior preview must not remain valid for the changed identity. Preview stages no operation, grants no authority and changes no business state.

### GFA-006 — immutable reconstruction after capability changes — NOT_RUN

**Layer:** L1 client reconstruction. **Sources:** G.REPRESENTATION, A.ORIGINAL, O.VERSION. **Original/gates:** REL-03/08, UX-06, Q-NAV-07.

Reconstruct each `savedVariants` entry after every listed capability/source/account/process change. Expect identical saved formVersion, command key/version, actor, operation ID and literal body; digest equals the observed first-stage digest exactly. Do not select today's route, requote or silently rekey. A new user cannot adopt the original actor. Zero mutations; current submission/disclosure authority still applies separately.

### GFA-007 — malformed guarded shape/scalars — NOT_RUN

**Layer:** L1 codec/boundary. **Sources:** G.WIRE, O.DECIMAL. **Original/gates:** CAT-03, Q-SEC-07.

Apply each exact `malformedPayloadInputs` W-01–W-14 JSON edit independently to its named golden, plus each listed malformed scalar variant. Expect refusal, no valid executable Add and no dispatch. Recursive/polymorphic/other-action/empty-draft/certificate requests never normalize into guarded Add. Numeric revision/scaled tokens, noncanonical/overflow revisions, malformed IDs and unsupported scale never receive accepting defaults. Exact error codes are UNBOUND.

### GFA-008 — bounded IDs and exact quantity — NOT_RUN

**Layer:** L1 contract/preview validation. **Sources:** G.WIRE, O.DECIMAL, O.PRICE. **Original/gates:** STK-05, CAT-03, Q-SEC-07.

One and eight distinct preparation IDs are admitted for supported selections; their quotes are minor `15000` and `120000`. Empty/nine-portion selections, duplicate preparation IDs, zero/negative quantities, the declared whole-piece precision violation and scale 7 are refused. Checked multiplication overflow refuses before business writes. `highRevisionRoundTripOnly` preserves the three exact values above 2^53 as strings; it makes no claim those are current Master revisions. No dispatch; unspecified validation codes are UNBOUND.

### GFA-009 — valid stored Add result and exact follow-up — NOT_RUN

**Layer:** L1 renderer. **Sources:** G.RESULT. **Original/gates:** UX-06, Q-NAV-03.

Render `resultProjection`: common envelope `committed`, business `food.order.added`, saved order ID, synthetic recorded revision `19`, selected portion IDs in order, each NOT_SENT/null issueId. Offer the follow-up for that exact order and recorded revision, never inferred input revision `7` or `8`. Render/offer dispatches zero mutations. This projection is not independent Master-commit evidence.

### GFA-010 — matching recorded rejection — NOT_RUN

**Layer:** L1 renderer. **Sources:** G.RESULT. **Original/gates:** UX-06, Q-NAV-03.

Render `matchingRecordedRejection`. Matching envelope/business `REVISION_CONFLICT` codes offer zero follow-ups and dispatch zero mutations. This synthetic recorded-rejection sample does not declare all actual revision conflicts recorded. CURRENT_SOURCE_UNAVAILABLE remains nonrecording under GFA-014.

### GFA-011 — malformed/foreign recorded result — NOT_RUN

**Layer:** L1 renderer. **Sources:** G.RESULT. **Original/gates:** OWN-03, UX-06, Q-NAV-01/03.

Apply each exact `malformedResultVariants` mutation independently. Swapped/mismatched codes, foreign order, missing/negative recorded revision, wrong/missing/reordered selected IDs, sent/issued portions and missing details offer zero follow-ups and authorize zero new operations. Preserve the original pending identity. Exact malformed-result error codes and undeclared result-wire schema details are UNBOUND.

### GFA-012 — unavailable/inconsistent saved intent — NOT_RUN

**Layer:** L1 reconstruction. **Sources:** G.REPRESENTATION, G.RESULT, O.VERSION. **Original/gates:** OWN-02, REL-08, UX-06, Q-NAV-06/07.

Apply `malformedSavedInputs`: missing/unsupported version, incompatible command/body, missing/malformed body, unavailable storage, or another current actor. Do not synthesize a fresh intent, downgrade, dispatch or retag the saved original. Invalid/unavailable saved data cannot authorize execution or follow-up. Another current actor does not change the saved owner; any separate original-result disclosure policy remains UNBOUND.

## Required production integration families

Each family is **NOT_RUN**, with production harness binding **UNBOUND**. Exact stated business outcomes remain required; wiring may not weaken them. These families complement existing independent coverage rather than replace any original scenario.

### GFA-013 — actual Master accepts blocked quoted additions — NOT_RUN

**Layers:** L2/L3/L4; N1/N2. **Sources:** G.ADD, A.CURRENT, O.PRICE, O.KITCHEN. **Original/gates:** OWN-03, TAX-01/03, KIT-01/12/15, Q-DB-03, Q-SEC-02.

Use real admitted owner/session/device/current permission, authentic exact applied RESTAURANT or CAFE and valid quoted route/warehouse/station; kitchen sending alone is unsupported. Restaurant Add yields exactly two unpaid NOT_SENT/null-issue portions and quoted minor `30000`. Café preserves its earlier `10000` quote and adds `30000`, total `40000`, three portions. Preserve owner, service and notes; authoritative new price is `15000`, not stale branch `12000`. Stock/reservations/value/tasks/collection/cash are UNCHANGED. Expect one durable Add original with committed / food.order.added and literal current activity lineage. Result/follow-up revision equals the independently read durable recorded revision; its numeric increment is UNBOUND.

### GFA-014 — missing source versus malformed retained evidence — NOT_RUN

**Layers:** L2/L3/L5; N1/N2/N7. **Sources:** G.ADD, A.CURRENT, A.ORIGINAL. **Original/gates:** TAX-07, CFG-05, Q-SEC-06/07.

With current authorization/resource admission otherwise successful, run every `activitySourceVariants` row as a fresh operation. Absent, applied empty, other exact activity only, disabled, untrusted and publication-not-applied observations produce nonrecording **CURRENT_SOURCE_UNAVAILABLE**, no follow-up and UNCHANGED business state. Preserve their distinct stored observations. Corrupt/inconsistent retained evidence is an explicit failure, never ordinary absence or accepting history; its error is UNBOUND. A client capability, recipe or configured station cannot supply authority.

### GFA-015 — current refusal, versions, selection and serialized revocation — NOT_RUN

**Layers:** L2/L3/L5; N3/N4/N7. **Sources:** G.ADD, A.CURRENT, O.COMMAND. **Original/gates:** OWN-01/03, TAX-07, CFG-05, Q-SEC-06/09, Q-RES-01.

Exercise the exact refusal variants in fixtures through direct protected paths. No unauthorized/stale/untrusted/route-less request partially changes orders, stock or money. Authorization/resource failures precede unavailable-source treatment; errors are UNBOUND unless otherwise stated. Fresh legacy form1 cannot bypass current activity authority; this does not decide permissioned execution of other retained legacy routes. With revocation/disable activation competing against Add commit, require one valid serialized outcome: revoke first adds 0/minor 0, or authorized Add first adds 2/minor 30000 and later fresh unauthorized Add refuses. Existing committed attribution/evidence is retained. Optional commercial-line compatibility remains required without an invented rule.

### GFA-016 — no stock/money effects, physical guards, original kitchen control — NOT_RUN

**Layers:** L2/L3/L4; N1/N2/N4. **Sources:** G.ADD, A.KITCHEN, O.KITCHEN. **Original/gates:** KIT-01/02/12/15, STK-03, PAY-02, Q-UX-07.

After the blocked Add, attempt actual Send, beginning unsent collection/reservation, and every alternative exposed physical/payment route. Kitchen capability must be enforced before reservation/issue/task/cash effects; snapshot remains UNCHANGED, error UNBOUND. When support is genuinely available, separately run the original two-burger controls: Send leaves bread 8/meat 1200 g, two tasks and issue cost minor 3200; later actual cash 30000 makes cash 130000 without reissue. Prepay-before-send reserves bread 2/meat 300 g before collection, on-hand stays 10/1500, and Send converts those reservations once. These are required production controls, not claimed coverage from Add codec tests.

### GFA-017 — literal new originals and legacy compatibility — NOT_RUN

**Layers:** L2/L3/L5; N4/N5/N7. **Sources:** G.REPRESENTATION, A.ORIGINAL, O.VERSION. **Original/gates:** KIT-09, REL-04/08, Q-SEC-09, Q-RES-02.

Verify new originals using captured native-selected applied/publication rows, exact claims and the complete earlier activation original, plus original order/recipe/pricing lineage. Compare literal sources after today's configuration changes; no fabricated historical view. Recover matching already-committed guarded and both legacy originals with an authorized original actor, even when current activity source is unavailable: same original result/body/actor/ID/digest and no repeated effects or new proof requirement. Malformed retained originals fail explicitly, code UNBOUND. Newly revoked nonmonetary disclosure and existing-check disable/draining behavior remain owner decisions; infer no refund, reassignment or stock release.

### GFA-018 — duplicate/concurrent operation, persistence faults, restart/restore — NOT_RUN

**Layers:** L2/L3/L5; N4/N5. **Sources:** O.COMMAND, O.VERSION, G.REPRESENTATION. **Original/gates:** REL-04/08/09/10, UX-06, Q-DB-03/04/09/10, Q-RES-01/02/09/10.

Same-ID/same-body concurrent delivery commits exactly one two-portion Add, quote 30000, one Add original. Distinct IDs with the same expected order revision and disjoint selected portion IDs permit one committed Add, not quote 60000; the loser has no effects. Same ID with changed body/actor conflicts or denies without rewriting original. Fail before commit: no committed addition/false success. Fail after durable commit before reply, then restart: recover the exact two portions/original and UNCHANGED stock/money. Supported synthetic backup/restore preserves pending form/body/actor/evidence and requires fresh authentication; corrupt/incomplete recovery cannot fabricate originals or zero-loss evidence. Use real durable readers/fault points; unspecified errors and fault APIs are UNBOUND.

### GFA-019 — admitted RPC, offline behavior, native/UI boundaries — NOT_RUN

**Layers:** L3/L4/L5/L6; N1/N2/N3/N4/N5/N7. **Sources:** A.CURRENT, O.COMMAND, public read authority. **Original/gates:** OWN-01/02/03, REL-01/03/07, UX-05/06, Q-SEC-01/02/04/09, Q-NAV-03/04/06/07.

Wire the preceding applicable families to actual protected same-device and encrypted admitted P2pKit LAN paths; no fake Master/auth/SQLite replacement. Synthetic pre-provisioned local accounts operate with WAN/central/standby disconnected. Partitioned clients preserve private/pending originals and cannot finalize independently; reconnect queries/retries the same operation before fresh work. Changed transport IDs/session/device after permitted reauthentication do not rekey the stable actor/body; wrong current authority still refuses. Back/cancel/account switch/recreation cannot auto-submit, retag or leak another owner's saved work. Require the declared Windows/macOS/Android/physical iPhone/iPad master/client roles and Arabic/English/input variants before claiming them; all native/physical evidence is NOT_RUN. No central implementation/execution is authorized.

## Freeze and execution record

Freeze v1 inputs, IDs, assertions, goldens and numeric outcomes before wiring. Record tested revision, actual environment/outcomes, evidence and unresolved bindings separately at execution. All case statuses here and in fixtures.json remain NOT_RUN. A supported build, renderer projection or accepted notification is not production acceptance. Preserve older versions and all protected work.

