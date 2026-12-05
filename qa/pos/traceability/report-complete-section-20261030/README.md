# Complete current-section report export — 30 October 2026

**Bounded shared implementation; reporting development remains incomplete.**
Feature [#32](https://github.com/ukkera/kmp-apps/issues/32), Epic
[#7](https://github.com/ukkera/kmp-apps/issues/7), automated verification
[#42](https://github.com/ukkera/kmp-apps/issues/42). Owner/device acceptance is
separate in [#61](https://github.com/ukkera/kmp-apps/issues/61).

## Implemented and reviewed

- Shared report UI/controller offers explicit complete-current-section export,
  separate from the default selected PAGE. It retains the displayed VIEW cursor
  and explains current-document/non-period semantics and bounds in English/Arabic.
- Complete export walks root to terminal at one branch revision, validates the
  exact cursor/row chain and preserves each page's actual observation time.
- The whole CSV, including source/completion metadata, is bounded to 65,536 bytes
  and 128 data pages. It refuses rather than returning a truncated success.
- A fresh Master EXPORT root read confirms content before completing the container;
  another follows private spooling before disclosure. PAGE now also rechecks its
  selected source after spooling. Native current-owner checks remain required.
- Original audit-acknowledgement recovery can precede fresh EXPORT metadata access.
  This route looks up recorded originals only, never submits on absence, and
  rechecks each original before returning an opaque acknowledgement. It does not
  disclose native receipts, paths, CSV or file presence, nor grant publication.

Separate source review found three necessary corrections: PAGE post-spool authority,
actual UI/coverage history wiring, and recorded-only original recovery. All were
reviewed as corrected; no blocking source correction remained within that scope.
A separate harness review accepted the ten assembler methods unchanged after
checking frozen fixture conversion. Review is not runtime or full-feature acceptance.

Public behavior: [complete-section contract](../../contracts/LOCAL-REPORT-COMPLETE-SECTION-v2.md).
The nine changed production files are in `commonMain`: sales-store CSV/contract/storage,
app-gateway export workflow, and shared presentation/delivery/controller/screens.
No platform implementation, schema, library fork or central service was changed.

## Actual automated checks

The initial coordinated Gradle run succeeded:

```sh
./gradlew :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.reportcompletev2.CompleteReportFrozenContractSlicesTest' \
  :ui:app:jvmTest --tests 'com.ukkera.pos.app.AppNavigatorTest' \
  --tests 'com.ukkera.pos.app.TrainingAndLocaleTest' \
  --tests 'com.ukkera.pos.app.UkkeraRuntimeTest' \
  :adapters:app-gateway:compileKotlinJvm \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin \
  --offline --console=plain
```

- Three independently specified L0 report slices passed, zero failures/errors/skips.
- Eighteen unchanged UI/runtime methods passed: eleven UkkeraRuntimeTest and seven
  TrainingAndLocaleTest. No separate AppNavigator XML result was produced; it is
  not counted as an additional pass.
- Gateway JVM, Android application/shared dependencies and Desktop compilation
  executed. This was not APK assembly/signing/installation or an Apple build.

The separately reviewed frozen CSV harness also executed successfully: **ten
methods / fourteen controlled assembler variants passed**, zero failures/errors/skips.
It checked exact F12/F0 bytes, F128 content, bad cursors/source cuts, metricless
refusal, terminal/confirmation requirements and valid 65,535/65,536/65,537-byte
container boundaries:

```sh
./gradlew :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.reportcompletev2.CompleteReportFrozenCsvSlicesTest' \
  --offline --console=plain
```

The separately reviewed workflow harness also passed **nine JVM methods / seventeen
controlled variants**, zero failures/errors/skips:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.reportcompletev2.LocalBranchReportFrozenWorkflowSlicesTest' \
  --offline --console=plain
```

It invokes the production common export workflow and receipt/delivery state machine
using scripted Master replies and volatile native primitives. It checks exact F12/F0
bytes and dispatch order, PAGE post-spool recheck, C1/C2 changed-source/current-read
refusals, client lifetime barriers, chooser/Begin denial, the native commit-start gate
and denied Finish after a known controlled save. Original operation bodies/IDs are
compared within each run, not against the unbound fixed I32 fixture.

The initial nine-method execution failed during harness construction with a JVM
internal-override linkage error; no business assertion ran. That failure is retained,
not relabelled. The corrected JVM-only harness uses ordinary test compiler friendship
with UI/database main outputs; production APIs are unchanged and no diagnostic
suppression remains. Separate review also required exact sixteen-column CSV records
to prevent a PAGE false positive. Frozen business inputs/expected outcomes are unchanged.
No further application/platform build was needed for this test-only integration.

See [assertion/result mapping](RESULTS.csv) for exact bounded outcomes. Tests
apply to the production/test code integrated with this record; no production
changes were made between the reviewed source and initial compilation.

## Requirements and incomplete proof

[RE32-DESIGN-v1](../../freezes/report-complete-section-v1/README.md) retains ten
whole cases. Its [RE32-SUPPLEMENT-v2.0](../../freezes/report-complete-section-v1/supplement-v2/README.md)
adds seven; original cases, assertions, fixtures and reference bytes are unchanged.
The focused mapping retains TAX-09, CFG-05/06, REL-03/04/07/10, UX-06/08 and their
specified security/database gates. A passing slice does not pass a whole original
scenario or alter the [325-row requirement map](../../../../docs/pos/planning/REQUIREMENT-ISSUE-MAP.csv).

The assembler tests supply frozen pages, revisions and times to production CSV
code. They do not execute authentic source/confirmation reads, demonstrate current
Master authorization, prove page-129 dispatch suppression, persist Begin/Finish,
perform native IO, or recover after process restart. The initial L0 mathematical
buffers are not business CSVs. Historical legacy PAGE byte equality and old-consumer
qualification are still unbound.

The controlled workflow checks do not verify real Master authorization, Room/SQLite,
admitted RPC, filesystem durability or process restart. F128/F129 limit1 dispatch,
fixed-I32 recovery, genuine S207 restart capture, additional negatives and legacy
byte equivalence remain unverified.

Native chooser/non-overwrite/spool/digest verification, true source ledgers,
permissions/session races, duplicate/lost responses, cancellation/restart recovery,
admitted RPC and required platform integration remain unverified. An opaque recovered
audit result does not establish that a file is present. No signed current APK,
installed app, Apple build, whole Feature pass or owner-ready build is established.

Compatibility: null coverage is omitted to retain legacy PAGE format by construction;
actual legacy byte equivalence is not proved. Older strict readers reject non-null
COMPLETE records; their all-receipt scans may be unavailable after downgrade. General
mixed-version/downgrade support is not qualified.

Period totals, broader sales/cash/tax/stock/kitchen/returns/purchasing reports,
reconciliation, alerts, larger exports and full original reporting scope remain
required under #32. Larger exports are not silently deferred to central services.
Suitable official P2pKit/admitted-RPC qualification remains a dependent integration
requirement. Central implementation and verification remain held.
