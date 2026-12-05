# Authenticated product bodies and original catalog recovery

Based on `48b5e9b427336a402fe171c9d6ac0bf84be7cda6`; the commit containing
this record identifies the integrated production and test source.

Scope: [catalog #17](https://github.com/ukkera/kmp-apps/issues/17),
[arrival prerequisite #52](https://github.com/ukkera/kmp-apps/issues/52),
[original history #51](https://github.com/ukkera/kmp-apps/issues/51).

## Implementation and review

The shared company catalog editor, gateway and Master now carry an independently
versioned signed product body: product ID, both literal names, ordered categories,
variant axes, typed attributes and status. Each new SKU has explicit selected
variant values, including an empty list for a simple product. Legacy originals
omit both additive fields; no existing canonical content is rewritten.

New versions come from authenticated completed native history, not SKU, branch
cursor or storage revisions. A new identity starts at zero; identical bodies
reuse their version and explicit edits advance by one. Missing baseline/gaps,
same-version rewrites, product/variant identity changes, duplicate combinations
and legacy mixing refuse operational authority. A root signature is not a current
employee, device, session, branch-activation or receiving grant.

Master activation and original Apply/refusal comparison use the actual captured
completed native membership. Required source absence remains admission-held.
Recovery preserves the original body, result, resources and refusal precedence;
current reads retain their exact authenticated activated product-version pin.
Supported old Apply originals do not acquire a new proof requirement retroactively.

Source review corrected completed-action retry freshness, display capacity and
mutable-input copy bounds. Completed native approval retries retain the original
recovery path; only PREPARED actions get the fresh-signing UX check. Complete
ordered metadata is split without truncation or broken surrogate pairs. Product
lists are owned snapshots with bounds checked before and after copying.

## Verification

Independent specified expectations are frozen in
[CPR-FROZEN-1](../../freezes/catalog-product-revision-source-v1/README.md).
Every whole case remains **NOT_RUN** until its required layers and variants run.
**98 focused JVM methods passed: 37 new +61 unchanged regressions, with zero
failures, errors or skips.** These counts are methods, not whole business cases.

Focused verification:

| Boundary | Actual result | Scope |
|---|---|---|
| Catalog store, JVM | **49 methods passed**, failures/errors/skips 0: 19 new +30 unchanged regressions. | Complete supplied body/codec, variant shape and pure revision selection; existing unit/successor comparisons. No native completion history is supplied. |
| Shared UI, JVM | **36 methods passed**, failures/errors/skips 0: 9 new +27 unchanged regressions. | Actual public draft/editor/snapshot mapping plus existing English/Arabic shared-card rendering with controlled ports. No native signing or activation. |
| Database, JVM | **6 methods passed**, failures/errors/skips 0: 2 new +4 unchanged integration regressions. | Real file-backed Room/DAO/transactions and JCA Ed25519 verification: missing native provenance stays admission-held without writes, including matching stored copies and file reopen. No authorized writer, evaluate/submit/commit or native recovery is supplied. |
| Gateway, JVM | **7 new methods passed**, failures/errors/skips 0. | Actual complete pinned-detail mapping from supplied projections; exact names, ordered metadata, Decimal30, explicit selections and absence/refusal. No protected Master read or native gateway session is supplied. |
| Affected Android production | **Compilation passed.** | Catalog store and UI Android compilation ran; gateway compilation remained valid/up-to-date. This is not an APK installation, API24/API31+ run or Apple-platform verification. |

Commands from the POS Gradle root, using JDK 21:

```sh
./gradlew :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogproductversionv1.*' \
  --tests '*catalogunitsv3*' --tests '*catalogsuccessorv1*'
xvfb-run -a ./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.catalogproductversionv1.*' \
  --tests '*catalogunitauthoringv1*'
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.catalogproductversionv1.*' \
  --tests '*catalogactivationmembershipv1*'
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.catalogproductversionv1.*' \
  :adapters:app-gateway:compileAndroidMain :ui:app:compileAndroidMain
```

All four returned exit 0 and `BUILD SUCCESSFUL` (1m8s, 1m25s, 1m7s and 1m36s).
The integrated production source was unchanged throughout these focused runs.
Production source review resolved the identified defects; test-wiring review
checked the independent frozen inputs and the stated bounded coverage. No expected
outcome was weakened. No failure occurred in these four invocations. Earlier
cross-module smart-cast compilation errors were corrected before them; those
initial failures are not counted as passing builds.

Every CPR-001–025 **whole case remains NOT_RUN**. The 35 new content/editor/mapping
methods and two real Room prepare/read methods cover bounded assertions only.
They do not establish positive native root completion, actual version assignment,
authorized activation/refusal, original history/recovery, current grants, RPC,
stock/money effects or process restart. Supported authentic legacy artifacts are
not replaced by synthetic absent-extension codec specimens.

## Remaining development and deferred execution

- Positive native signing, Master activation/refusal, original custody/history,
  current grants, persistence, RPC and restart are not established by pure supplied
  lists or detached SQLite checks. Required non-device integration remains #59.
- Concurrent independent root approvals are not atomically serialized by the
  gateway's refreshed UX check. Master rejects ambiguous completed content; no
  cross-owner signing CAS or correction of immutable competing roots is claimed.
- A complete catalog-release publication-ID mapping is not defined. Per-SKU
  publication IDs and branch cursors are not substituted for it. #52 still needs
  this reference, documentary intake and complete policy/arrival matching.
- Full catalog import, variant bulk generation, pack sales/receiving and remaining
  #17 capabilities are not completed by this product-source prerequisite.
- Installed/emulator/simulator/physical variants remain pending in [#63](https://github.com/ukkera/kmp-apps/issues/63).
  Owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).
  Missing implementation and failed required non-device tests remain development
  work. Central implementation and verification remain held.
