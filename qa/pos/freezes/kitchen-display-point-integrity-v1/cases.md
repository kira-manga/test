# Local DISPLAY storage-point cases

Specification **kitchen-display-point-integrity**, **1.0.0-candidate**.
**REVIEW_READY, NOT_FROZEN; all 20 variants NOT_RUN.**

The exact typed cells, selectors, opaque bytes and expected digests are in
[fixtures.json](fixtures.json). Requirement citations, layer/platform/network
limits and original scenario/gate trace references are in [README.md](README.md).
All cases derive from **Local DISPLAY retained-intent binding** in
[LOCAL-FOOD-KITCHEN-EXECUTION.md](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md).

## Shared actions and exact observations

Every variant begins with an independently reset detached SQLite fixture.
Materialize `base_row` plus the specified complete-cell replacements, and
observe the actual persisted values, raw bytes and SQLite storage classes
before invoking the point reader. The fixture names are specification labels,
not native API or schema names.

For KLD-POINT-01 through KLD-POINT-04, perform **two sequential reads** with the
identical literal selector and immutable expected body. After **each** read,
the complete seeded outbox row set must be identical to the preceding fixture
cut: same row count, selector, kind, body, hash and all actual storage classes.
Zero outbox inserts, updates or deletes; the supplied synthetic original
selector and expected-body bytes remain identical. Reads do not fix malformed
cells or switch identities. No genuine business record exists in these fixtures.

- **SUCCESS_BYTES:** each read succeeds with exactly the specified raw BLOB
  bytes, length and independently fixed SHA-256 digest. No conversion, truncation
  or adoption of different original bytes is accepted.
- **EXPLICIT_INTEGRITY_FAILURE:** each read explicitly fails integrity; no
  successful body, successful empty result or ordinary unavailable-source
  classification. No fallback to another row, repair, outbox mutation or selector
  change. This is an observable outcome label, not a required native error name.

If several defects coexist, no internal validation order or error precedence
is specified. Every permitted result still satisfies the exact failure and
preservation oracle. Fixture preparation failures and unbound variants are
not point-reader passes.

The selector literals expand as follows (full 110-byte scopes are in fixtures):

- Scope A: organization `11111111-1111-4111-8111-111111111111`, company
  `22222222-2222-4222-8222-222222222222`, branch
  `33333333-3333-4333-8333-333333333333`.
- Scope B: the same organization/company, branch
  `44444444-4444-4444-8444-444444444444`.
- Operation A: `aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa`.
- Operation B: `bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb`.

## KLD-POINT-01 — Exact passive success and bounds

**Sources:** retained-intent binding, exact selector/body/hash/bounds and passive
repeatability; frozen KLD-02.S1/S2 and KLD-09.PASSIVE supporting slices.

| Variant | Exact fixture/read input | Exact result for both reads |
| --- | --- | --- |
| KLD-POINT-01.BASE | BASE row; scope A / operation A / ordinal 1; expected A | SUCCESS_BYTES: `00 ff 41 00 42`, exactly 5 bytes, digest A; BASE row unchanged |
| KLD-POINT-01.MIN | MIN row; scope A / operation A / ordinal 1; expected MIN | SUCCESS_BYTES: `a5`, exactly 1 byte, digest MIN; MIN row unchanged |
| KLD-POINT-01.MAX | MAX row; scope A / operation A / ordinal 32; expected MAX | SUCCESS_BYTES: exactly 4096 copies of byte `a5`, digest MAX; MAX row unchanged |

The non-UTF-8 and NUL bytes are intentional opaque specimens. These successes
prove only point equality/bounds and passive row preservation under the future
binding; they prove no FOOD-original validity or kitchen availability.

## KLD-POINT-02 — Exact selector and missing row

**Sources:** retained-intent binding, exact original triple and explicit missing
intent failure; frozen KLD-02.PRIVATE/DIRECT supporting scope slices.

| Variant | Seeded rows | Exact selector/read input | Exact result for both reads |
| --- | --- | --- | --- |
| KLD-POINT-02.SCOPE | BASE only | Scope B / operation A / ordinal 1; expected A | EXPLICIT_INTEGRITY_FAILURE; scope A's row remains unchanged |
| KLD-POINT-02.OPERATION | BASE only | Scope A / operation B / ordinal 1; expected A | EXPLICIT_INTEGRITY_FAILURE; operation A's row remains unchanged |
| KLD-POINT-02.ORDINAL | BASE only | Scope A / operation A / ordinal 2; expected A | EXPLICIT_INTEGRITY_FAILURE; ordinal 1's row remains unchanged |
| KLD-POINT-02.MISSING | Empty row set | Scope A / operation A / ordinal 1; expected A | EXPLICIT_INTEGRITY_FAILURE; row set remains exactly empty |

Each wrong-selector variant has no exact target row even though the other row
has exactly the expected bytes, kind and digest. That row cannot satisfy or be
adopted by the requested point. A missing retained intent cannot become an empty
success or ordinary unavailable kitchen source.

## KLD-POINT-03 — Stored content, bounds, kind and digest faults

**Sources:** retained-intent binding, body equality/type/bounds, exact kind,
lowercase SHA-256 storage and explicit malformed/mismatched failure; frozen
KLD-05.INVALID-DELIVERY and KLD-08.INPUT supporting slices.

