# Structured original retail return promise — candidate v1

Status: `CANDIDATE_FROZEN`; application execution: `NOT RUN`.

This candidate specifies three optional, explicit day fields on the existing
original retail commercial return promise. It covers authoring validation,
canonical scalar representation, preservation in the original signed material
and the quote-capture descriptor, and retained-history compatibility. It does
not establish legal eligibility, actual delivery, entitlement, refund authority
or a new native signing authority.

The assigned technical extension is recorded in [CONTRACT.md](CONTRACT.md).
The independently specified inputs and assertions are in [fixtures.json](fixtures.json)
and [cases.md](cases.md). [source-manifest.json](source-manifest.json) records
the requirement mapping; [freeze.json](freeze.json) identifies the frozen content.
An unresolved host-format dependency remains `UNBOUND`, not passing evidence.

## Bound behavior

- `changeOfMindReceiptWindowDays` is optional; when specified it is an integer
  from 14 through 2147483647.
- `defectiveReceiptWindowDays` and `defectiveResolutionDays` are either both
  unspecified or both specified. Their respective ranges are 30 through
  2147483647 and 1 through 7.
- Missing or null authoring values are unspecified. Canonical output omits
  unspecified new members. It never invents 14/30/7 from text, category or
  a later documentary policy.
- Original identity, revision, category and literal English/Arabic terms remain
  intact. Captured explicit values remain attached to the original promise.
  A later promise or later current rights publication cannot rewrite them.
- A legacy literal-only promise remains literal-only and unqualified for any
  automatic period-based return decision. Its retained signed bytes are never
  rewritten to add nulls, periods or a newer format.

The signed-32-bit day range is part of the assigned technical boundary and
matches the existing publication contract's day scalar. It is an engineering
limit, not a legal maximum. The three field names, presence rules and
minima/pairing also come from the assigned behavior extension. The original
requirements supply the commercial promise, continuing-rights and
immutable-history obligations.

## Unresolved boundaries

| ID | Unbound choice or evidence |
| --- | --- |
| U-HOST | The exact existing optional-promise host fields, container, canonical member order, protocol/schema version negotiation and whole signed/quote wire bytes have not been assigned. No complete host golden bytes are fabricated here. |
| U-SIGN | The original promise's signing domain, authoring action/permission, original signed wrapper and exact capture command/result paths have not been assigned. The later RETURN_RIGHTS purpose is not reused. |
| U-RAW-NULL | Null authoring semantics and omitted canonical output are bound. Whether a raw signed input with an explicit null is admitted or refused must follow the original signed-host contract. Its bytes must never be normalized to obtain acceptance. |
| U-LEGAL | Calendar-day versus elapsed-time computation; inclusion of receipt/claim days; cutoff time; deadline start for resolution; timezone/DST handling; extensions/tolling and legal case applicability are unspecified. This candidate calculates no dates. |
| U-JOIN | The protected original sale/portion/category/customer-receipt evidence join and precedence/composition of original promises with later legal or warranty rights remain separate qualification work. |
| U-LEGACY-GOLDEN | Exact authentic legacy signed-host and quote descriptor golden inputs require an assigned behavior-only compatibility profile, frozen before execution. Semantic fixture values and byte-preservation equality oracles are already fixed. |

An executor may bind frozen semantic fixture roles to real APIs, storage and
communication. Binding a missing wire profile or choosing a legal convention
requires a separately versioned public clarification and independent new fixtures;
it is not permission to alter this version's expected results.

## Verification scope

L0/L1 data and codec checks, applicable genuine L2 persistence and L3 protected
same-device/admitted-RPC capture checks remain required. Native UI/device campaigns
are specified separately from implementation closure under the device-verification
directive. No application, build, central service, native ceremony, emulator,
simulator or physical device was executed for this candidate. No original RET
scenario or Q-gate is declared passed by writing this specification.
