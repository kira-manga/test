# Catalog unit authoring — candidate v1

Status: `NOT_RUN`. This is an unfrozen requirements-derived candidate for the
shared new-stocked-SKU unit/pack entry in #17/#62. It specifies inputs and
observable expectations; it contains no application execution result.

The entry must retain an explicit base unit's exact identity, literal code,
dimension and precision. An optional source/pack unit contributes its own exact
definition and a product-specific, same-dimension conversion expressed as base
units per source unit. Review, completed native content and durable staged
content must agree exactly. Preparing, approving and staging have zero stock,
payment and activation effects.

## Files and freeze boundary

- `cases.md`: stable case IDs, actions, exact expectations, layers and variants.
- `fixtures.json`: synthetic values and independent numeric/string oracles.
- `requirements-map.csv`: case-to-contract/scenario/gate mapping and coverage limits.
- `status.json`: every case and required run variant starts at `NOT_RUN`.

Freeze the cases, fixtures and mappings before execution. Preserve this version
when a later independently derived correction is necessary. Record actual
environment, tested revision and outcome separately. A controlled port proves
only the behavior exercised at that port; it cannot establish genuine native
signing, completed-history authority, Master persistence, RPC or restart safety.

## Requirement citations

| Key | Source and section |
| --- | --- |
| AUTHOR-ENTRY | `../../contracts/LOCAL-CATALOG-UNIT-AUTHORING.md`, **Entry and review** |
| AUTHOR-COMPAT | `../../contracts/LOCAL-CATALOG-UNIT-AUTHORING.md`, **Compatibility and authority** |
| AUTH-VALUES | `../../contracts/LOCAL-CATALOG-UNIT-AUTHORITY.md`, **Signed definitions and compatible values** |
| AUTH-WIRE | Same contract, **Canonical publication fixture contract** |
| AUTH-ADMIT | Same contract, **Authoritative admission and immutable history** |
| AUTH-SNAPSHOT | Same contract, **Read-only native snapshot boundary** |
| AUTH-VERIFY | Same contract, **Verification boundaries** |
| LF-CAT-03-CONTRACT-REFERENCE | AUTH-ADMIT's reference only; original gate wording remains unassigned |
| ORIGINAL-CATALOG | `../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, **6. Composable product catalog** |
| ORIGINAL-POLICY | Same original, **1. Company head, delegation and configurable limits** |
| ORIGINAL-VALUES | `../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:34-41`, value contracts; `:121-124`, catalog integrity rows |
| ORIGINAL-CAT | `../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md:171-178`, CAT-02/03/08/09 |
| ORIGINAL-QUALITY | `../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, **2–6**, **7**, **9–10**, **12**, **14** |
| OWNER-SEPARATION | `../../requirements/OWNER-DIRECTIVE.md`, **Test-design separation (mandatory)** |

Scenario mapping denotes partial coverage. These entry cases do not complete
CAT-02 receiving, CAT-03 weighted scanning, CAT-08 kit/ingredient validation or
CAT-09 a controlled tracking migration. Full receiving, pack selling, quoting,
collection, sales, restoration, evidenced mass/volume and the four activity
workflows remain required. Central work and owner/platform acceptance remain
separate; no result here satisfies #61 manual acceptance.

## Required run surfaces

`COMMON` means supported shared JVM/native contract targets. `CMP-ADMIN` means
the actual shared editor on Windows, macOS, Android, iPhone and iPad, with Arabic
and English. `NATIVE/JOURNAL/RPC` means the original native-local publication
owner, actual employee journal/current Master persistence and protected
same-device or admitted LAN RPC as applicable. Physical iPhone/iPad and actual
OS termination are distinct from simulator or process-only checks.

N0 is a healthy provisioned local baseline. N1/N2 remove WAN/central and optional
standby while preserving the healthy provisioned local Master. N3 partitions the
Client from Master. N4 duplicates/reorders delivery or loses a response. N5
introduces process/OS termination or durable-storage failure. N7 changes or
invalidates configuration/permission/history. These are the original quality
plan's profiles; none authorizes a fake central or an accepting authority fallback.

## Public-contract questions

1. `AUTH-ADMIT` names LF-CAT-03, but its original gate wording is not present in
   the permitted original requirement files. The mapping records the contract's
   reference only. An assigned public requirement is needed to claim that gate's
   complete coverage.
2. The authoring contract does not prescribe a textual grammar for mathematically
   integral input spellings such as `01`, `1.0`, `+1` or exponent forms. This
   candidate fixes unequivocal positive-integer inputs and unequivocal invalid
   values. It does not invent acceptance or rejection of those spellings.
3. The assigned wire contract does not fully enumerate the nested conversion
   object's JSON field order/spelling. Pack cases assert exact public conversion
   values, not an invented conversion byte golden. The legacy and base-only
   publication goldens use the fully specified field order.

These questions leave the specified cases usable for freezing; they are not
passing evidence and do not permit an executor to add a weaker oracle.
