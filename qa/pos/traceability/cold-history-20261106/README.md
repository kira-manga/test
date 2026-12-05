# Bounded native history — partial integration

Owners: [#51](https://github.com/ukkera/kmp-apps/issues/51),
[#53](https://github.com/ukkera/kmp-apps/issues/53) and
[#59](https://github.com/ukkera/kmp-apps/issues/59). The latest Android fixture/packaging
increment uses production `28dee76ec7f3ef30bfa6d43e550157809c2780b2`; the owning Issues
link its integrated commit. **Large-history receipt/restart support is not complete.**

## Ordinary FOOD current-state closure — 6 November 2026

The shared cold path now traverses the complete FOOD current census, retains the
genuine last-writer original owners and compares literal AFTER effects before
typed-state construction. Current stock sources, first issues, membership indexes
and claims join through the same native session. Pending children and unsupported
families remain held; existing retention and authorization bounds are unchanged.

Source review accepted; **50 existing supporting JVM methods and affected Android
production compilation passed**. These regressions do not directly exercise the
new non-empty native join. Frozen ordinary-check cases are **NOT RUN**; identity,
mixed-state amount, catalog-cursor and extended-workload prerequisites remain.
Native FOOD payment/refund selectors are not enabled and no APK was rebuilt.
[Exact source scope, commands and remaining integration](ordinary-food-current.md).

## Original-cost fixture and Android packaging — 6 November 2026

The COS-001 native fixture now binds original sale cost through the separately
authorized complete stock history: exact Finalize issue, quantity −2, original
value −4,000 EGP minor and original timestamp, unchanged across both owner reopens.
Source review and harness compilation passed. Fatal lint and app/test packaging
also passed; signatures, matching retained signer, minSdk24/targetSdk37 and ZIP
alignment were verified. **No installed execution or whole-case pass.** Payment
receipt identity/count, presentation and broader variants remain unbound.
[Exact binding, artifact identities and remaining work](retail-native-original.md#original-cost-binding-and-refreshed-android-pair--6-november).

## Supplier CASH original selection — 6 November 2026

The next bounded shared increment adds only the exact existing supplier CASH V1
command/profile pair. Source review accepted the selector/ownership/ancestry
boundary; **three supporting JVM DATA methods passed**. Genuine Start/native
authority, direct-only supplier Start, exact effects and full purchasing/cash
source qualification remain required. Affected Android production compilation
passed; no supplier business, native restart or whole CSP case is qualified.
[Exact changes, command and remaining work](supplier-cash-original.md).

## Retail refund and native cash-sale fixture — 6 November 2026

The shared cold selector now recognizes the exact existing retail-refund V3
command/profile pair as well as payment V3. It retains genuine original Start
authorization, source pairs, reservation/writer checks and exact effects. Accepted
return ancestry is still required; unsupported policies/approvals remain unavailable.
Source review and **eight selected JVM DATA methods passed**: four new frozen
refund checks and four payment regressions. Affected Android production and
runtime-harness compilation passed, including focused recompilation after the
original-line assertion correction. Final fixture source review found no
outstanding concrete defect in this bounded implementation.

At this earlier checkpoint the Android COS-001 backend fixture bound genuine setup, Start/publication/
capture, separate application/finalization, protected reads and two actual owner
close/reopens. **It is not executed or whole-case qualified.** Displayed instruction,
distinct payment receipt, original sale cost, UI/LAN/lost-reply and process-crash
bindings were incomplete. The original-cost binding is added above; CRF-001–003,
COS-001–012 and G513 remain UNRUN.
[Exact scope, commands and limitations](retail-native-original.md#retail-refund-follow-up-and-native-cash-sale-fixture--6-november).

## Retail payment checkpoint — 96e3653a, 6 November 2026

Shared replay now recognizes the existing retail-payment V3 native original and
borrows its genuine earlier authorized physical Start instruction. Exact original
authorization, native source rows, reserved-operation fence, writer provenance and
installed producer effects remain mandatory. Unrelated earlier native facts are
inert, strictly framed DATA; chronological authentication observation creates no
business proofs. This avoids recursively fully rejoining unrelated payments.

Source review found no remaining concrete defect in the five changed files and
supporting binding. **50 selected JVM methods and affected Android production/
runtime-harness compilation passed.** The four new methods exercise only frozen
COS-DATA comparison cases, not native proof or financial effects. Limits and formats
are unchanged. [Exact source scope, commands, results and remaining work](retail-native-original.md).

**Remaining:** genuine original-Start/current-authority/persistence/restart
integration, other native cold families and G513. COS-001–012 remain UNRUN;
non-device native composition is still required. No new APK or installed pass.

## Receipt membership checkpoint — 5c6bb92d, 6 November 2026

This preceding increment was based on `dd90ae7e5da6f042bb1bd557f15248e997ba679e`.
Its results describe the receipt-membership change, not the later native-original
implementation above.

The shared receipt membership now uses bounded encrypted DATA owned by the native
installation lifetime, rather than retaining branch-wide seed/Room-owner maps.
The live root is never imported from disk. Separate sale and event identities
preserve complete selected-sale membership and global event uniqueness; each sale
still has at most 64 locators. Missing, partial, corrupt or substituted blocks
fail instead of proving absence.

Only the complete main scan builds membership. Independent immutable EVENT
lineage, current census and projected counts must agree; earlier-original loans
cannot contribute entries. Startup actually parks DATA, closes the original
read and reobserves its exact original before reopening that separate resource
for admission. Empty installation needs the actual COMMITTED installation and
the existing complete empty-installation proof.

After admission, only actual COMMITTED settlement, normal outer completion and
the exact captured original/image projection advance membership. A later DATA
failure preserves the settled original, denies further use and never retries its
financial effects. Locator loans remain charged until their actual frame closes.
The index/tree use two 8 KiB reservations and one shared 2 MiB operation allowance;
the existing 64 MiB, 256-command and 4,096-version bounds are unchanged. This is
accounting policy, not measured platform-memory qualification.

Source review covered common projection/ownership, native resource lifetime,
settlement and cleanup. The corrected Room failure path keeps raw close on its
original actor context; only DATA parking uses noncancellable cleanup. The Android
compile found two ambiguous coroutine-lambda receivers in DATA parking; both now
explicitly identify the native DATA owner. No schema, wire format or SDK version
changed.

**JVM verification:** 46 selected methods passed, with no failures, errors or
skips: seven new receipt-membership DATA checks, 14 existing receipt-selector
checks and 25 existing cold-history checks. The new methods bind supporting
parts of frozen [RMD-D01–D04](../../designs/receipt-membership-data-v1/cases.md)
to the real common tree with controlled blocks, not native authority. They cover
both input orders, unrelated growth through 1,000, event uniqueness, exactly
64/refuse 65, and missing/changed/partial/substituted block refusal. The fault
fixtures must actually serve the intended bad block before rejection can pass.

```sh
./gradlew --offline :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.receiptmembershipdatav1.*' \
  --tests 'com.ukkera.pos.database.independent.receiptselectorv2.*' \
  --tests 'com.ukkera.pos.database.coldhistory.*'
```

Affected Android production/runtime-harness compilation **passed** after the
receiver correction:

```sh
./gradlew --offline :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :apps:android-runtime-tests:compileLocalTestingKotlin
```

The initial receiver-error compilation remains a failed attempt, not a test
result. No APK was rebuilt or installed for this increment; harness compilation
does not establish runtime behavior.

**Remaining at this checkpoint:** native Start/approval/refusal/FOOD cold-family implementation and
genuine native ownership, authorization, settlement/failure, concurrency, original
recovery and restart integration. The unchanged G513 corpus (513 unrelated sales,
32,832 EVENTs) and larger CHB rungs remain unverified. These supporting tests do
not qualify actual receipt heads, original sold quantities, authenticated absence,
native admission or whole workflows. #51/#53/#59 remain open; device/owner testing
stays in #63/#61, and the signed `75308e99` APK pair predates this work.

<details>
<summary>Earlier transcript checkpoint — dd90ae7e (source-specific history)</summary>

The following results and remaining-work statements describe `dd90ae7e`, based
on `8761749174c19f2e409c18e524344e509f23c0f3`. The receipt-membership work above
supersedes its first remaining implementation item; the earlier results do not
verify that later change.

## Implemented and reviewed

- A source-owned encrypted temporary workspace holds a complete native DATA
  transcript and indexed event/lineage/current-row/original locators. Shared
  replay still performs genuine chronological authorization and business joins;
  decoded DATA and joined markers cannot grant authority or replace final closure.
- Ordinary captures and enrolled-employee proofs retire after their exact joins.
  Recursive earlier-original loans share the same byte/command/version budget.
  Reservations precede owned allocations; failures retain the unavailable result.
  Native read and workspace cleanup remain separate actual operations.
- The existing limits are unchanged: 256 simultaneously owned commands,
  4,096 retained capture versions and 64 MiB shared accounting. Scanner security
  state is now charged to that ledger. Streamed command/approval candidates use
  bounded high-water accounting rather than accumulating total-history charges.
  Security snapshots are still conservatively cumulative; this is not a measured
  platform-memory guarantee or completed large-security-history support.
- Cold publication closure checks exact native sources against unique successful
  main joins, excludes earlier-original loans from coverage, and preserves the
  existing unresolved-pending exception. The full scan and retirement checks must
  still succeed. Native publication integration remains unexecuted.
- Pricing publication pagination consumes the complete source while retaining
  only the two smallest eligible keys. Receipt history readers stream relevant
  claims/EVENTs and retain original sold quantities independently of remaining
  return entitlement.
- A failure after actual native settlement preserves that settled original and
  denies further DATA use; it does not retry the consumed frame or invent rollback.
  The Android workspace uses the public API-compatible `Os.remove` operation.

Source review found no remaining actionable defect within these reviewed changes.
This does not qualify unfinished native admission or the complete business workflow.
Persisted application schemas, RPC contracts and SDK version are unchanged.

## Automated verification

The current source passed **79 focused JVM methods** on 6 November 2026, with
no failures, errors or skips:

| Selection | Passed | Evidence boundary |
|---|---:|---|
| Database `coldhistory.*` | 25 | Inert transcript/index and shared count/byte-accounting behavior. |
| Database `independent.receiptselectorv2.*` | 14 | Exact locator validation, detached Room and growth-input supporting checks. |
| Catalog pricing-original portable slices and catalog-successor history/snapshot | 11 | Existing pricing/publication and successor regressions. |
| Sales `RetailCustomerReceiptFrozenV1ProductionTest` / `RetailCustomerReceiptFrozenV1SourceValidationTest` | 29 | Existing receipt planner and source-validation regressions. |

Commands, from `apps/pos` with JDK 21 and the configured Android SDK:

```sh
./gradlew --offline :adapters:sales-store:jvmTest \
  --tests '*RetailCustomerReceiptFrozenV1ProductionTest*' \
  --tests '*RetailCustomerReceiptFrozenV1SourceValidationTest*'
./gradlew --offline :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.coldhistory.*' \
  --tests 'com.ukkera.pos.database.independent.receiptselectorv2.*' \
  :adapters:catalog-store:jvmTest \
  --tests '*PricingOriginalWorkflowV1PortableSlicesTest*' \
  --tests '*CatalogSuccessorV1HistoryTest*' \
  --tests '*CatalogSuccessorV1SnapshotTest*'
```

These supporting checks do not establish native ownership, cold-history admission,
G513 or whole-workflow acceptance.

Affected Android production and runtime-harness compilation also **passed**:

```sh
./gradlew --offline :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :apps:android-runtime-tests:compileLocalTestingKotlin
```

No APK was built or installed by this check; the harness was compiled, not executed.

The first Android compile rejected unavailable `Os.unlink`/`Os.rmdir` calls.
After replacing them with public `Os.remove`, Android security compilation passed;
database compilation then found a nullable mutable-property smart cast. A local
snapshot now preserves the same guarded join without that invalid smart cast.
These failed attempts remain historical failures, not behavioral test results.

## Remaining development and verification

1. **Bounded post-admission receipt membership:** the cold endpoint still refuses;
   the existing admission seed and Room owner still hold branch-wide maps/sets.
   Replace that retention with exact, bounded, native-owned DATA membership,
   preserving authenticated completeness/absence and COMMITTED-only publication.
   Keeping a scratch/native-read handle alive after close is not an acceptable fix.
2. Complete remaining cold native-Start, approval/refusal and FOOD family joins.
   Their guards remain in place; unsupported history must not become available.
3. Execute genuine source, ownership, closure/failure, current-authority,
   revocation/concurrency, original recovery and restart integration. Supporting
   arithmetic/planner tests do not satisfy those assertions.
4. Run the unchanged receipt G513 corpus: 513 unrelated sales and 32,832 EVENTs,
   with the original sold quantities, W/W-ALT/W→L results and per-sale bounds.
   Then qualify the larger cold-history rungs and actual resource profile in the
   [frozen design](../../designs/cold-history-bounded-workspace-v1/cases.md).

No G513, native workspace, installed Android, Apple/Desktop, full workflow or
owner-acceptance pass is claimed. The signed `75308e99` APK pair predates this
increment. Device execution remains [#63](https://github.com/ukkera/kmp-apps/issues/63)
and owner acceptance [#61](https://github.com/ukkera/kmp-apps/issues/61); missing code
and required non-device integration remain development work. Central work stays held.

</details>
