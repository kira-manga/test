# Database outcome classification correction freeze v1

- Freeze ID: `POS-DATABASE-OUTCOME-CLASSIFICATION-CORRECTION-V1`
- Version: `database-outcome-classification-correction-v1`
- Status: **FROZEN** — committed before any harness assertion edit.
- Base revision: `27917704860864578f32a7d62cb647873d5d2c50` (`27917704`).
- Active successor pointer:
  `qa/pos/freezes/database-outcome-classification-correction-v1`
  (`POS-DATABASE-OUTCOME-CLASSIFICATION-CORRECTION-V1`).
- Predecessors: the committed test oracles at the base revision. No earlier
  freeze packet for these five assertions was found. The exact prior snippets and
  blob hashes are preserved in `predecessor-evidence.md`; they are not rewritten
  or deleted from history.

## What this correction decides

The predecessor tests required the **known-refusal** result
`IllegalStateException("Protected local record unavailable")` for two kinds of
SQL/writer failure:

1. immutable-issuance `INSERT` failures caused by a duplicate key, a foreign-key
   violation, or SQLite's raw `-1` rowid sentinel conflict;
2. a throttle reservation attempted while the caller already owns an enclosing
   Room writer transaction.

The implemented protected-storage boundary instead returns
`RoomLocalStorageUncertain("Local security storage outcome uncertain")` for those
failures. This packet independently adjudicates that boundary and freezes the
successor oracle as **storage-uncertain**, not known refusal. No production source
change is made.

## Known refusal versus uncertain

| Boundary | Examples | Required outcome |
| --- | --- | --- |
| Known refusal | Missing, corrupt, malformed or stale protected record; invalid binding/metadata; unqualified key/provider; wrong store owner; deterministic retired/unsupported public entry that constructs no writer | Sanitized known failure/denial. It may not report storage uncertainty merely because a record is absent, corrupt or unsupported. |
| Storage uncertain | SQL writer loan/entry failure; DAO execution failure; transaction cleanup/commit failure; unsupported nested/borrowed writer entry | `RoomLocalStorageUncertain` or the owning API's storage-uncertain result. Never a provisional success, permit, issuance or confirmed rollback. No SQL/driver/cause details escape. |

The distinction is not “constraint failure versus I/O failure.” It is whether the
protected service has a provider-independent, typed proof that its own operation
was conclusively refused before any effect. For a DAO `INSERT` failure, the store
does not make that proof part of its supported boundary; the frozen authentication
design explicitly says never to equate a timeout, cancellation or **exception**
with confirmed rollback. The conservative, fail-closed successor outcome is
therefore `RoomLocalStorageUncertain`. The exact no-write/rollback assertions are
unchanged.

For the nested-writer throttle case, the service cannot return a value that might
outlive the caller's outer transaction. The borrowed/unsupported entry is rejected
and reported as storage-uncertain, never as a provisional success or permit. This
is the same boundary already used by the authenticated principal verifier and the
ordinary master store for an enclosing writer transaction.

## Why this is not merely matching the implementation

- The governing requirement is fail-closed honesty: an exception is not proof of
  confirmed rollback, and unknown storage is never success or a confirmed
  no-effect result.
- The protected-storage architecture deliberately distinguishes provider/content
  refusals (known) from SQL writer/DAO failures (uncertain). The same test class
  continues to require known refusal for missing, corrupt, wrong-key and
  unqualified-provider reads under the existing helper.
- Constraint detection is driver-specific across the bundled JVM/native SQLite and
  platform drivers. Turning an arbitrary DAO exception into a known refusal would
  require brittle exception-type/message classification and would weaken the
  fail-closed boundary.
- The predecessor assertions were an over-specific classification, not a
  requirement that a failed SQL write produce effects. The successor tests remain
  exact: uncertain failure type, sanitized message, no cause, no suppressed
  details, no rows changed, no provisional throttle success.

## Out-of-scope adjacent failure

`StoreRecoveryAdversarialTest.publicFactoryDefaultsNeverAdmitNewWorkOrNegativeExistence`
currently stops at the intentionally retired `openLocalMasterStore` entry with a
sanitized known `IllegalStateException` before reaching its original
default-reason assertions. That is a deterministic retired/unsupported public
entry that constructs no writer; its known-refusal semantics do **not** convert
SQL DAO failures or a borrowed writer entry into known refusal. This freeze does
not change that test. A separate independently frozen successor contract for
retired entry points remains with the root owner.

## Scope and preservation

- No production source edit.
- No change to any immutable prior freeze, requirement, contract or evidence packet.
- No build, test execution or passing claim by this designer.
- The five changed expectations are listed in `cases.md`; exact predecessor text is
  in `predecessor-evidence.md`; harness wiring is in `bindings.md`.
- If a later owner decision changes this boundary, it requires another separately
  versioned freeze retaining this packet.

## Files

- `cases.md` — frozen successor cases and exact assertions.
- `manifest.json` — machine-readable metadata, source pins and case map.
- `provenance.md` — derivation, ownership and isolation disclosure.
- `predecessor-evidence.md` — exact prior snippets, blob hashes and observed
  failure classification.
- `bindings.md` — added after harness wiring; maps each frozen case to the active
  test and records assertions intentionally left intact.
