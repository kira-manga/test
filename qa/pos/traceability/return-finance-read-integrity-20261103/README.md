# Accepted-return finance read integrity — 3 November 2026

Scope: #53 → #27 → #5; genuine production integration #59 and deferred
installed verification #63 remain separate. Changes build on `e9463608`.

The accepted-case finance route now applies the existing strict refund validator
**after exact case/sale/return/portion/quantity binding and before pagination or
private row construction**. Invalid currency, amounts, tender conservation,
attempt shape or recovery-field privacy produce unavailable finance data; no
acceptance, payout, stock mutation or accepting fallback is added. Existing
shared V3 payout preparation/observation/application/recovery is not duplicated.

## Review and automated result

Source and harness review accepted the bounded change. The actual public gateway
read route checks exact CASE → ACCEPTED requests and zero execute/lookup/journal
calls, rather than invoking only a private helper. Frozen expectations remain
[return-finance-read-integrity-v1](../../designs/return-finance-read-integrity/README.md).

Ordinary Gradle verification, JDK 21, offline cached dependencies:

```sh
./gradlew --offline --no-daemon :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.returnfinancereadintegrity.ReturnFinanceReadIntegrityFrozenGatewaySlicesTest' \
  --tests 'com.ukkera.pos.app.gateway.independent.ordinaryreturnqualification.*'
```

**BUILD SUCCESSFUL; 25 JVM methods passed, zero failures/errors/skips:**
14 new finance supporting slices, six ordinary-return preparation/read regressions,
and five ordinary-return result-admission regressions. The test XML reports these
counts for the corresponding three classes. Production JVM prerequisites and
all gateway test sources compiled. Previous compatible Android compilation is
historical; this run is not a new Android build.

An earlier attempt excluding completed dependency tasks failed before execution
because Kotlin's `friendPathsSet` provider queried an excluded database compile
task. No test passed in that attempt. The corrected ordinary dependency graph
above succeeded; the failure is retained separately and is not an application
failure or a requirement for custom build tooling.

## Exact limits

The fourteen methods cover six valid aggregate/tender/attempt field slices,
exact malformed M02/M03/M05/M06/M07/M08 refusal slices, controlled A02 denial and
A06 delayed-data withholding after credential-lifetime loss. The single-portion
carrier is explicit inert supporting binding, not the frozen original
**two-portion** source. Controlled endpoint denial is not actual Master authority.

All **nine whole RFRI cases remain NOT RUN**. Original two-portion/header,
acknowledged/local/applied payout history distinctions, actual protected caller
privacy and revocation, M01/M04/M09/M10, recovery schedules and native
SQLite/RPC/restart behavior remain UNBOUND. A canary scan of controlled rows is
not native pre-serialization disclosure proof. External payout remains employee
attestation, never independent bank verification.

No Feature closure, refreshed APK, installed-platform acceptance or product-ready
claim follows from these supporting results. Central work remains held.
