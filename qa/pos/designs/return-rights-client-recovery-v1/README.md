# Return-rights client recovery — design v1

State: **DRAFT_AWAITING_REVIEW**. Every case and integration obligation is
**NOT_RUN**. This version is not frozen, and no tested revision or execution
evidence is claimed.

This focused design specifies the additive Catalog action, canonical request
boundary, original client journal retention, conservative continuation hint and
minimal original-result presentation. It supplies independently calculated
synthetic bytes and expected observations. It does not repeat the complete
publication grammar or native activation acceptance suite.

The cases are in [cases.md](cases.md); exact data and observation matrices are in
[fixtures.json](fixtures.json). `NOT_RUN` has the original quality plan's
`NOT RUN` meaning: a planned check with no execution evidence.

## Requirements and coverage

| Reference | Authoritative source sections | Focused coverage |
| --- | --- | --- |
| CR-COMMAND | [Client recovery contract](../../contracts/LOCAL-RETURN-RIGHTS-CLIENT-RECOVERY.md), Compatible command and client action | Exact existing activation bytes; new action; old SKU action/target; no approval selector; journal retention; no generic preparation |
| CR-HINT | Client recovery contract, Conservative continuation hint | Actual branch permission target; same company; missing support and explicit denial; recovery separate from new authority |
| CR-RESULT | Client recovery contract, Minimal original-result rendering | Complete saved-request/reference join; code/flag/revision agreement; actual refusals versus reserved signature syntax; historical selector and fresh read |
| CR-GAPS | Client recovery contract, Verification boundaries | Controlled checks cannot qualify genuine signing, storage, RPC, OS or business ledgers |
| A-COMMAND | [Activation contract](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md), Public commands and reads | Ordered activation and historical read bytes; canonical decimal revision strings |
| A-RECOVERY | Activation contract, Atomic persistence and recovery | Original operation result; separate current recovery authority; original CAS; unchanged business effects |
| A-RESULT | Activation contract, Version-one result fields | Minimal result/reference field order and types; applied active revision only; no signed terms |
| P-WIRE | [Publication contract](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md), Published definition and Version-one public wire boundary | Small canonical definition/envelope; independent RETURN_RIGHTS domain digest; bounded synthetic syntax without trust |
| O-ID | [Original blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 5.1–5.4, 7–8 | Stable operation/actor/scope, canonical 64-bit revision strings, lookup/retry/ACK and protected recovery |
| O-RIGHTS | [Original company policy](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §5; [original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §8.1; blueprint §4.6 | Documentary policy is not actual eligibility, a claim, refund, stock disposition or a replacement for promised rights |
| O-QA | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), Test-design separation; [original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–11, 16 | Independent expectations, real integration, explicit unrun layers and owner acceptance |

The relevant original business references are **CFG-05/06, RET-11/13,
OWN-01/02, TAX-07 and REL-03/04/07/08/09/10**. Applicable engineering gates are
listed per case. These cases cover a prerequisite only. They do not close those
business scenarios or prove full local readiness. RET-01/09/10/12 and the remaining
actual sale/receipt/classification/claim/entitlement obligations remain in their
own broader verification scope.

## Fixture interpretation

All UUIDs, notices, definitions and reply bodies are synthetic. The documentary
HTTPS reference uses `example.invalid` and must not be fetched. The signature is
exactly 128 lowercase hexadecimal characters supplied only to test syntax and
identity joins. It was not produced by a native company owner and is not evidence
of valid Ed25519 trust. No accepting verifier, caller-supplied trust root or fake
native success is authorized by these fixtures.

Each definition fixture records its exact canonical JSON, exact signed-envelope
JSON, UTF-8 lengths and independently calculated SHA-256 of
`ukkera.company-return-rights/v1\n` plus that definition JSON. Bare-definition
and envelope digests are deliberately different negative join fixtures. The
initial request retains expected local revision `"0"`; its valid minimal applied
reply has revision `"1"`. The precision fixture uses `"9007199254740993"` and
requires exact increment to `"9007199254740994"`. A saved expected revision of
`"9223372036854775807"` cannot produce an applied presentation.

`canonicalJson` strings are the actual UTF-8 wire inputs after reading the fixture
file. The enclosing, indented fixture document is not the command payload.
`outerCode` and `outerCommitted` describe the recorded-reply inputs; they do not
define a new transport wrapper. Observation labels such as
`validated_documentary_activation` are oracle descriptions, not new product
enums or required literal UI text. UI wording must communicate the specified
meaning in English and Arabic.

The assigned contracts do not publish the client's serialized journal schema or
the kernel's semantic-digest byte encoding. Journal fixture metadata names the
original logical values to preserve. Capture the real original semantic digest
when the journal is constructed, then require exact equality on every round-trip
and continuation. Do not substitute the publication's body digest for it. This
design tests retention, not an invented digest serialization.

The old `CATALOG_ACTIVATE` action remains bound to `local.configuration.write` v1
and its exact company-SKU target. Its full positive SKU/price input grammar is
outside the assigned new request contract; the positive legacy workflow is an
explicit unbound compatibility obligation, not an invented passing fixture.
Cross-labelling the exact return request is independently bindable here.

## Required layers still unverified

| ID | Required genuine dependency/observation | Planned layer and variants | State |
| --- | --- | --- | --- |
| RRC-G-01 | Native completed-output staging from an independently authenticated original company owner, genuine installed trust and exact scope/domain. Missing/unknown/negative trust cannot activate; the current negative basis is `SOURCE_UNAVAILABLE`, not a fabricated durable signature refusal. Caller raw JSON cannot acquire signing authority. | Native signing and application integration; supported platforms; same/wrong company; missing support | NOT_RUN |
| RRC-G-02 | Real Master, production Room/SQLite and admitted encrypted RPC/protected same-device adapter. Recover exact original operation/result after lost response/ACK; retain original bytes/actor/device/CAS. Independently inspect publication/pointer/result/audit/outbox and unchanged sale, claim, entitlement, stock, tender, refund, cash and customer-balance ledgers. | L2/L3/L5; ALL-MASTER/ALL-CLIENT; N1/N2/N3/N4/N5; Q-DB-03/04/06 and Q-SEC-01/02 | NOT_RUN |
| RRC-G-03 | Current identity/device/branch and original ownership or explicit recovery delegation enforced by real Master. Permission/revocation serialized with protected activation/commit and policy disclosure; denied disclosure stays denied even when minimal original receipt recovery is allowed. | L2/L3/L5; N4/N7; Q-SEC-04/06/09; Q-RES-01/02 | NOT_RUN |
| RRC-G-04 | Actual durable client journal, process restart, supported migration/restore and fresh authentication. Retain original pending work without cross-user exposure, device-key cloning, bearer-token resurrection or automatic new activation. Legacy SKU command/action/target and old journal representations remain compatible. | L2/L3/L4/L5; N3/N4/N5/N6; Q-DB-02/08/09/10; Q-RES-08/09/10/13 | NOT_RUN |
| RRC-G-05 | Installed application path from accepted minimal receipt to fresh protected historical reader; replacement does not redirect to the current publication. English/Arabic documentary messages; Back/close/ACK, logout and lifecycle do not expose terms or grant authority. | L4/L6; Windows/macOS/Android/physical iPhone/physical iPad as clients and masters where applicable; Q-NAV-01/03/06/07/10 | NOT_RUN |
| RRC-G-06 | Actual owner/device acceptance and applicable physical lifecycle/restore observations. Controlled gateway and shared codec results cannot qualify real native devices or all ordered platform pairs. | L6 and separate owner hands-on acceptance; REL-07/09 and original quality plan §§4.3/14 | NOT_RUN |
| RRC-G-CENTRAL | Genuine central authoring/distribution/ingestion/recovery obligations. Local receipt rendering is not central publication or verification. | Central phase remains held pending actual local owner testing and separate explicit authorization | NOT_RUN |

L1 checks may use controlled reply and permission inputs to inspect public client
observations. Such controls must be identified as controls and cannot replace the
production boundary named in the table. No successful native or durable activation
is implied by a syntactically accepted fixture or a rendered reply.

## Freeze and execution rules

Review the cases and exact fixture bytes before freezing this version. Execution
must use the frozen inputs, expected classifications, field joins and side-effect
assertions unchanged. Record tested revision, fixture version, platform/role,
network/failure profile, observed result, evidence and remaining layer gaps for
each run. A correction needs a separately derived, separately versioned rationale;
retain the earlier expectations and any earlier result.

No central work, runtime execution, native signing, durable integration, physical
acceptance or business ledger verification was performed for this draft.
