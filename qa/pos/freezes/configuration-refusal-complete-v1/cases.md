# Cases — configuration-refusal-complete-v1

All 12 groups and 21 public-handler fixtures are `NOT_RUN`.
Version is `READY_FOR_FREEZE`; production bindings and authentic native
custody are `UNBOUND`. Scope/gate references are #35/#51; device-dependent
execution remains in #63.

Source sections below refer to
[LOCAL-CONFIGURATION-REFUSAL-RECOVERY.md](../../contracts/LOCAL-CONFIGURATION-REFUSAL-RECOVERY.md)
unless marked “stale-original,” meaning
[LOCAL-CONFIGURATION-STALE-ORIGINAL.md](../../contracts/LOCAL-CONFIGURATION-STALE-ORIGINAL.md).
No other command types are included.

The prior stale-only **CFG-022 retirement-unsupported recovery expectation is
historical and superseded for retirement by this explicit extension**. Preserve
that prior freeze. Other genuine unsupported history remains held.

## Setup and assertions shared by CFR-001–CFR-008

Use the fixture's exact synthetic original BEFORE state and command through the
real `local.configuration.write` v1 public handler. The Master independently
validates the interactive employee's current session/device, branch and
ADMINISTER plus WAREHOUSE_CONFIGURE, TENDER_CONFIGURE or
SUPPLIER_ADMINISTRATION. All IDs/names and other validation are valid.

Original authority binds branch, actor, target, previous domain revision
(0 for absence), exact semantic payload, original operation identity, reason
`local.configuration` and no monetary/base/owner limit. Use existing canonical
request/result codecs unchanged. Fixture decimal strings and `KIND:UUID`
labels are specification notation, not a new wire format.

For every fixture, independently observe:

1. Exact CAS equality against original storage revision. Null matches only
   absence; domain revision never substitutes for storage.
2. Entire semantic result: `expected.result`, including code, id and revision.
   Every refusal has null id/revision. Successful result revision is domain.
3. Exact complete resulting target definition, existence and storage/domain
   revisions from `expected.target`. Refusal preserves BEFORE or absence.
4. Exact `expected.resultResources` set: AUTHORIZATION(original actor), target,
   original BEFORE authorizedBy when present; warehouse additionally STOCK(target).
   Duplicate AUTHORIZATION identities collapse while STOCK remains distinct.
   No extra, missing, unrelated or wildcard resources.
5. For refusal, zero target/business aggregate writes, claims or domain jobs;
   no approval/final deadline. Capacity refusal performs zero increment,
   overflow or partial write. Recovery performs no new decision. Compare
   storage/business-effect observations, not only response codes.
6. Success writes the exact requested names/flags and expected revisions; it
   does not become an eligible retained-refusal case.

Test layer: production public handler with observable local storage/resource
effects. Local network only; central services held. Actual handler binding,
supported platform/minimum OS are `UNBOUND`. All names, flags, before/after
revisions, CAS, result and resources are literal in [fixtures.json](fixtures.json).

## Public-handler matrix

W/T/S denote warehouse/tender/supplier. M is
9223372036854775807; M−1 is 9223372036854775806; M−2 is
9223372036854775805. `d/s` denotes domain/storage.

| Group | Literal fixture parameters | Exact result and target observation | Source section |
| --- | --- | --- | --- |
| CFR-001 | W active=true, T/S active=false; BEFORE d/s (M−1)/M, CAS M | `configuration.capacity_required, null, null`; all definitions/revisions unchanged. T/S inactivity does not create retirement priority. Resource aliases actor=target W, actor=original authorizer T, target=original authorizer S yield exact sets of 3, 2, 2. | Complete refusal decisions; stale-original Authority and affected resources |
| CFR-002 | W active=true, T/S active=false; BEFORE d/s (M−1)/M, CAS M−1 | `configuration.stale_revision, null, null`; unchanged. Saturation cannot override stale; domain is not CAS. | Complete refusal decisions |
| CFR-003 | W/T/S active=true; BEFORE d/s (M−1)/M, null CAS | `configuration.stale_revision, null, null`; unchanged. Null never matches a present saturated target. | Complete refusal decisions |
| CFR-004 | W requested active=false; saturated BEFORE; CAS M, M−1 or null | `warehouse.controlled_retirement_required, null, null` for every variant; unchanged. Retirement precedes matching capacity and stale. Matching variant has actor=target=original authorizer; exact resources remain AUTHORIZATION plus STOCK. | Complete refusal decisions |
| CFR-005 | W requested active=false; absent BEFORE; CAS null or 0 | Retirement-required, null id/revision; absence preserved even with matching null. Ordinary configuration never creates an inactive warehouse. No original-authorizer resource exists for absence. | Complete refusal decisions |
| CFR-006 | W/T/S active=true; BEFORE d/s (M−2)/(M−1), CAS M−1 | Applied with exact target id and result revision M−1; resulting d/s (M−1)/M. One final legal increment succeeds; no early capacity refusal or swapped storage/result revision. | Complete refusal decisions; stale-original Requests and decisions |
| CFR-007 | W/T/S active=true; BEFORE d/s 4/5, CAS 5 | Applied with exact target id, result revision 5, resulting d/s 5/6. Matching non-saturated originals cannot recover any of the three refusals. | Recovery and preservation; stale-original Requests and decisions |
| CFR-008 | W requested active=false; ordinary BEFORE d/s 2/3, CAS 3 | Retirement-required with null id/revision; d/s 2/3 and exact definition preserved. Used for a lawful later name-edit recovery control. | Complete refusal decisions |

