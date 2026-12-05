# E3-008 PR #80 review corrections — final-source evidence

**Issue:** [#78](https://github.com/ukkera/kmp-apps/issues/78) (E3-008)
**PR:** [#80](https://github.com/ukkera/kmp-apps/pull/80)
**Base:** `7073fa14331815c3573bf136c1c58fd9b2ffbd1c`
**Earlier rejected head:** `de5913c4f1ac3b7e250e32d61b6916da1621b61a`
**Accepted bounded source review:** `790366d7e74d55636f7195d70c00e4222f5ad0a6`
**Corrected source commit:** `396dcd49` (the traceability commit that follows this record adds no production/test source)
**Scope:** the bounded shared installed-identity slice only. No native Windows/macOS/iOS,
Keychain, trust, signature-verification, device, owner or P1 acceptance is claimed.

This record supersedes the prior `e3-008-installed-identity-v2/README.md` statements for the
corrected head. It preserves that earlier record as history but does not repeat its B1/B2/M1/
M2/M3/M4/M5 claims as current results.

## Accepted frozen inputs

- Accepted v3 identity packet: `qa/pos/designs/foundation-installed-application-identity-v3/`;
  manifest `d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`.
- Accepted signing errata v2: `qa/pos/designs/foundation-installed-application-identity-signing-errata-v2/`;
  exact ten files, manifest `e88265dcc5f3d3426e37722e4a4d7d4507333a34d5eb96ad7f66d46f6b9bd41c`.
  The rejected signing v1 nine files are preserved read-only at
  `qa/pos/designs/foundation-installed-application-identity-signing-errata-v1/`.
- Accepted compatibility errata v2:
  `qa/pos/designs/foundation-installed-application-identity-compatibility-errata-v2/`;
  exact nine files, manifest `f5be38034c57aada255f319d1942c488f38877f51ba868720574074490f7c0f5`.
  The rejected compatibility v1 eight files are preserved read-only at
  `qa/pos/designs/foundation-installed-application-identity-compatibility-errata-v1/`.
- No accepted oracle byte, expected code, manifest or historical predecessor was edited. The
  harness reads the packet values; it does not author replacement expectations.

## Corrections implemented

### B1 — legacy V1 label domain split

The legacy V1 `branchName` is now the independent historical
`legacyBranchDisplayLabelV1` domain:

- 1..160 UTF-16 code units; 640-byte pre-decode safety cap;
- strict UTF-8; no `U+0000..U+001F` or `U+007F`;
- exact leading/trailing trim under the frozen twenty-eight-code-point Kotlin set, then
  nonblank; exact bytes retained;
- non-ASCII C1 `Cc` and `Cf` code points remain valid and byte-preserved.

The V2 label remains the separate strict v3 rule: 1..640 UTF-8 bytes, strict UTF-8, no NUL,
no `Cc`/`Cf`, no trim/nonblank rule. The decoder dispatches by framed profile/domain and
does not apply one profile's label grammar to the other.

Producer/body/material coherence is in `SelfOwnedPreparationBodyV1`,
`SelfOwnedBranchFactsV1`, `SelfOwnedNativeMaterialView`, the legacy compatibility decoder
and the legacy wire consumer. Display labels and setup UI retain the 1..160 bound and do not
apply a C1/`Cf` filter; a valid legacy label therefore cannot fail later at a narrower
consumer. No migration, relabel, normalisation, key replacement or silent rewrite was added.

### B2 — code-point-correct strict `Cc`/`Cf`

`selfOwnedHasUnicodeCcOrCf` walks UTF-16 code points instead of individual code units. BMP
categories come from `Char.category`; Unicode 15.0 supplementary `Cf` ranges (including
`U+110BD`, `U+110CD`, `U+13430..U+1343F`, `U+1BCA0..U+1BCA3`, `U+1D173..U+1D17A`,
`U+E0001`, `U+E0020..U+E007F`) are checked explicitly. `Cc` has no supplementary assignments.
Ordinary supplementary letters, symbols and emoji remain valid. The rule is used by the V2
branch label and macOS signing identifier, not by the intentionally broader legacy V1 domain.
BMP and supplementary controls, and valid supplementary non-controls, are wired through the
accepted vectors.

### M1 — expected target before iOS policy pending

`acceptTarget`, `acceptSignedBody` and `acceptSignedDocument` now compare the expected target
before returning the iOS same-bundle P1 refusal. A different bundle or group returns
`REFUSE_IDENTITY_MISMATCH`; a same-bundle replacement remains `REFUSE_POLICY_PENDING`. The
full factory still refuses every iOS identity-bearing acceptance while P1 is unanswered, and
there is no expected-target-less acceptance path. `acceptKind` is discrimination only and the
36-cell matrix records an iOS match plus the separate P1 gate.

### M2 — accepted signing v2 effective oracle

The 78 signing v2 active rows use literal `new.bytes_hex`, the declared full-framed parent,
length/SHA-256, the one-field change and membership in `accepted_codes`. `expected` remains
the preserved v3 reference only; the old 78 v3 rows are historical diagnostic DATA and earn
no active coverage. The effective inventory replaces, rather than double counts, those rows:
308 total mutations = 40 legacy + 142 non-signing V2 + 78 signing v2 + 11 factory + 12
cross-version + 25 native observation oracles, plus the 10 signing v2 controls. Exactly the
12 active body-only rows and 2 body-only controls allow the two refusal codes
`{REFUSE_PROFILE_UNSUPPORTED, REFUSE_ENCODING}`; the other 66 rows and 8 controls are
single-refusal; no active row accepts. The canonical 42 vectors and the 54 full-framed
corrected/24 retained split remain pinned.

### M3/M4 — final-source evidence and database classification

The earlier gateway/database XML was not hash-bound to the reviewed source. The final head
and base database suites were run in the same worktree, toolchain and admitted environment
(`JAVA_TOOL_OPTIONS` included), with XML preserved before any switch or rerun. The base
`7073fa14` run produced **1,025 tests / 463 failures**: **461 intentional legacy D8 guard
failures** plus **2 `JAVA_TOOL_OPTIONS`/child-stdout `ComparisonFailure`s** in
`AtomicMasterReadRefusalTest`. The corrected head `396dcd49` produced **1,025 tests / 461
failures**: the same 461 D8 guard failures and **0** child-output failures; 564 passed. The
test harness now separates the child probe's stdout from JVM launcher stderr; the expected
probe output and behavior are unchanged. No D8 guard, skip, relaxed assertion or device
deferral was introduced.

## Actual device-free results

All heavy commands used JDK 21, the POS wrapper, offline resolution,
`--no-daemon --max-workers=2`, `-Xmx1536m -XX:MaxMetaspaceSize=768m`,
`-Pkotlin.compiler.execution.strategy=in-process`, and normal VPS admission with the POS
project lock.

| Check | Actual result |
| --- | --- |
| v3 packet static validation | PASS; 42 canonical, 8 caps, 308 mutations, 36 `NOT_RUN` cases |
| Accepted signing v2 static validation (`--v3-dir` + `--v1-dir`) | PASS; 2,417 checks; 78 mutations, 54 corrected/24 retained, 10 controls; 12 body-only rows/2 controls dual-refusal |
| Accepted compatibility v2 static validation | PASS; 42 canonical, 76 legacy labels, 16 V2 labels, 19 macOS, 24 UTF-8, 8 role tags, 2 legacy caps, 36 factory cells + 6 specials + 7 unsupported, 12 cross-version, 15 iOS oracles, 5 native bindings `NOT_RUN`, 14 cases `NOT_RUN`; 12/12 negative controls rejected; independent review 1,194 assertions/0 failures |
| Focused installed-identity JVM tests | **26 tests, 0 failures, 0 errors, 0 skipped** |
| Full `:core:security:jvmTest` | **398 tests, 0 failures, 0 errors, 0 skipped** (39 suites) |
| Full `:adapters:app-gateway:jvmTest` | **1,187 tests, 0 failures, 0 errors, 0 skipped** (137 suites) |
| Android/UI/local-master-host compilation | PASS: `:core:security:compileAndroidMain`, `:core:database:compileAndroidMain`, `:adapters:app-gateway:compileAndroidMain`, `:ui:app:compileAndroidMain`, `:adapters:local-master-host:compileKotlin` |
| Final head `:core:database:jvmTest` | **1,025 tests, 461 failures, 0 errors, 0 skipped**; all 461 are the accepted-main D8 guard, 0 child-output/`ComparisonFailure`; 564 passed |
| Base `:core:database:jvmTest` | **1,025 tests, 463 failures, 0 errors, 0 skipped**; 461 D8 guard + 2 `JAVA_TOOL_OPTIONS` child-output `ComparisonFailure`s in `AtomicMasterReadRefusalTest`; 562 passed |

The focused count includes the v3 canonical/signing/cap/factory/cross-version/observation
tests and the accepted compatibility/signing effective-oracle tests. The full security count
increased from the earlier 385 by the new independent test methods; no existing test was
removed or converted to a skip.

## Source review and scoped database decision

The fresh whole-source review at `790366d7` accepts the bounded shared source and test
corrections. The lead records the explicit [D8 baseline exception](D8-BASELINE.md) for this
slice. The database suite still fails (461 unchanged guard failures across 34 classes);
its unexercised assertions are not acceptance evidence. Required identity/security checks
and affected compilation pass. Integration requires independent review of this documentation delta. Whole E3-008 and P1/native work remain incomplete.

## Case and fixture traceability

Case IDs map to vector groups and named checks below; they are not individually emitted
JUnit cases. Static adjudication, native observations and production signature/trust
verification retain their own status. `V2` means `InstalledIdentityV2ContractTest` and
`Compat` means `InstalledIdentityCompatibilityV2ContractTest`, both in
`com.ukkera.pos.security.independent.installedidentityv2`.

| Signing case | Named check and frozen group | Evidence limit |
| --- | --- | --- |
| `E3-008-SE-001` | `V2.frozenPacketIntegrityAndInventoryRemainUnchanged`, `V2.v2CanonicalTargetsPreparationsAndSigningVectorsRemainByteExact`, `V2.signingV2CorrectedAndRetainedRowsUseAcceptedCodes`; six preparation/body/envelope parents | Canonical DATA/pins; signature/trust unverified |
| `E3-008-SE-002` | `V2.signingV2CorrectedAndRetainedRowsUseAcceptedCodes`; 12 TAG + 12 TRAILING rows | Parser refusal only |
| `E3-008-SE-003` | Same method; 18 SIG + 6 PROFILE + 6 DOMAIN rows | Signature shape only |
| `E3-008-SE-004` | Same method; 12 BODYONLY + 12 EMPTY rows; two BODYONLY controls allow either declared refusal | No accepting fallback |
| `E3-008-SE-005` | Same method; ten controls and three boundary parents | DATA only |
| `E3-008-SE-006` | Signing-v2 `validate.py` (2,417 static checks), independent whole-contract reconstruction (2,579 checks); 78 historical/new rows and predecessor pins | Static adjudication; old rows are not production regression oracles |

| Compatibility case | Named check |
| --- | --- |
| `E3-008-CE-001` | `Compat.legacyLabelVectorsUseHistoricalDomainAndRetainExactBytes`, `Compat.legacyProducerBodyMaterialAndV2ProducerPreserveTheirSeparateDomains` |
| `E3-008-CE-002` | Same legacy-label method, `Compat.roleTagAndLegacyPreparationCapVectorsUseExplicitOracleCodes` |
| `E3-008-CE-003` | `Compat.legacyLabelVectorsUseHistoricalDomainAndRetainExactBytes`; full frozen trim probes |
| `E3-008-CE-004` | `Compat.v2BranchAndUtf8VectorsKeepStrictNewProfileGrammar`; legacy, V2 and macOS UTF-8 consumers |
| `E3-008-CE-005` | `Compat.v2BranchAndUtf8VectorsKeepStrictNewProfileGrammar`, `V2.unicodeCcAndCfAreRejectedByCodePointAndValidSupplementaryTextIsPreserved` |
| `E3-008-CE-006` | `Compat.macosSigningIdentifierVectorsUseStrictCodePointGrammar` |
| `E3-008-CE-007` | `Compat.roleTagAndLegacyPreparationCapVectorsUseExplicitOracleCodes` |
| `E3-008-CE-008` | `Compat.completeFactoryMatrixAndUnsupportedKindsStayNonAccepting` |
| `E3-008-CE-009` | `Compat.crossVersionConsumersRefuseAtTheExactLayer` |
| `E3-008-CE-010` | `Compat.roleTagAndLegacyPreparationCapVectorsUseExplicitOracleCodes` |
| `E3-008-CE-011` | `Compat.iosDecisionOrderAndContextAdjudicationAreRefusalOnly`, `V2.iosExpectedTargetPrecedesPolicyPendingWithoutAcceptingFallback` |
| `E3-008-CE-012` | `Compat.acceptedPacketInventoryAndCanonical42RemainPinned` checks N-001's `NOT_RUN` inventory only; native action unexecuted |
| `E3-008-CE-013` | `Compat.acceptedPacketInventoryAndCanonical42RemainPinned`, `V2.frozenPacketIntegrityAndInventoryRemainUnchanged`; compatibility static pin check |
| `E3-008-CE-014` | `Compat.acceptedPacketInventoryAndCanonical42RemainPinned` (empty grants/zero declared effects), `V2.decodedIdentityDataExposesNoAuthorityOperation` (reflection), independent source-flow review |

CE-014's reflection and declared effects are supplementary checks. The source-flow review
supports the bounded no-authority conclusion; none is a runtime sandbox proof.

The 14 compatibility cases are DATA-layer cases only. This table records the wired test
surface and the native limit; it is not a native pass.

| Case | Wired surface | Native/owner limit |
| --- | --- | --- |
| `E3-008-CE-001` | 76 legacy label vectors; producer/body/material-domain tests | Android native adapter `NOT_RUN` |
| `E3-008-CE-002` | 160/161 UTF-16, 640/641 byte, supplementary and legacy-cap vectors | Native/device `NOT_RUN` |
| `E3-008-CE-003` | 28-code-point trim probes and interior/edge positives | Native/device `NOT_RUN` |
| `E3-008-CE-004` | 24 strict UTF-8 vectors, including legacy invalid UTF-8 | Native/device `NOT_RUN` |
| `E3-008-CE-005` | 16 V2 branch vectors, including C1/BMP/supplementary `Cf` | Native V2 provider `NOT_RUN` |
| `E3-008-CE-006` | 19 macOS signing-identifier vectors | E3-021 `SecCode`/anchor/Team-ID/DR `NOT_RUN` |
| `E3-008-CE-007` | 8 role-tag vectors and strict UTF-8 vectors | Signature/native role `NOT_RUN` |
| `E3-008-CE-008` | complete 36-cell factory matrix, 6 specials, 7 unsupported | Native factories E3-014/E3-021/E3-028 `NOT_RUN` |
| `E3-008-CE-009` | 12 cross-version layer-exact consumers | Native consumers `NOT_RUN` |
| `E3-008-CE-010` | 65,024/65,025 legacy preparation caps | Android/device `NOT_RUN` |
| `E3-008-CE-011` | 15 iOS decision-precedence oracles and exact context adjudication | Actual Bundle/Keychain/key proof `NOT_RUN`; P1 pending |
| `E3-008-CE-012` | Native binding `N-001` only; no common observation API | E3-028 ordered-group Keychain observation `NOT_RUN` |
| `E3-008-CE-013` | v3 twelve-file pin and canonical-42 recheck | Static only |
| `E3-008-CE-014` | no-authority packet data and DATA-flow audit | Five native bindings `NOT_RUN`; no authority grant |

The v3 36-case index remains `NOT_RUN`; its 25 native observation oracles remain inventory
checks only. The compatibility packet's 5 native bindings remain `NATIVE_ONLY_NOT_DATA`,
`NOT_RUN`. No common iOS observation API, Keychain abstraction, signer trust or authority
operation was invented.

## Preservation, no-authority and limits

- Android V1 signed bytes, role/protection ordinals, AAD, native journal/key binding, retained
  history formats 2–6, `LocalBranchInstallationV2` and the exact four-field legacy matcher are
  unchanged.
- The compatibility packet's `grants` are empty; its ten prohibited effects are not
  implemented; refusal side effects are frozen at zero. The actual DATA flow is parse/match/
  frame/accept to `Data`/`Refused` only. The name-level reflection test remains supplementary;
  the source-flow audit and packet data are the authority boundary, not a runtime sandbox proof.
- P1 remains `PENDING_LEAD_OWNER_CONFIRMATION`; iOS identity-bearing acceptance is refused.
  Native installed identity, package/service/token, `SecCode`, Keychain/`agrp`, marker, key
  proof, App Attest, Secure Enclave, signature verification, signer trust, device, lifecycle
  and owner acceptance are `NOT_RUN`.
- Known nonblocking packet limits are retained accurately: signing v2 N-07..N-12 (stale v2
  README command, environment/result omission, historical-table wording, inherited v1
  `pins.json` design id, summary terminology, static-checker coverage); compatibility v2
  CE-O-02..CE-O-07 and the N-003 "NY" typo, additive CE-011 prose/formatting, README wording,
  static-checker negative-control reporting, duplicate informational v3 pin and the
  future-invalid-UTF-8 checker robustness limit. None changes an accepted input or code.
- No accepted packet was edited. The rejected v1 packets are preserved for reproduction and
  are not active oracles.

## Reproduction

From `apps/pos`, the accepted packet validators are:

```sh
cd qa/pos/designs/foundation-installed-application-identity-signing-errata-v2
python3 validate.py \
  --v3-dir ../foundation-installed-application-identity-v3 \
  --v1-dir ../foundation-installed-application-identity-signing-errata-v1 \
  --json

cd ../foundation-installed-application-identity-compatibility-errata-v2
python3 validate.py --negative-controls \
  --parent-erratum-dir ../foundation-installed-application-identity-compatibility-errata-v1
```

The compatibility packet's optional full predecessor-pin command requires the campaign
evidence v3 proposal and the compatibility v1 proposal paths:

```sh
python3 validate.py --negative-controls \
  --predecessor-root <campaign-evidence>/e3-008-identity-design-v3/proposal \
  --parent-erratum-dir <campaign-evidence>/e3-008-compatibility-errata-v1/proposal
```

The shared tests are:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.installedidentityv2.*' \
  --offline --no-daemon --max-workers=2

./gradlew :core:security:jvmTest :adapters:app-gateway:jvmTest \
  :core:security:compileAndroidMain :core:database:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain :ui:app:compileAndroidMain \
  :adapters:local-master-host:compileKotlin \
  --offline --no-daemon --max-workers=2
```

The database suite is intentionally red for the accepted-main D8 guard. A changed D8/factory
scope is not part of this correction and must not be forced green here.