Every row has the scope A / operation A / ordinal 1 selector and the declared
scalar classes. The independently specified expected body stays valid.

| Variant | Exact differing stored cells | Expected original body | Exact result for both reads |
| --- | --- | --- | --- |
| KLD-POINT-03.BODY | BLOB B = `00 ff 41 00 43`; hash is digest B | A | EXPLICIT_INTEGRITY_FAILURE; a self-consistent different body cannot replace A |
| KLD-POINT-03.HASH | BLOB A; hash is digest B | A | EXPLICIT_INTEGRITY_FAILURE; stored digest disagrees with the exact body |
| KLD-POINT-03.EMPTY | Zero-byte BLOB; correct SHA-256 digest of the empty byte sequence | A | EXPLICIT_INTEGRITY_FAILURE; row remains the same empty-body row |
| KLD-POINT-03.OVERSIZE | BLOB OVER = 4097 copies of `a5`; correct digest OVER | MAX = 4096 copies of `a5` | EXPLICIT_INTEGRITY_FAILURE; no truncation or replacement; unchanged 4097-byte row |
| KLD-POINT-03.KIND | TEXT `local.kitchen.deliver-v2`; body A/hash A unchanged | A | EXPLICIT_INTEGRITY_FAILURE; no adoption of the wrong kind |
| KLD-POINT-03.HASHCASE | TEXT uppercase rendering of digest A, exactly as frozen in fixtures | A | EXPLICIT_INTEGRITY_FAILURE; the required lowercase representation is not satisfied |

OVERSIZE also differs from the expected body. The oracle does not require
which declared defect is reported first. All literal body digests, including
empty and oversized specimens, are fixed independently in fixtures.

## KLD-POINT-04 — Actual stored scalar classes

**Sources:** retained-intent binding, BLOB body and required scalar storage
classes; frozen KLD-05.INVALID-DELIVERY/KLD-08.INPUT supporting integrity slices.

All unlisted cells retain their exact BASE values. `BLOB ASCII` below is the
exact byte sequence of the frozen literal, with actual SQLite class BLOB.
Read scope A / operation A / ordinal 1 twice. Expected body is A except BODY,
where it is ABC (`61 62 63`). No conversion may create a valid stored row.

| Variant | Exact wrong stored cell | Exact result for both reads |
| --- | --- | --- |
| KLD-POINT-04.BODY | Body TEXT `abc`; hash is correct digest ABC | EXPLICIT_INTEGRITY_FAILURE despite matching bytes after a hypothetical text conversion; stored TEXT/hash unchanged |
| KLD-POINT-04.SCOPE | Scope BLOB ASCII of the full 110-byte scope A literal | EXPLICIT_INTEGRITY_FAILURE; no selector coercion/adoption; malformed row unchanged |
| KLD-POINT-04.OPERATION | Operation BLOB ASCII of the 36-byte operation A literal | EXPLICIT_INTEGRITY_FAILURE; no selector coercion/adoption; malformed row unchanged |
| KLD-POINT-04.ORDINAL | Ordinal BLOB with the single ASCII byte `31` hex (`1`) | EXPLICIT_INTEGRITY_FAILURE; no integer coercion/adoption; malformed row unchanged |
| KLD-POINT-04.KIND | Kind BLOB ASCII `local.kitchen.deliver-v1` | EXPLICIT_INTEGRITY_FAILURE; required kind storage is TEXT; row unchanged |
| KLD-POINT-04.HASH | Hash BLOB ASCII of the 64-character lowercase digest A | EXPLICIT_INTEGRITY_FAILURE; required digest storage is TEXT; row unchanged |

For malformed selector cells, exact selection may fail before content validation;
the declared explicit failure/preservation result is the same. The actual wrong
storage class must remain observable after seeding. A schema that refuses or
coerces the intended cell leaves that fixture variant UNBOUND, not passed.

## KLD-POINT-05.NEWER — Later valid intent cannot repair older corruption

**Sources:** retained-intent binding, immutable original, no newer-intent repair
and passive repeatability; frozen KLD-05.INVALID-DELIVERY supporting slice.

1. Seed only BODY_DIFFERENT: scope A / operation A / ordinal 1, stored BLOB B
   and correct digest B. Read with immutable expected A. Expect
   **EXPLICIT_INTEGRITY_FAILURE** and the exact one-row cut unchanged.
2. As an explicit fixture action, insert NEW_VALID: scope A / operation B /
   ordinal 1, required kind, stored BLOB A and correct digest A. The old row is
   unchanged. Capture the exact two-row cut before any further point read.
3. Read operation B / ordinal 1 with expected A **twice**. Each returns
   **SUCCESS_BYTES**, exactly A; every read preserves the exact two-row cut.
4. Read operation A / ordinal 1 with its unchanged expected A **twice**. Each
   remains **EXPLICIT_INTEGRITY_FAILURE**; every read preserves the exact
   two-row cut. Old B/hash B are never changed to A/hash A and the newer row
   never supplies a successful body for the older selector.

The exact read-result sequence is **failure, success A, success A, failure,
failure**. “Later” is established solely by the fixture insertion sequence;
there is no invented timestamp, current task revision or native original lineage.
Genuine malformed-original, Master/source/lifetime and admitted-RPC KLD-05
witnesses remain unbound and the whole KLD case remains NOT_RUN.
