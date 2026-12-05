# Focused source binding

Frozen version: [ASIA v1](FREEZE.json). The frozen cases, inputs and expected
outcomes are unchanged. Eight commonTest methods are wired. They were **NOT_RUN
at submission**; subsequent execution must record its actual revision/outcome
separately. No whole ASIA or UAD2 case is marked passing by this binding.

The harness uses public `StockReadEvidenceV1.proposedChanges`, `decodeChanges`,
`proposedRangeSources` and `StockReadObservations`, with the actual
`StreamedSourceObservationV2` / `RetainedCommandFrameV2` types. The real internal
`RetainedCommandFramesV2` codec is accessed from its core friend test source set.
Literal payload bytes and producer coordinates are codec scaffolding, rather
than decoded valid business rows, authenticated activation or original history.

| Frozen case | Wired assertion | Remaining binding |
| --- | --- | --- |
| ASIA-01 | Item/non-stock absence remains distinct; no current row or permanent claim is manufactured; conflicting current/absent observations refuse. | Actual source truth and business authority are UNBOUND. |
| ASIA-02 | Invalid/noncanonical IDs and wrong encoded company scope refuse; persisted current row generations 7 and the nonnegative 64-bit maximum round-trip; negative storage generation refuses. | Genuine catalog/supplier/configuration source generation zero is UNBOUND. That domain coordinate is distinct from a persisted current row's storage generation. |
| ASIA-03 | All nine bound source kinds preserve identity/order on individual frame round-trip; discriminator values are distinct; unknown kinds and every truncated item-absence prefix refuse. | Historical byte-exact legacy goldens are UNBOUND; current encoder output does not define an independent historical vector. |
| ASIA-04 | The actual frame/v2 reader accepts bound vectors and refuses otherwise intact frame/v1 and frame/v3 headers. | A public numeric multi-version reader range and item-absence introduction revision are UNBOUND. The fixed-header check does not establish that broader compatibility declaration. |
| ASIA-05 | No L2 capture assertion is bound. | Genuine activated normal stock profile, actual absent-item loan capture and independent no-write stock/money reads are UNBOUND. |
| ASIA-06 | No L2 activation assertion is bound. | Actual absent/inactive stock activation and typed capture/consumer refusal are UNBOUND. |
| ASIA-07 | Item absence cannot supply missing position/value range members or repair generation/hash mismatch; complete literal member sequences require exact terminal/ordinal identity. | Real present-zero stock, actual missing position/value rows and the complete unchanged database/money cut are UNBOUND. |
| ASIA-08 | A separate later present literal observation does not reuse or mutate an earlier absence; same-cut present/absent conflict refuses; a known literal range member still needs its actual current source representation. | A new genuine loan after permitted item creation and required native-original/history membership remain UNBOUND. |

## Test selectors

Package selector: `com.ukkera.pos.database.independent.arrivalstockitemabsence.*`

`ArrivalStockItemAbsenceEvidenceTest` — five methods:

- `itemAndNonStockAbsenceRoundTripWithDistinctMeaning`
- `itemAbsenceRejectsOtherKindsAndInvalidCoordinates`
- `aReadCutCannotBeBothPresentAndAbsentOrMakeAbsencePermanent`
- `absentItemCannotSupplyMissingPositionOrValueMembers`
- `completeRangeRetainsAllMembersAndRejectsMissingOrChangedTerminals`

`ArrivalStockItemAbsenceFrameTest` — three methods:

- `additiveItemAbsenceKeepsEverySourceKindDistinctOnRoundTrip`
- `unknownKindsAndEveryTruncatedItemAbsencePrefixAreRefused`
- `unsupportedFrameVersionsAndNegativeStorageGenerationAreRefused`

## Integration limits

Existing detached Room fixtures execute real SQLite but do not expose this
guarded stock loan through their `TransactionView` without native binding. No
accepting loan, activation, original-history or owner substitute was added.
Positive capture therefore remains UNBOUND rather than being asserted through
an in-memory repository, alternate DAO or caller-authored complete-stock claim.

The eight methods are bounded L1 representation/codec/range-consistency slices.
They do not establish protected arrival commands, actual complete range truth,
activated authority, native originals, atomic custody/history/result/audit/outbox,
network/restart/concurrency behavior, physical-device or owner acceptance.
Windows/macOS/Android/iPhone/iPad driver/minimum-OS bindings and native positive
acceptance remain UNBOUND. UAD2-01 through UAD2-07 retain their unchanged whole
workflow requirements.
