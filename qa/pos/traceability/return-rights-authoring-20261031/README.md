# Native return-rights authoring connection — 31 October 2026

**Development incomplete; owner acceptance pending; central held.**
Source baseline: `9a9f327d057afcca4bcd473cf9d310f58dabbefd` plus the
production and independent harness changes in the commit containing this record.
Later changes are not implicitly verified.

## Implemented and reviewed

The shared Catalog root now connects the [authoring contract](../../contracts/LOCAL-RETURN-RIGHTS-AUTHORING.md)
to the actual original company-publication owner. Explicit documentary inputs,
exact original review, separate company-head authentication, original completed-
output recovery and employee activation staging remain distinct actions. The
existing saved-operation workflow owns explicit lookup/submit/result/ACK. The
protected current/historical policy pages remain read-only.

The gateway verifies original company/root/purpose/content/digest/key/native
signature trust. Journal lookup precedes any fresh CURRENT capture; original and
concurrent-original recovery preserve the saved request, actor/device/scope,
operation, envelope and CAS. Fresh staging alone accepts actual ABSENT zero or
joined PUBLISHED local active revision. Unavailable, denied, malformed, unsupported
or exhausted sources cannot supply a CAS. Potentially durable failures remain
uncertain rather than silently creating a replacement operation.

Separate source review found and resolved a stale-permission snapshot immediately
before fresh staging. The final write boundary now refreshes the same credential
lease's authoritative session view, rejoins actor/device/scope and checks the
actual branch permission. This does not recapture CAS. Master submission still
independently enforces current authorization and atomic activation.

The shared entry owns permitted unsigned input and original recovery coordinates.
Private native reviews and transient head credentials retire with the presentation
lifetime. Accepted employee denial clears all three Catalog authoring holders;
retired callbacks cannot clear replacements. Independent sibling draft/working
guards prevent one card from erasing another card's dirty/critical protection.
No legal source fetch, customer-receipt facts, return eligibility, refund authority,
stock movement or money effect is inferred from documentary signing or staging.

## Verification

Affected Android application/gateway compilation passed:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin --offline --console=plain
```

After the reviewed final fresh-permission correction, affected gateway Android
compilation passed again:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain --offline --console=plain
```

Compilation is not APK assembly, installation, native signing or runtime acceptance.
The [independent v1 freeze](../../designs/return-rights-authoring-v1/FREEZE.md)
contains18 whole cases. Focused JVM execution **PASS:51 methods**, zero failures/errors/skips:
**14 new authoring methods +21 original-recovery regressions +16 shared session
regressions**. Source and frozen-harness review accepted the bounded wiring.

```sh
xvfb-run -a ./gradlew :ui:app:jvmTest \
  --tests '*returnrightsauthoringv1.*' \
  --tests '*sessionpresentationv1.*' --tests '*sessionnoaccessv1.*' \
  :adapters:app-gateway:jvmTest --tests '*returnrightsauthoringv1.*' \
  --tests '*returnrightsclientrecoveryv1.*' --offline --console=plain
```

[Exact executed methods](method-results.csv) and [whole-case boundaries](case-results.csv)
record the actual result. The new checks exercise literal unsigned D0/D1 draft/
editor mapping, detached canonical native-proposal bytes/digest, the production
unavailable default, shared entry/controller/navigation guards and cleanup, stale
controlled denial exclusion, rendered English/Arabic unavailable semantics, and
actual generic unsigned staging refusal without dispatch or journal write.
The rendered method ran under JVM Compose, not an installed Android/Apple UI.

These checks do **not** exercise the dedicated positive native authoring gateway,
company-head approval or head-secret cleanup, genuine original signed outputs,
journal-first CAS staging/recovery, production persistence/Master/admitted RPC or
business-ledger effects. Constructor-only/controlled session observations are not
authenticated admission or durable recovery. All18 whole cases remain NOT_RUN;
no unexecuted assertion is counted as passed.

## Remaining development

All whole cases and unexecuted native/platform/failure variants remain NOT_RUN.
The bounded source connection does not qualify genuine company-head signing,
current-schema native/journal/Master/SQLite/admitted-RPC, restart/restore, installed
UI or unchanged business ledgers. Positive return qualification still needs actual
product/customer-receipt/original-promise evidence and transaction-backed decisions.
Unavailable native/platform and official-library dependencies remain explicit;
no accepting fake or POS-maintained SDK fork is introduced.

Owner/device acceptance remains in [#61](https://github.com/ukkera/kmp-apps/issues/61).
No Feature closure, current APK, owner-ready prototype or central authorization
is established by this increment.

## Subsequent artifact checkpoint — 1 November

Signed application/runtime-test APKs assembled from `0d88876` and passed signature/
manifest inspection. [Exact build and artifact limits](../android-current-build-20261101/README.md).
This is not native authoring execution, whole-case coverage or installed-platform
acceptance. All previously unrun obligations remain unrun.
