# Stock-count safety preservation — 5 November 2026

Scope: [#65](https://github.com/ukkera/kmp-apps/issues/65), under inventory
[#19](https://github.com/ukkera/kmp-apps/issues/19). Source: the revision containing
this record, based on `7c6bf7e122a7c62d088e57ae9390e48b560aeae2`.

## Implemented and reviewed

The shared normalized count planner now assigns `COUNT_REVIEW` on a shortage
only when the original position is `CLEAR`. It preserves existing `RECALLED`,
`EXPIRED` and other non-clear safety. Counting is not a quality release.
Production count writing and exact retained validation use the same corrected
plan; receiving still propagates lot restrictions to a new custody position.

No command, effect or persisted field version changes. Quantity/value planning,
existing reservation handling and broader count-review policy are unchanged.
The module-local planner/output visibility used by the tests does not supply
native authority or replace production storage/retained checks. Source review
accepted the bounded correction and its compatibility decision.

### Historical compatibility

An old shortage that changed `RECALLED` or `EXPIRED` into `COUNT_REVIEW` must not
be accepted as safe stock history. Exact retained comparison now refuses that
unsafe transition. Original committed bytes, results and effects must remain
preserved; this is not a migration, silent repair, re-execution or a claim that
the old command was never recorded. Previously safe transitions are unchanged.
Operation over affected unsafe history and downgrade/mixed-reader compatibility
are not promised. Actual retained-failure propagation remains unverified.

## Automated results

Executed from the POS Gradle root:

```text
./gradlew :adapters:inventory-store:jvmTest :adapters:inventory-store:compileAndroidMain
```

- **180 JVM methods passed**, across 18 suites: zero failures, errors or skips.
- This includes **15 new supporting methods** through actual normalized
  `countPlan` and, where applicable, `receiptPlan`.
- Affected inventory Android production compilation **passed**. JVM production
  and test compilation passed in the same invocation.
- The first attempt failed test compilation because the fixture called a
  private `Code` constructor. Wiring was corrected to `Code.exact("each")`;
  no frozen expected result changed. The corrected invocation passed.

The independently frozen
[stock-count-safety-preservation-v1](../../designs/stock-count-safety-preservation-v1/README.md)
is unchanged. The
[test binding](../../../../apps/pos/adapters/inventory-store/src/jvmTest/kotlin/com/ukkera/pos/inventory/store/independent/countsafetypreservationv1/README.md)
maps the exact assertions:

| Frozen portion | Passing supporting methods | Boundary |
|---|---:|---|
| C01: recall/expiry/quarantine, counts 1/7/10 | 9 | Actual capture/post planners and scalar recorded output |
| C02: recall/expiry, ordinary/unknown claims, 10→8 with claim 4 | 4 | Original claim/binding retained; availability zero |
| C04: count 10→7 then receive 5 into new quarantine custody | 2 | Actual count→receiving planners; exact recall/expiry propagation |

## Still required

These are **supporting planner integrations**, not eight whole-case passes.
Generic blocked-state and unchanged allocation/quarantine mappings are unbound;
distinct custody positions are not physical sublocations. The tests do not
establish native/current Master authority, Room atomic commit, authenticated
original history, duplicate/result recovery, admitted RPC, payment evidence,
restart or backup/restore. No installed reproduction or real stock transaction
is claimed. Missing required non-device integration remains development work in
#65/#59; device variants are separate in #63. Broader inventory remains open.
