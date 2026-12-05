# Local serial registration — frozen requirements specification

Version: **local-serial-registration-v1**. Payload files: `README.md`, `cases.md`
and `fixtures.json`; hashes and artifact-only checks are in `FREEZE.json`.

All application execution is **NOT_RUN**. All production/native bindings and
successful-original prerequisites are **UNBOUND**. No build, domain test,
application, native authentication, storage, communication or device result is
claimed by this specification's artifact checks.

## Scope and requirement mapping

This packet specifies the chosen D1 local serial-registration routing, its refusal,
identity, signing/activation, current-authority and original-recovery guarantees.
Only a **genuine new original locally founded company** has the described positive
native routing. Imported/external/central companies and other-branch positive
namespaces remain **UNSUPPORTED/UNBOUND**, not a company-wide uniqueness shortcut.
Central implementation/verification remains held; no simulated central authority
or live business data is authorized.

| Reference | Covered portion | Not established by this packet |
| --- | --- | --- |
| CAT-04 | Whole serial input, duplicate identity, exact original trace and wrong-serial refusal | Full successful receiving, sale and valid entitlement-bound return workflow |
| CAT-08 | Fractional serial/invalid eligibility before activation; prior usable catalog preserved | Recursive kits, ingredient conversions and the rest of catalog acceptance |
| PUR-06 | No sellable release for invalid serial/unit/SKU; preserve genuine held custody | Complete lot/inspection/substitution/PO resolution and purchasing acceptance |
| T11 | Validated serial capability, permanent history and qualified/pending offline identity | Full T11 catalog implementation/verification |
| LF-CAT-06 | Assigned current local coverage label | An original quotation/citation: its original source is unavailable |

