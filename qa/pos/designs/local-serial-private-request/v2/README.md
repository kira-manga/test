# Private local serial requests — supplementary freeze v2

**Version:** `local-serial-private-request-v2`  
**Frozen:** 2 November 2026, before execution  
**Execution:** NOT RUN; tested implementation revision not assigned

**Predecessor:** [V1 freeze](../source-manifest.json), preserved unchanged.
[Reconciliation rationale](rationale.md) records exact retained and corrected expectations.

This is a bounded supplement for the employee-private serial-publication request
boundary. It covers exact authenticated requester binding, substituted request or
history refusal, original-employee retry/review/recovery, current revocation and
separate native company-head approval. It does not replace the existing serial
freeze or discharge a whole original business scenario by itself.

The authoritative behavior input is [Private local serial-publication requests](../../../contracts/local-serial-private-request.md).
Original authority, attribution, approval and recovery requirements remain
applicable. [cases.md](cases.md) fixes actions and observable oracles;
[fixtures.json](fixtures.json) fixes synthetic identities, content, comparison
anchors and effect counts. [source-manifest.json](source-manifest.json) identifies
the requirement inputs and hashes these v2 artifacts.

## Requirement citations

Contract references identify paragraphs by their opening words; they do not add a
new protocol or replace the source.

| Reference | Source and required behavior |
| --- | --- |
| C1 | Contract, “Before a private serial-publication request…”: actual Master authentication and durable binding of employee to exact company, kind, publication ID, entity ID and content; no replacement requester adoption |
| C2 | Contract, “Preparation retries…”: original employee with current Master employee/session/device/policy state; no private disclosure or new effects on denial; preserve originals; a supervisor projection cannot expose or adopt the private request |
| C3 | Contract, “Native company-head approval…”: independently authenticate actual named head; exact-original signing requires no branch activation grant, preserves requester and does not activate registration |
| C4 | Contract, “Re-presented request or history data…”: compare to retained native original; reject substituted target/content/requester/history member/settled head/lifetime; unbound originals stay unavailable; cancellation/uncertainty/restart preserve identity |
| C5 | Contract, “Any native planning…”: planning before protected binding has no durable publication/signing effect; bind exact planned original before preparation |
| C6 | Contract, “Preparing a new original…”: exact-target catalog administration permission governs new/repeated preparation; original-account private review/result recovery requires current employee/session/device eligibility and absence of matching explicit recovery deny, independently of catalog activation permission |
| O-ID | [POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md](../../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §5 Device connection and employee identity, §7 Tokens and permission enforcement, §8 Switching users without data leakage or misattribution: actual session actor, current Master grants and protected unresolved attribution |
| O-ACCOUNT | [POS_OPERATIONAL_SPECIFICATION.md](../../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 Accounts, ownership and everyday access: branch-local identity, fresh session on another admitted device and approver's own authentication |
| O-RECOVERY | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §4.2 Local authentication and approvals, §5.1 Candidate transport-neutral envelope, §5.3 Result/recovery statuses, §5.4 Typed error taxonomy: stable original actor/content, scoped recovery, no supplied actor authority, safe refusal without replacement |
| O-CASES | [POS_ACCEPTANCE_SCENARIOS.md](../../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): OWN-01–03, REL-03–04, CFG-02–05 and UX-06–07, only identity/private-access/approval/recovery obligations mapped in cases |
| O-QUALITY | [POS_TEST_AND_QUALITY_PLAN.md](../../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §2 Non-negotiable invariants, §3 Test pyramid and harness contracts, §4 Fixtures/platform roles, §5 Required command expansion, §7 Room/storage gates, §9 Authentication/tenancy/security, §10 Fault/race/recovery matrix and §14 OS matrix |

## Preparation and original-result recovery

Preparing a new original or retrying preparation requires current catalog
administration permission for the exact target. Private review and result
recovery require the original account, current employee/session/device eligibility,
authentic exact original evidence and no matching explicit result-recovery deny.
Removing catalog activation permission alone denies preparation; it does not deny
eligible original `A` review/recovery of unchanged `P0`.

V2 separates those permission checks in fixtures and actions. A matching recovery
deny still refuses private result disclosure, including after commit. A deny for
another target cannot become a blanket deny for `P0`. Catalog-only revocation
never authorizes activation, replacement, another employee's access or native
signing. All original-binding, history, actor and zero-effect invariants remain.

## Execution and evidence limits

Use already-provisioned, isolated synthetic local identities and genuine native
originals. Central services and central verification are outside this supplement.
Readable fixture IDs are immutable test aliases, not claimed wire formats. Native
opaque IDs/history/lifetime values are allocated once during genuine fixture
construction, before adversarial actions. Retain the mapping; never replace an
expected anchor with the candidate under test.

A bounded component test can observe comparison, refusal and transitions in its
own test state. Report it as **L1 unit observation** whenever authentication,
protected storage, native originals or communication is substituted. It cannot
establish authentic requester binding, durable native history, real approval,
crash recovery or Room transaction ordering.

Required non-device integration uses actual Master authentication and protected
same-device access, production Room/SQLite and native publication, history and
head-authentication services. Read durable state through a fresh protected
connection/reader. Real transport variants need separately admitted P2pKit peers;
simulated RPC is not a network run. Observation barriers may delay a real boundary
without replacing production dependencies. Missing or defective required
native/auth/storage paths remain development gaps, not deferred device testing.

Windows, macOS, Android, iPhone and iPad remain required. Record actual minimum OS,
production driver/provider, master/client roles and network profile before a
platform run; this freeze supplies none of those facts. Critical owner/session,
revocation, fault and head-approval cases need protected same-device runs on all
five platforms and explicit supported remote master/client variants. JVM evidence
does not establish Kotlin/Native execution; simulator evidence does not establish
physical iPhone or iPad execution. Track unexecuted runtime/device variants
separately under the deferred runtime campaign.

For each stable variant ID retain frozen version, fixture mapping, implementation
revision, actual layer, platform/roles/minimum OS, network/fault schedule, response
and disclosure, independent before/after native original and protected requester
evidence, approval/activation/effect counts, and actual PASS/FAIL/NOT RUN/BLOCKED
outcome. Specification-format checks and fixture construction are not application
test passes.

## Coverage gaps and revisions

No application, Room, native SDK, RPC, installed-platform or physical-device case
has been executed for this supplement. It does not cover unrelated serial
allocation/business activation, stock serials, the full permission engine,
whole-system backup restore, master replacement, all 141 scenarios or all 79
gates. Mapped gates receive bounded serial-private coverage only. Exercise a
separate supervisor projection if exposed; its existence is not required by this
contract, and its absence does not excuse private-route checks.

No owner decision is needed for the behavior. Protocol field names, genuine
native fixture construction and platform minimums are executor prerequisites;
they cannot change these oracles. If a real fixture cannot be constructed,
preserve the failed prerequisite and affected NOT RUN cases. Fabricated history
cannot establish the native-original comparison proof.

V2 inputs, actions and expected outcomes are frozen. V1 remains unchanged.
Further corrections require a separately justified new version retaining v1/v2
and earlier results.