These numeric outcomes follow storage = domain + 1. Only CFR-006 increments:
M−2 becomes domain M−1, and storage M−1 becomes M. Saturated originals have
domain M−1, **not domain M**. All large values remain exact decimal strings;
no floating-point conversion is allowed.

## Native recovery obligations

Native tests require a genuinely retained original generated by the production
Master command pipeline, durable storage and public recovery/protected-release
route using synthetic local data. No handcrafted bytes, five-row bundles or
fixture JSON can substitute for a genuine original.

Original BEFORE, authority, canonical request, exact result bytes/hash,
deduplicated resources and all earlier dependencies must be authentic and
complete. All five nonbusiness mutations—operation/result, journal, audit,
ordinal-0 journal-upload outbox and branch advance—must close their literal
ownership, BEFORE/AFTER images, hashes, sequence, epoch and earlier dependencies.
Counting five changes is insufficient. Current Master access at release is a
separate proof. Native custody/platform/minimum OS remain `UNBOUND`;
all four groups remain `NOT_RUN`.

| Group | Finite actions/parameters | Exact observable recovery requirement | Source section |
| --- | --- | --- | --- |
| CFR-009 | Each literal retained stale, capacity or retirement original. Also genuine later active warehouse name update after CFR-008, and active creation after original absent-retirement CFR-005-N; exact later commands/results are in fixtures. | Every applicable original refusal is supported and returns its byte-identical original result/resources with valid current access. Keep original BEFORE-authorizer/absence dependencies, not latest state. Later targets stay unchanged by recovery. No second decision/business effects. | Recovery and preservation |
| CFR-010 | For every literal original, candidate retained codes are the other two codes; for matching non-saturated success controls all three refusal codes are invalid. Use the fixture's explicit challenge map. | No mismatched subtype/code may be accepted or disclosed as an authentic supported original, even if altered code/encoding/hash is internally coherent. Active W cannot recover retirement; stale saturated T/S cannot recover capacity; inactive W cannot recover stale/capacity; non-saturated matching targets cannot recover any refusal. No rewrite/reclassification/business effects. | Recovery and preservation |
| CFR-011 | Capacity W/T/S, stale W/T/S, present/absent retirement: identical duplicate, reply lost after durable commit, process restart after durable commit. Separately lose session, device, ADMINISTER, target permission or branch access, then restore valid access. | Authorized release returns identical original bytes/resources after each failure. No second original decision/five-mutation bundle or target edit. Lost authority discloses no protected result, authorizes no new operation and never erases uncertain originals. Restored access still requires authentic complete original proof. | Recovery and preservation; stale-original Bounded recovery and immutable originals |
| CFR-012 | Missing/uncertain original component, authority mismatch, bytes/hash mismatch, wrong custody/dependencies, resource mismatch, forbidden business effect, genuine unsupported subtype/history, mixed uncertain history. One literal corrupt saturated pair uses domain M/storage M. | Invalid proof is never accepted/released. Domain M/storage M cannot become a valid capacity original. Missing/uncertain sources remain held, never empty acceptance. Genuine unsupported history stays held/unsupported and is not labeled malformed solely for unsupported subtype. Preserve authentic originals; no rewrites/business effects. | Recovery and preservation; stale-original Authority and affected resources / Bounded recovery and immutable originals |

CFR-009's saturated later-edit branch stays `UNBOUND` until a lawful genuine
local workflow is identified. Never simulate it by incrementing past M,
downgrading storage or mutating protected originals. Its immediate authentic
capacity recovery is still required.

CFR-010/CFR-012 challenges use disposable derived candidates and preserve the
authentic baseline; changed candidates are not authentic originals. Resource
challenges include missing warehouse STOCK, added tender/supplier STOCK,
missing required AUTHORIZATION, extra unrelated/wildcard authority and latest
instead of original authorizer. Transport rejection-code names are not defined
by the assigned contracts and are not invented here.

Freeze before wiring/execution. Actual results must record case/version,
tested revision, production binding, platform/minimum OS, prerequisites,
network/failure variant and evidence with distinct NOT_RUN/BLOCKED/FAIL/PASS.
[OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md)
does not permit missing production implementation or failed required non-device
tests to be deferred into #63. Central implementation/verification stay held.