Original citations are indexed in `fixtures.json.sources`, including
`POS_COMPANY_POLICIES_AND_CATALOG.md` §§1, 6, 8;
`POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§2, 4.2–4.3, 4.5, 5, 7–8;
`POS_PURCHASING_AND_RECEIVING_DESIGN.md` §§1–2, 4, 6, 9; and
`POS_TEST_AND_QUALITY_PLAN.md` §§2–5, 7, 9–10. The three assigned owner directives
retain independent design, current Master authority, synthetic production
verification and the separate unrun device/owner campaign. No full original
scenario, complete feature, 141-scenario inventory or readiness verdict is closed.

## D1 — assigned chosen behavior contract (1 November 2026)

The following is an expressly chosen local routing contract for this packet,
**not a quotation or retroactive assertion from the original requirements**.
It settles observable D1 behavior, not native implementation/binding or proof
formats. Original offline/global constraints continue outside this narrow scope.

### D1.1 — Scope and permanent authority

- A genuine NEW ORIGINAL LOCALLY FOUNDED company may explicitly designate its one
  actual original company-native head/issuer as sole serial-registration authority.
  Imported/external/central company registration is not this local positive lane.
- A separately completed immutable root-endorsed serial-authority origin binds
  the actual founding, company and issuer identity. Exactly one authority is
  permanently reserved, including uncertain preparation.
- No reassignment, replacement or independent branch issuer is allowed. Branch
  allocation alone is insufficient. Absent/incomplete/unproved authority remains
  unqualified; losing a reply never frees the reserved authority.

### D1.2 — Original membership and permanent identity

- Actual consumers require the genuine namespace and **exact completed
  registration originals**. DTO equality, a signature alone or matching company
  IDs is not native membership.
- In that authority namespace, **exact code** (case and leading zeros preserved)
  and `serialId` are each permanently unique **across SKUs**, not per SKU.
- `registrationId`, `serialId`, exact code, SKU and authority namespace remain
  permanent across all successors. Case/zero changes are distinct new code inputs,
  never permitted edits/reassignment of an existing identity.
- No inference is made about accepted other-branch/imported namespaces or
  inter-namespace/global uniqueness. Used originals and physical custody cannot
  be erased to manufacture uniqueness or clean history.

### D1.3 — Successors and qualification time

- `registrationId` remains stable. Every successor has a **fresh `publicationId`**
  and completed revision equal to the **exact immediate completed predecessor's
  revision +1**. Earlier completed originals remain immutable.
- Only qualification interval or a genuinely later publication of the **same SKU**
  may change, with exact native predecessor/membership and current Master CAS.
  An ancestor, incomplete predecessor or equal-field DTO is insufficient.
- Fresh activation/use qualifies exactly when
  `validFrom <= actual authorized authoritative time` and
  `validUntil absent OR actual time < validUntil`: inclusive start, exclusive end.
  Unknown/unqualified actual time grants nothing.
- Native actual time source/precision remains UNBOUND. Client wall time, request
  hints and the exact fixture input instants are not a qualified authoritative clock.
- Expiry denies fresh qualification, not historical original-result recovery.
  It never reassigns identity or rewrites prior stock, receipt, sale or entitlement
  facts. Initial native-publication revision/format is not selected here.

### D1.4 — Signing and activation

- Native head signs with its **own real original native-head authentication**.
  Branch grants, shared-human links, service identities and matching ID text do
  not confer head signing authority.
- Signing/registration creates **no stock, invoice or payment** and does not
  automatically activate. Original requester and actual signer attribution stay
  separate; there is no cashier/cash-custody switch.
- Separate activation requires current local employee
  **CATALOG_ACTIVATE/ADMINISTER under activated policy**, actual current admitted
  device/session/active writer, genuine qualified active serialized whole-unit SKU,
  exact native origin/registration/SKU membership, qualified actual time and
  current Master CAS. Head authentication alone is not employee activation authority.
- Completed signing/native originals from an earlier command survive a later
  rejected/failed activation; do not collapse these separate boundaries into an
  invented all-or-none transaction that deletes originals.

## Fixtures, observations and refusal semantics

All IDs, code values and quantities are synthetic **request/desired-observation
blueprints**, not generated native authority or passing original facts. Every
native origin, namespace, registration, predecessor, authentication, SKU and clock
binding is null/UNBOUND. No accepting credential, signature, proof or native DTO is
supplied. Positive and historical-baseline cases require genuine production
originals first; a seed row or equality check cannot satisfy that prerequisite.

Each stable case/variant in `cases.md` and `fixtures.json` specifies citations,
inputs/actions, layers, profiles, targets and exact semantic assertions. Target
labels are **requirements targets, not discovered API/route names**. Wire them
later without changing inputs/expected behavior. Semantic denial permits refusal
or visibly unqualified pending state where no exact public error subtype was
assigned; it never permits qualified success, hidden activation or fake effects.
Do not invent precedence among multiple simultaneous invalid prerequisites.

When genuine positive prerequisites are eventually bound, the explicitly legal
positive transition **must succeed once**; blanket rejection is not a passing
positive test. Until then it is UNBOUND/NOT_RUN, not PASS, SKIP-as-PASS or a
synthetic valid fixture. Unresolved production names/formats/limits are recorded
separately and never used as guessed expected values.

For every registration/signing/activation-only or rejected release/return variant,
the independent business delta is **ZERO** for owned/sellable/held/reserved stock,
inventory value, supplier invoice/obligation/settlement, drawer cash, customer sale
and return entitlement. Administrative reservation, signing/publication, result,
audit and outbox effects are inspected separately and can occur only at their
specified genuine command boundary. Zero business effects do **not** mean zero
audit or permission to erase earlier administrative originals.

The held-custody vector is conditional on an explicit genuine custody baseline:
two supplier-owned units held, zero sellable/owned units, no invoice/payable and
EGP `125000` minor units in the drawer. Registration adds zero to every component;
thus held remains `2`, sellable remains `0` and cash remains `125000`. Physical
custody is never fabricated by signing; full receiving/invoice/payment execution
is separate. Observe real independently readable ledgers/results, not only command
returns, a mocked call counter or the supplied blueprint.

## Original recovery and concurrency

Durably save original operation ID, actor and exact semantic request before first
state-changing send. Same original returns one original outcome/effect;
same ID with different payload/actor cannot overwrite or silently fork it.
Current authority is rechecked at serialized commit; stale Client grants or ACKs
are never authority. Permission revocation and commit have only the permitted
serialized outcomes. Safe historical lookup is expressly scoped/currently
authorized and never revives tokens or retags originals.

`NOT_RECORDED` means current authoritative lookup found no committed/known record,
not conclusive proof that an earlier handler cannot commit. **Safe same-original
resubmission through the serialized identity protocol is allowed**. Do not import
a lookup-only policy from another specification. `IN_PROGRESS` and transport
`OUTCOME_UNKNOWN` preserve original pending identity; none permits fresh competing
issuer/registration/publication/operation IDs. Missing recovery tails remain
explicit unknown/reconciliation, not automatic new execution or zero-loss claims.

## Execution matrix and gaps

Required whole-case boundaries are L2 real production storage/fresh independent
reads, L3 protected same-device and genuine local RPC/native authority, L4 actual
app journeys and L5 faults/security/races; L1 arithmetic/input checks are
supplemental. No domain-only, in-memory, training or simulated central boundary
establishes native/production acceptance. Execute on Windows, macOS, Android,
iPhone and iPad as all applicable Master/Client roles; critical permission,
original-recovery and lifecycle journeys require explicit ordered platform pairs
and protected one-device variants. No pair/device/native compatibility result is
claimed here; minimum OS/device/runner prerequisites remain UNBOUND.

Use named N0–N7 profiles as declared per case, real production drivers, controlled
barriers, durable restarts and bounded failure schedules. Process termination and
actual power/device shutdown are distinct. Emulator/simulator/physical/peripheral
and owner acceptance stay separate **NOT_RUN** campaigns; missing integration,
known defects or failed required non-device automation cannot be deferred as passes.

Concrete UNBOUND items `U-01`–`U-08` in `fixtures.json` cover actual native founding/
issuer/root origin, completed originals/membership/initial contract, own-head and
Master authority, actual time source/precision, unsupported other namespaces,
custody/history/native faults/recovery, public limits/status/route mapping and the
unavailable original LF-CAT-06 source. D1's scoped exact uniqueness, permanent
successor identity and half-open interval are resolved requirements, not unknowns.

## Freeze and correction policy

Artifact checks validate JSON, stable IDs/references, exact quantity/interval/
successor arithmetic, non-effect vectors, source hashes and publication privacy.
They **do not execute application code or qualify a native fixture**. Freeze hashes
cover only this version's three payload files; `FREEZE.json` does not hash itself.
All execution outcomes remain NOT_RUN and source revision/evidence are null.

Preserve this version's inputs/actions/assertions/results during separate binding
and execution. A requirement clarification or specification correction needs a
new independently derived version with rationale, retaining this original freeze
and any actual prior result. Never weaken frozen expected outcomes to fit code.
