# Container deposits: native store verification — 15 November 2026

Task [#82](https://github.com/ukkera/kmp-apps/issues/82), under #27 / Epic #5.
Application source: [`91fd8c2e340fdfe846764914a2eb7baf4114f04f`](https://github.com/ukkera/kmp-apps/commit/91fd8c2e340fdfe846764914a2eb7baf4114f04f)
on `implement/ukkera-pos-local`, following the original deposit implementation
`dcb6d3fc` and desktop publication prerequisite `73de39f0`.
This closes the bounded Master store/source scope. Gateway/UI, restart history,
whole frozen CAT-10 acceptance and owner acceptance remain separate work.

## Implementation and source review

The seven preserved deposit integration methods now use the actual company
owner's SKU/unit publication proposal, retained review, named-head approval and
root-verified output. A signature-loss gate can refuse genuine verification; it
cannot accept a replacement signing authority. Production business rows still
originate in authenticated Master commands, with real native installation,
installation ACK, confirmed close, operational reopen and login.

Required execution exposed four production defects:

- Normalized stock index UPSERT hit the native BEFORE INSERT identity guard
  before SQLite selected its update branch. The writer now uses its already
  sealed aggregate expected generation to choose INSERT or revision-checked
  UPDATE, requires exactly one changed row and preserves the existing key/rowid.
  Aggregate/index writes stay in the same confined transaction. Native guards,
  capture, census and history grammar are unchanged.
- Excess collection/refund quantities omitted the mandatory monetary limit use,
  preventing the intended durable refusal. The handler now binds the requested
  signed amount independently of quantity eligibility and rejects excess before
  any transition. Overflow still fails closed. Signed absence has a distinct
  zero-liability proposal that can only reject `NO_DEPOSIT_TERMS`.
- Missing or untrusted original terms threw through native custody. Known
  successful-read content refusals now use a dedicated unavailable signal and
  the existing `SOURCE_UNAVAILABLE` prepared restriction. It cannot evaluate or
  persist a business mutation. SQL, cancellation, signature-adapter exceptions
  and unexpected custody failures retain the existing uncertainty handling.
- Loss of current signature trust also reached original normalized-sale
  qualification before terms preparation. A false original-SKU verifier result
  now uses the existing original-publication-unavailable signal. Deposit
  preparation handles that signal through the same unavailable restriction;
  full original-sale validation is retained and incomplete proofs are discarded.

The review covered current CASH_MOVE/REFUND_RECORD authority, actual open drawer
custody, revisions, sold/remaining quantities, available cash, exact immutable
signed terms and retained installer, atomic cash/entitlement/movement/claims/result,
original collect/refund checks, bounds and compatible bytes. No accepting
security/history default, command/read version, schema, migration, publication
grammar, native deadline or platform key policy changed. Reusable logic remains
in commonMain. This is an implementer source review; no separate independent
review is claimed.

The negative fixture no longer borrows Room outside the real native invocation.
Committed result counts use external read-only SQLite. Deliberate missing-row
and 100-to-101-minor tampering use an isolated external transaction, restore every
aggregate trigger's exact DDL before production resumes, and never rewrite
native history to endorse the damaged row. No fake native frame or receipt is
introduced. Six whole test method bodies and publication inputs are unchanged;
the seventh preserves both original fault inputs and all original assertions,
with corruption plumbing and its byte-difference check moved into the fixture.
Original requirements, independent/frozen tests and historical evidence remain
untouched.

## Verification

The final ordinary Gradle batch finished **BUILD SUCCESSFUL** (2m 20s), with zero test failures/errors.

| Check | Methods | Passed | Skipped | Final batch result |
|---|---:|---:|---:|---|
| Sales domain JVM | 149 | 149 | 0 | Up to date; reused unchanged sources |
| Sales store JVM | 603 | 603 | 0 | Up to date; reused unchanged sources |
| Catalog store JVM | 401 | 401 | 0 | Up to date; reused unchanged sources |
| Inventory store JVM | 183 | 183 | 0 | Up to date; reused unchanged sources |
| App gateway JVM | 1,339 | 1,339 | 0 | Executed; passed |
| Database JVM | 1,116 | 1,101 | 15 | Up to date; reused unchanged sources |

All seven deposit integration methods executed and passed in the preceding full database run; the final batch reused that successful execution of unchanged source.
Desktop compilation and affected Android module/local-testing application compilation passed.
Compilation tasks marked up to date reused unchanged outputs; no device execution is implied.
The fifteen database skips are the explicit-namespace TCP methods described below, not deposit cases.

Task selection from `apps/pos`, JDK 21:

```sh
./gradlew :domain:sales:jvmTest :adapters:sales-store:jvmTest \
  :adapters:catalog-store:jvmTest :adapters:inventory-store:jvmTest \
  :adapters:app-gateway:jvmTest :core:database:jvmTest \
  :apps:desktop:compileKotlin :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain :adapters:catalog-store:compileAndroidMain \
  :adapters:inventory-store:compileAndroidMain :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin --continue --no-daemon --max-workers=1
```

The actual working source/test bytes were verified before committing them at the
source revision above; no additional clean-head execution is implied.
The focused original-terms/signature-loss and signed-absence rerun also passed:
two methods, zero failures/errors/skips, BUILD SUCCESSFUL in 6m 1s.

The seven store methods cover collection of two containers (cash 1,000 → 1,200
minor; payIns 200), partial/full cash refunds (1,100 → 1,000; payOuts 200), exact
retry recovery, duplicate/stale/excess/exhaustion refusal and final reads;
logged-out refusal; original 100-minor terms despite a later 900-minor catalog;
signature unavailability and missing/tampered originals without a new retained
result; signed absence; insufficient cash; and legacy-quote refusal. Each case
requires confirmed native close. These use a finalized zero-priced normalized
sale and synthetic amounts, not a physical-payment acceptance claim.

## Preserved failures and remaining scope

Prior failures are retained, not counted as passes: the earlier pre-#87 SKU
installation failure; native index identity-guard failure; exhausted-refund
authorization failure; the old negative fixture's unauthorized Room borrow;
ordinary compile/import failures; missing-original and original-signature
exceptions crossing native custody. Temporary storage exhaustion and child-JVM
temporary-capacity propagation also caused failed/aborted attempts. A subsequent
gateway Unix-domain socket test rejected an overlong temporary-directory path;
its rerun used an available short private temporary root without changing test
expectations or production transport. The full database execution in that batch
is recorded separately from its gateway failure. Those runs
remain failures or aborts; the final successful executions are identified above.
Native custody, unknown-state retention and confirmed-close assertions were
never bypassed to make a run pass. Earlier dated checkpoints remain unchanged.

The unchanged independent [commerce-v1 cases](../../../qa/pos/freezes/commerce-v1/cases.json) **COM-CAT-10-I/E remain NOT RUN**.
Their beverage/deposit quantities and numerical expectations, container inventory
and inspection, admitted clients, fault/restore, UI and platform variants are
not replaced by these supporting checks. The tests above are
**Self-authored, NOT independent**. No whole frozen case pass is claimed.

- [#83](https://github.com/ukkera/kmp-apps/issues/83): gateway actions, publication
  fields, forms, EN/AR labels, report classification and cash-close presentation.
- [#86](https://github.com/ukkera/kmp-apps/issues/86): native deposit/safe-float/
  exchange restart-history producers. This run does not qualify deposit cold replay.
- #27/#59: broader return/deposit acceptance, original-source and admitted-RPC
  bindings; separate container movement and fiscal/legal mapping.
- #88: fifteen TCP methods needing an explicit disposable namespace executor
  remain unexecuted. Its earlier retained-payload failure is neither resolved nor
  reproduced by this run.
- #89: full combined application regression; #57/#78: Apple composition/tooling;
  #90/#63/#61: native Windows/macOS, installed/device/peripheral and owner runs.

#83 is the next ready deposit task. #27 and Epic #5 remain open. Product readiness,
owner acceptance and authorization for central work are not claimed.
