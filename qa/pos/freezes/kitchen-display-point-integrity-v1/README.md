# Local DISPLAY storage-point integrity supplement

Specification: **kitchen-display-point-integrity**, **1.0.0-candidate**.
Status: **REVIEW_READY, NOT_FROZEN**. All 20 variants are **NOT_RUN**;
tested revision, runtime, observed results and evidence are unset.

This small supplement specifies equality and integrity observations for a
detached real-SQLite retained-intent point read. Its opaque synthetic bytes are
storage specimens only. They do not constitute FOOD tickets, recorded originals,
authenticated producer lineage or actual kitchen delivery.

[cases.md](cases.md) contains the actions and exact outcome classifications.
[fixtures.json](fixtures.json) supplies every literal selector, typed stored
cell, byte sequence, digest and expected result. Freeze these files before wiring.
Preserve this version if a separately justified specification revision is needed.

## Declared requirements

- [Local FOOD kitchen-execution admission](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md),
  **Local DISPLAY retained-intent binding**: exact original selector, scalar
  types, body equality/digest/bounds, explicit failure, passive reads and no repair.
- The same contract, **Verification limits**: storage checks cannot qualify
  positive production execution or complete #30; central remains held.
- [Frozen local DISPLAY expectations](../../freezes/kitchen-local-display-v1/FREEZE.md)
  and its [cases](../../freezes/kitchen-local-display-v1/cases.md), specification
  1.0.0: KLD-02, KLD-05.INVALID-DELIVERY and KLD-09.PASSIVE remain whole-case
  obligations with genuine production/platform witnesses.
- [Owner directive](../../requirements/OWNER-DIRECTIVE.md), **Test-design
  separation (mandatory)**, and [QA rules](../../AGENTS.md): independent
  expectations, pre-execution freeze and honest qualification limits.

The declared storage point is the exact branch scope/original operation
ID/one-based requested-job ordinal triple. Scope is the 110-byte ASCII text
`organizationUuid/companyUuid/branchUuid`; operation ID is a 36-byte UUID;
ordinal is an INTEGER in 1–32. Scope, operation ID, kind and hash are SQLite
TEXT. Required kind is `local.kitchen.deliver-v1` within the declared 1–96-byte
kind bound. Hash is 64 lowercase hexadecimal SHA-256 characters. The original's
expected body and the stored BLOB are nonempty and at most 4096 bytes; stored
bytes equal expected bytes and hash to the literal stored digest.

There is no task-revision selector in this specification. A newer fixture row
has a separate original operation ID. No current-task identity is fabricated.

## Trace references and qualification

Original scenario/gate labels below are carried through the assigned frozen
KLD cases. They are trace references; these slices do not qualify those whole
cases or original scenarios/gates.

| Supplement | Frozen case reference | Related original references carried by that freeze |
| --- | --- | --- |
| KLD-POINT-01: exact bytes and repeat reads | KLD-02.S1/S2; KLD-09.PASSIVE | KIT-01/KIT-02/KIT-08, OWN-03/OWN-07; Q-RES-11, Q-NAV-03/Q-NAV-06 |
| KLD-POINT-02: exact selector and missing point | KLD-02.PRIVATE/DIRECT | OWN-03/OWN-07, KIT-01/KIT-08; Q-SEC-01/Q-SEC-04/Q-SEC-06 |
| KLD-POINT-03/04: malformed retained intent | KLD-05.INVALID-DELIVERY; KLD-08.INPUT | KIT-02/KIT-08, REL-03/REL-04/REL-08, OWN-02; Q-DB-02/Q-DB-03/Q-DB-04 |
| KLD-POINT-05: newer row cannot repair older corruption | KLD-05.INVALID-DELIVERY | KIT-02/KIT-08, REL-03/REL-04/REL-08; Q-RES-02/Q-RES-04/Q-RES-09/Q-RES-13 |

**Layer:** supporting detached real-SQLite storage-point integration only.
Future wiring must use the actual point reader and SQLite storage, preserving
the exact semantic cells and expectations. No in-memory result or fabricated
owner/support flag qualifies a slice. Fixture cell labels describe contract
fields; they prescribe no new production schema or public endpoint.

**Platform/network:** no native/platform qualification or admitted Master/RPC
communication is bound here. Actual runtime/storage bindings must be recorded
with any future outcome. Windows, macOS, Android, iPhone/iPad, current
permissions, native producer/owner/source/lifetime, protected cancellation,
real delivery and business/stock/money preservation remain separate unbound
production obligations. Ended ownership must prevent protected disclosure and
cancellation must not become success at those boundaries.

**Failure variants:** exact-selector absence; stored body mismatch, hash
mismatch, empty/oversized BLOB, wrong kind/hash format, wrong actual storage
classes, and older corruption alongside a later valid row. The result oracle
is explicit integrity failure with no successful body/empty result, ordinary
unavailable-source classification, fallback, adoption or repair. Exact native
exception/error spelling is unbound and cannot replace that observable oracle.

**Binding gaps:** if the actual SQLite schema cannot retain a specified wrong
storage class, report that fixture variant UNBOUND with the reason. Do not
coerce the frozen cell, substitute a different defect, change expected values
or count fixture preparation rejection as a passing point-reader test. No new
owner decision is needed to specify these detached slices; broader disclosure
and disable/draining decisions remain unresolved in the governing contract.

Each result requires an unchanged complete seeded outbox row cut after every
read, including raw BLOB bytes and actual SQLite storage classes. The synthetic
selector and expected-body inputs stay unchanged. This fixture contains no
genuine original/order/task/stock/cash records, so those production preservation
claims remain unverified. Lead review and freeze precede separate execution;
no passing result or full KLD workflow qualification is claimed here.
