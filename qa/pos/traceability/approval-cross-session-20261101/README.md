# Cross-session approval: original business attribution

Owners: [#13](https://github.com/ukkera/kmp-apps/issues/13),
[#52](https://github.com/ukkera/kmp-apps/issues/52),
[#12](https://github.com/ukkera/kmp-apps/issues/12),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#21](https://github.com/ukkera/kmp-apps/issues/21).
Source: the commit containing this record, after `c55a5e5`.

## Production scope and review

- A strict protected approval v3 envelope retains a canonical v2 base and requires
  paired current-requester witnesses and original/predecessor/retirement selectors.
  Existing v1/v2 formats and database schemas are unchanged; v1 remains historical,
  not consumable.
- Original business attribution is qualified against actual native-issued
  chronological originals and permanent retirement. Copied identifiers, digests,
  SQL purpose labels and historical credentials do not establish current authority.
- Current requester authorization is independently checked before and after
  approver authentication, at preparation/consumption and at final authorization.
  The original business authentication/generation is released once to the kernel's
  exact command context and authorization object, not a reconstructed principal.
- Both the installed prepared handler and the actual startup historical producer
  must explicitly support preservation. Missing/unsupported declarations refuse
  v3. Only the four existing unpriced-arrival v2 commands opt in.
- Normal/streamed business persistence, journal identity and arrival documentary
  use retain original requester attribution. Current security snapshots, audits
  and native final declarations retain the real current session.
- Android passes the same historical producer used by startup through shared
  composition. Business/security decisions remain in `commonMain`.

Bounded source review covered origin/codec/context binding, downstream kernel,
documentary and history paths. Generic-principal binding, an omitted registry
import, v1 denial ordering and the live historical-producer opt-in gate were
corrected before execution. No unresolved defect was found within that review
scope. This is not native or full production acceptance.

## Automated verification

**230 selected JVM methods passed**, with zero failures, errors or skips:

| Module | Methods |
|---|---:|
| Security: final approval binding, approvals, authorization, provenance | 49 |
| Database: cross-session/retirement/history representation, retained codec, read refusal | 81 |
| Catalog store: approved-arrival route/documentary and direct-arrival document slices | 33 |
| Inventory store: direct-arrival contract/physical slices | 32 |
| Application gateway: encrypted approval/arrival client journal slices | 18 |
| Shared UI: approval replacement/arrival controller slices | 17 |

Six methods are new supplemental representation checks; 224 are selected
regressions. The JVM queue completed successfully on these production and test
inputs. Affected Android production compilation passed, including the actual
local-testing application. No APK installation or runtime pass is inferred.

Command from `apps/pos`, with JDK 21:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.ApprovalFinalBindingTest' \
  --tests 'com.ukkera.pos.security.ApprovalTest' \
  --tests 'com.ukkera.pos.security.AuthorizationTest' \
  --tests 'com.ukkera.pos.security.independent.approvalprovenancev1.*' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.ApprovalCrossSessionRepresentationTest' \
  --tests 'com.ukkera.pos.database.ApprovalRetirementRepresentationTest' \
  --tests 'com.ukkera.pos.database.ApprovalHistory*Test' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.AtomicMasterReadRefusalTest' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.arrivalapproval.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.unpricedarrivaldirectv2.*' \
  :adapters:inventory-store:jvmTest \
  --tests 'com.ukkera.pos.inventory.store.independent.unpricedarrivaldirectv2.*' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.arrivalapprovalclient.*' \
  :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.independent.arrivalapprovalclient.*'
```

Affected Android production compilation also completed successfully:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain \
  :ui:app:compileAndroidMain :apps:android:compileLocalTestingKotlin
```

Only result documentation changed after these runs; production code, test inputs
and assertions remained unchanged. The selected database read-refusal tests include
real Room denied/non-write behavior; they are not a positive native company fixture.
Encrypted client file/reopen checks use controlled endpoint replies, and controller
checks use controlled display data. No genuine positive Master issuance, v3
consumption, history recovery, business commit or RPC was executed by this queue.

The six new supplemental codec methods bind unchanged
[ASR-10/12 expectations](../../designs/approval-safe-replacement/cases.md).
They check original/current witness separation, exact selector preservation,
consumed-copy conservation, current-codec v2 readability and canonical inner
bytes, and refusal of missing/null/unknown/unpaired v3 fields. Fixtures and extra
metadata are inert representation carriers. They do not authenticate native
origins, retirement, current grants or business consumption.

## Remaining work and coverage limits

- A negative/nonterminal retirement reply can leave the durable ceremony
  lookup-only indefinitely; conclusive nonretirement/retry-release remains open.
- Genuine native/Master issuance, current grants, consumption/retirement races,
  original stock/business effects, non-device persistence/restart and protected
  RPC integration remain [#59](https://github.com/ukkera/kmp-apps/issues/59).
- Recovery-epoch history and unsupported producers are not enabled by this change.
  Serial Master/history/stock/arrival/UI consumers and broader platform composition
  remain unfinished. The Android founding failure/durable outcome remains unresolved.
- All **16 ASR whole cases / 123 complete variants remain NOT_RUN/UNBOUND**.
  Bounded representation, controlled endpoints and encrypted client reopen do not
  promote any genuine positive native/business case to PASS.
- Installed/device runs remain [#63](https://github.com/ukkera/kmp-apps/issues/63);
  owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).
  [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) blocks dependent
  protected remote integration only; the official dependency is unchanged.

No Feature closure, owner-ready APK, complete local-system or production-readiness
claim. Central implementation and verification remain held.
