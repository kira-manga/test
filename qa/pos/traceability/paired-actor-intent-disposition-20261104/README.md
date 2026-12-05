# Independent actor-intent opening — 4 November 2026

Scope: #49/#50, additive to supplier attachment at `1b2b9ffa`.

## Correction and source review

Actor opening no longer inherits the device credential action. An authenticated
employee with no allocation can explicitly ENROLL on a genuinely reopened device
ledger. Existing actors require explicit REOPEN/RECOVER. Both actions are captured
in the shared immutable selection and separately reviewed in the common setup UI.
Omitted additive arguments retain existing source-call defaults.

The shared classification is not authority. Android still authenticates the complete
original ledger and fresh actual Master Current; new allocation is durably retained
and read back before actor keys/files/head. Missing or uncertain originals are not
pristine. Original identity, confirmed-close and recovery rules remain unchanged.
No persisted or wire format changes and no additional business profiles.

Source review found no remaining concrete defect in this bounded correction:
native allocation/custody/source and composition retain currentness, original
ownership, durable ordering and cleanup; shared selection includes both actions.
This conclusion is not a native or runtime pass.

## Executed verification

Affected production compilation passed:

```sh
./gradlew :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --console=plain
```

Focused automation uses this command:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*pairedactorintentdisposition.*' \
  --tests '*applicationlanattachment.*' \
  --tests '*applicationauthenticationattachment.*' \
  --tests '*supplierrpcworkflow.*' --console=plain
```

**110 JVM methods passed: seven new supporting methods and 103 unchanged
regressions; zero failures, errors or skips.** The seven new methods cover the
classification/settings slices below. The regressions comprise 29 LAN settings/
coordinator, 44 application-authentication and 30 supplier-gateway methods.
Test source review confirmed the frozen fixture mappings and explicit limits.

## Frozen scope and remaining qualification

The unchanged [v1 specification](../../designs/paired-actor-intent-disposition/README.md)
contains six SUPPORT and eight separate genuine integration groups. Seven new JVM
methods wire PAD-S001–S003 and the PAD-S004 construction-only guard: 60 classification
tuples, nine pairs, 81 comparisons, three legacy omissions, six explicit differing
actor pairs and 16 completeness inputs. PAD-S006 has only its comparison subset;
late-result/retirement schedules and PAD-S005 installation remain unwired.

Host policy/settings checks do not qualify interactive UI, native ledger absence,
keys/files/head, real RPC, persistence, employee switching or process restart.
All eight genuine groups remain NOT RUN. All 52 whole supplier cases and Q01–Q05
remain unchanged. The prior 20 schema-fixture failures were not rerun or converted
to passing results. Required #56 → #59 and Apple #57 remain incomplete.

Installed execution belongs in #63 and owner acceptance in #61. Earlier signed
Android packages at `1b2b9ffa` predate this correction. No refreshed APK, runtime,
whole-workflow completion or owner-ready claim is made.
