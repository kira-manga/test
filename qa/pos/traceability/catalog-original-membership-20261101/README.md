# Original catalog publication membership and SKU refusal recovery

Scope: [#62](https://github.com/ukkera/kmp-apps/issues/62),
[#35](https://github.com/ukkera/kmp-apps/issues/35) and
[#51](https://github.com/ukkera/kmp-apps/issues/51).

## Implementation

Every SKU preparation now consumes its actual native frame's complete completed
publication observation, including unit-less candidates and approvals not yet
activated at the branch. Unavailable provenance defers the operation before
evaluation/durable outcomes; it never becomes an empty source or a durable
unit-history refusal. Live consumption requires the same active writer coroutine.

The native owner validates the exact registered observation and full dependency
bytes, binding original company/allocation/anchor/parent/frame, request/operation,
actor, semantic/facts digests, child and intent. Additive anchor format 5 retains
the observation for Apply and refusal. Formats 2/3/4 and existing business-ledger,
schema, request/result and intent identities remain unchanged when it is absent.
Captured publication order is preserved because first-conflict decisions can
depend on it. Current generation or UUID sorting cannot replace that original cut.

Actual COMMITTED outer settlement appends the exact pending observation; rollback
does not. Recovery selects the signed original manifest and reauthenticates its
referenced immutable outputs. Native source-fixed event traversal and complete
close remain required. An unobserved pending capsule supplies no membership and
does not remove an unresolved native-outcome hold.

The configuration producer uses one complete shared SKU refusal decision and
typed original price-history inputs. It preserves the live overwrite order,
complete authorization requirement, canonical result/hash/resources and exactly
five literal nonbusiness mutations, with no business writes, claims or jobs.
Unit-bearing Apply originals now use the same original-membership unit validation
as refusals; genuinely unit-history-free legacy Apply does not require a new proof.
Old originals missing required provenance remain held; current snapshots and
retained refusal codes cannot repair them or grant current Master permission.

## Review

Source review corrected an escaped-coroutine observation-consumption defect and
a replay-order defect that could choose a different first unit-history conflict.
The native format audit also corrected a possible format downgrade and retained
format 5's additional nullable pending flag in the pre-submission reservation.
Optional observation capacity cannot prune old proofs or block unrelated commands.
Database, adapter and nine-file native security reviews accepted their defined
slices after these corrections, including final unit-bearing Apply consumption.
The P06 compatibility additions and the detached SQLite/JCA harness were also
source-reviewed and accepted after test-wiring corrections. No review or passing
compilation is represented as native runtime verification.

## Verification

The coordinated affected JVM tests and Android production compilation passed on
this increment, including the final unit-bearing Apply correction: **208 JVM
methods, zero failures/errors/skips**. JUnit XML totals: security 19 (nine new
bounded membership methods and ten selected regressions), database 159 (55
unchanged handler inputs and 104 codec regressions), catalog 30 selected
unit/successor regressions. The initial compilation attempt failed because the
Gradle JVM garbage collector was thrashing; the subsequent ordinary build passed.
No compiler defect or application runtime failure is inferred from that first
build failure. Earlier `0af9b27` results do not verify the changed implementation.

Command (from the POS Gradle root, JDK 21):

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.catalogoriginalpublicationmembershipv1.CatalogOriginalPublicationMembershipPortableSlicesTest' \
  --tests 'com.ukkera.pos.security.independent.catalogunitsv3.ControlledSnapshotV3Test' \
  --tests 'com.ukkera.pos.security.DigestTest' \
  --tests 'com.ukkera.pos.security.SecurityScalarWireTest' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.configurationstaleoriginalcleanv1.ConfigurationStaleOriginalCleanHandlerSlicesTest' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  --tests 'com.ukkera.pos.database.LocalAccessIssuanceCodecTest' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogunitsv3.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogsuccessorv1.*' \
  :adapters:catalog-store:compileAndroidMain --offline --console=plain
```

Two additional P06 old-format/intent conservation methods passed separately on
the same production source: **2 tests, zero failures/errors/skips**:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.catalogoriginalpublicationmembershipv1.CatalogOriginalPublicationMembershipPortableSlicesTest.cpmP06_*' \
  --offline --console=plain
```

These preserve self-produced format-2/3/4 and intent bytes with absent proof;
they are not historical goldens or missing-proof recovery admission tests.

The focused non-device production integration run passed: **4 invocations,
zero failures/errors/skips** (two methods, each using legacy and explicit-unit
frozen content). It uses generated Room, file-backed bundled SQLite, actual DAO
reads, the detached production transaction view, the real configuration handler
and genuine disposable JCA Ed25519 verification. Valid signed content without
native provenance stays `SOURCE_UNAVAILABLE`; matching persisted copies and
same-file reopen cannot manufacture it. Exact selected SQL values and the
connection change count remain unchanged during preparation.

The first integration compilation failed on a missing test-helper `storageKey`
import. Adding the existing extension import corrected it; unchanged assertions
then passed in **1m5s**. The failure is preserved separately, not counted as a pass.

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.catalogactivationmembershipv1.*' \
  --offline --console=plain
```

This harness never evaluates/submits a command or authenticates an employee.
Unchanged read/prepare state is not rollback or durable refusal evidence; reopening
a detached database is not a native Master restart. See the [assertion mapping and
coverage limits](../../../apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/independent/catalogactivationmembershipv1/README.md).
The three compatible runs total **214 test executions** (208 + 2 + 4), with no
failures/errors/skips; they are not 214 whole business workflows.

The source revision is the commit containing this record. JVM tests do not
execute actual native signing/custody, Master authorization, durable activation,
RPC or installed restart. No new APK or installed-platform pass is claimed.

Independent expectations:
[original publication membership v1](../../freezes/catalog-original-publication-membership-v1/cases.md).
The freeze record is authoritative; preserved candidate text is not an execution
result. Portable data/wire/dependency checks cannot establish native custody,
current authority, durable business effects or recovery admission. All ten whole
groups remain NOT_RUN until their complete assertions are executed.

## Development completion and deferred testing

The bounded authoritative-unit prerequisite in **#62 meets development-completion
criteria**: its production paths are integrated, the database/adapter/native/test
source reviews are accepted, identified defects are corrected, and required
host-constructible unit/compatibility and non-device integration checks passed.
No remaining in-scope implementation defect was identified. This does not complete
#17's catalog/variants/import/pack-sale scope or #35/#51's broader history work.

Actual positive authorization/Apply, native refusal/result/five-change custody,
full original-history scan, current-Master concurrency/revocation and installed
restart require the genuine native owner/keys/storage path. They remain NOT_RUN
in **#63**, including CPM-N07–N10 and the remaining authentic P06 hold variants.
They are not inferred from the detached negative integration test and do not
prevent #62's development closure under the separate device-campaign policy.
The absent-proof codec tests are not authenticated historical goldens.


General non-C1 pending native settlement, pricing policy/override/backfill original
producers, required non-device production integration and wider platform
composition remain unfinished or unverified in their existing Issues. The
format-5 third-flag capacity correction has no dedicated frozen regression yet.
Known company-founding failure and unknown original outcome remain unresolved.

Actual native keys/storage, installed restart, emulator/simulator/physical-device
variants belong in [#63](https://github.com/ukkera/kmp-apps/issues/63); required
non-device integration remains [#59](https://github.com/ukkera/kmp-apps/issues/59).
This is not a full catalog Feature closure, owner-ready build or product acceptance.
Central implementation and verification remain held.
