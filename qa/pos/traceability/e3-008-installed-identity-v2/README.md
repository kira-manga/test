# E3-008 installed-application identity v2 — shared implementation evidence

**Issue:** [#78](https://github.com/ukkera/kmp-apps/issues/78) (E3-008)
**Base revision:** `7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (accepted main at implementation start)
**Frozen design:** `qa/pos/designs/foundation-installed-application-identity-v3/`
**Manifest SHA-256:** `d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`

This record covers the shared, device-free implementation slice only. It is not a native
Windows/macOS/iOS result, an installed-package result, a signature/trust result, an owner
decision or product readiness.

**Superseded for the corrected head (8 November 2026):** the later
[PR #80 review-correction record](../e3-008-pr80-review-corrections/README.md) is the current
source/evidence statement. The B1 label-domain, B2 supplementary-`Cf`, M1 iOS-precedence,
M2 signed-mutation, M3 final-source and M4 database-cause statements below are historical
and are corrected there. The frozen v3 bytes and this record's earlier results are preserved,
not rewritten.

## What was implemented

- Additive `commonMain` V2 identity profile with six explicit target kinds:
  `WINDOWS_PACKAGED_APP_V1`, `WINDOWS_SERVICE_V1`, `WINDOWS_PACKAGED_SERVICE_V1`,
  `MACOS_SERVICE_V1`, `MACOS_UI_V1`, `IOS_ACTIVE_APP_V1`.
- Closed platform/role factory discrimination. Unknown, empty, `OTHER`, `UNKNOWN`,
  `ANDROID_V1`, foreign-platform, service/UI-mismatch, v1 `IOS_APP_CONTEXT_V1` and extension
  contexts are refused with the frozen codes. There is no accepting default and no Android V2
  target.
- Field-specific matching: Windows PFN ASCII case-insensitive, AUMID exact, SIDs exact,
  macOS signing identifier/Team ID/DR exact, iOS bundle case-insensitive, App ID group exact.
  There is no blanket case fold.
- V2 target/preparation framing, exact signing-message construction over the entire framed
  `native-preparation/v2` record, signed-body/envelope framing, shape validation and caps.
- Public iOS factory acceptance is hard-refused `REFUSE_POLICY_PENDING` while P1 is unanswered;
  no caller policy switch or accepting fallback exists.
- The unchanged legacy Android V1 preparation consumer now delegates to one shared
  result-returning compatibility implementation. Accepted V1 bytes, role/protection ordinals,
  domains, AAD and matching stay unchanged. The legacy branch label validation now follows the
  frozen 1..640-byte strict-UTF-8 declaration; no accepted legacy byte changed.

### Production files

- `apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/SelfOwnedInstalledIdentityV2.kt`
- `apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/SelfOwnedInstalledIdentityWireV2.kt`
- `apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/SelfOwnedLegacyInstallationCompatibilityV1.kt`
- `SelfOwnedInstallationWireV1.kt` (additive unframed target/body encoders; actual V1
  preparation consumer delegation)
- `SelfOwnedInstallationProfileV1.kt` (frozen branch-label helper)
- `SelfOwnedInstallationDocumentsV1.kt` (prepared branch label uses the frozen declaration)

### Consumer trace

- `SelfOwnedInstallationWireV1.decodePreparation` → `SelfOwnedLegacyInstallationCompatibilityV1`
  → `SelfOwnedNativeSourceV1`, `SelfOwnedNativeInstallationWireV1`, the local provisioner
  registry and native approval paths.
- `SelfOwnedInstalledIdentityWireV2` target parsing is used by preparation parsing; preparation
  parsing is used by signed-body/envelope validation; factory and matcher are used by
  `SelfOwnedInstalledIdentityV2.accept*`; no V2 consumer grants native/Room/employee authority.
- `LocalBranchInstallationV2` carries the original target only through preparation/allocation
  digests, not a raw target. It was traced and deliberately not changed; changing it would
  affect retained V2 allocation/history bytes and is outside E3-008.
- Android V1 signed document, AAD, native journal/key-binding and history formats 2–6 were not
  rewritten.

## Frozen data reproduced

The accepted packet was copied byte-identically; `python3 validate.py` reproduces:

```text
PASS: E3-008 identity v3 static design validation
  canonical vectors: 42
  cap controls: 8
  mutations: 308
  cases: 36 (all NOT_RUN)
  targets: 19; preparations: 6; signing: 6
  iOS target kind: IOS_ACTIVE_APP_V1 (P1 pending)
  manifest files checked: 10; manifest.sha256 checked: yes
  runtime/native/signature/trust verification: NOT RUN
```

The JVM harness reads the same frozen `vectors.json`/`fixtures.json`, verifies all twelve
declared file hashes, and wires the expectations into actual production encoders/parsers,
matchers, factories and document consumers:

- 42 canonical vectors: 5 legacy + 19 V2 targets + 6 preparations + 12 signing vectors.
- 8 cap controls: exact-at-cap trailing and cap+1 oversize outcomes.
- 308 mutations: 40 legacy, 220 V2 target/preparation/signing, 11 factory, 12 cross-version,
  25 native observation oracles.
- 36 case IDs remain `NOT_RUN`; the harness does not rewrite the frozen case status.

### Frozen-data inconsistency observed (no oracle edit)

The frozen `v2.signed_body`/`v2.signed_envelope` **mutation** inputs were generated from an
unframed preparation body, while the accepted contract and every canonical signed vector use
the entire framed `native-preparation/v2` record. The harness reproduces the frozen mutated
inputs and lengths/SHA-256 exactly and the production consumers return the frozen refusal codes
(role, signature shape, trailing, body empty, body-only profile). Canonical production signing
still uses the full-framed record. The packet was not edited and no expected code was changed.

## Case evidence classification

`SHARED` means device-free production DATA/parser/matcher evidence added here. It is not L2–L6
native or owner acceptance.

| Case | Evidence added | Still NOT RUN |
| --- | --- | --- |
| 001 | Legacy target exact bytes/matcher and changed-field/grammar refusals | Actual Android adapter/matcher |
| 002 | Five legacy vectors, corrected full-framed signing, body-only refusal | Real signature verification |
| 003 | Legacy framing/domain/role/caps/grammar/trailing/truncation refusals | Native execution |
| 004 | V2 kind/factory/platform/role matrix and layer-exact cross-version codes | Native factories |
| 005–008 | Windows shared grammar/factory refusals | Installed Windows PFN/AUMID/service/token/trust |
| 009–010 | macOS shared grammar/factory refusals | Signed launcher, Apple anchor, DR, JVM negatives |
| 011–017 | iOS tag/grammar/factory/matcher and hard pending policy | Keychain marker/read/restore/migration/key proof/App Attest |
| 018 | Field grammar, boundaries, comparison domains, UTF-8/controls | Native field observation |
| 019 | Framing/trailing/truncation/version/caps | Native execution |
| 020 | Full-framed signing/envelope canonical bytes and shape | Cryptographic/native signature verification |
| 021–025 | Shared identity refusal/matching only | Windows/macOS/iOS lifecycle, launcher, active-app hosting |
| 026 | Parsing refusals and no authority from decoded DATA | Durable keys/history/effects preservation |
| 027 | Five-platform/factory coverage matrix | Native platform qualification |
| 028 | Caps, role tag, signature shape | Real signature verification |
| 029–033 | Shared refusal data only | Self-signed/anchor, launcher, impersonation, package trust, restore/migration |
| 034 | Literal AUMID/package-string boundaries and reserved names | Actual Windows APIs |
| 035 | Twelve cross-version consumer-layer outcomes | Native consumers |
| 036 | P1 status and hard `REFUSE_POLICY_PENDING` | Owner P1 answer |

## Actual device-free results

Commands used the POS Gradle wrapper with JDK 21, offline dependency resolution,
`--no-daemon --max-workers=2 -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m'
-Pkotlin.compiler.execution.strategy=in-process`, through normal VPS admission.

| Check | Result |
| --- | --- |
| `python3 validate.py` in the frozen design directory | PASS, counts above |
| `:core:security:jvmTest` | **385 tests, 0 failures, 0 errors, 0 skipped** |
| Focused `installedidentityv2` class | **13 test methods, 0 failures**; 42/8/308 vector assertions |
| `:adapters:app-gateway:jvmTest` | **1,187 tests, 0 failures, 0 errors, 0 skipped** |
| `:core:security:compileKotlinJvm` / `:core:security:compileTestKotlinJvm` | PASS |
| `:core:security:compileAndroidMain` | PASS |
| `:core:database:compileAndroidMain`, `:adapters:app-gateway:compileAndroidMain`, `:adapters:local-master-host:compileKotlin` | PASS |
| `:core:database:jvmTest` | 1,025 tests, **463 failures** from the accepted-main D8 guard `Legacy master opener cannot construct the owned history profile; original native startup required` in `ProtectedLocalSchema.kt`; stacks do not contain this diff. 562 passed. This is preserved as an unrelated pre-existing suite failure, not an E3-008 pass. |

Real P-256 crypto was exercised in the JVM test over the production signing-message bytes:
a generated EC key signs, the production signed envelope parses, the exact message verifies,
a tampered message fails and the frozen `0x5a` synthetic signature fails. This is JVM JCA test
wiring, **not** production signature verification, native key custody or signer trust.

## Manual device-free handoff

Prerequisites: JDK 21, a configured Android SDK for Android compilation, and the repository
Gradle wrapper. Dependencies are already resolvable from the normal build environment.

1. Static freeze check:

   ```sh
   cd qa/pos/designs/foundation-installed-application-identity-v3
   python3 validate.py
   ```

   Expected: `PASS`, `42` canonical vectors, `8` cap controls, `308` mutations, `36` cases,
   all `NOT_RUN`.

2. Shared contract harness (from `apps/pos`):

   ```sh
   ./gradlew :core:security:jvmTest \
     --tests 'com.ukkera.pos.security.independent.installedidentityv2.*' \
     --offline --no-daemon --max-workers=2 \
     -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m' \
     -Pkotlin.compiler.execution.strategy=in-process
   ```

   Expected: 13 tests, zero failures. A changed canonical length/hash, changed mutation code,
   an unexpected `ACCEPT_IDENTITY`, an iOS acceptance, or a factory/role acceptance is a
   failure signal. Preserve the failing XML from
   `core/security/build/test-results/jvmTest/` and report the exact case/vector ID.

3. Full relevant suite:

   ```sh
   ./gradlew :core:security:jvmTest --offline --no-daemon --max-workers=2 \
     -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m' \
     -Pkotlin.compiler.execution.strategy=in-process
   ```

   Expected: 385 tests, zero failures/skips.

4. Android common-path compilation:

   ```sh
   ./gradlew :core:security:compileAndroidMain :core:database:compileAndroidMain \
     :adapters:app-gateway:compileAndroidMain :adapters:local-master-host:compileKotlin \
     --offline --no-daemon --max-workers=2 \
     -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m' \
     -Pkotlin.compiler.execution.strategy=in-process
   ```

   Expected: `BUILD SUCCESSFUL`.

Native observation oracles (25: 19 iOS, 4 macOS, 2 Windows) remain **NOT_RUN** with their
existing card ownership: Windows E3-014, macOS E3-021, iOS E3-028, key custody E3-009/010.
Do not report a JVM/DATA pass as an installed identity, trust or device result.

## Limits

- P1 remains `PENDING_LEAD_OWNER_CONFIRMATION`; iOS identity-bearing acceptance is refused.
- No native Windows/macOS/iOS capture, Keychain/Secure Enclave, code-signing trust, installed
  packaging, service supervision or lifecycle execution was added or run.
- No production signature verification or signer trust is claimed; only JVM test crypto over
  the production signing message.
- iOS/Native (Kotlin/Native) compilation and iOS runtime execution were not run in this bounded
  card. The new production types are `commonMain`; JVM and Android common-path compilation
  passed.
- No Android V2 target, history migration, SDK identity reinterpretation, cloud/central
  dependency, business change or native platform composition is included.
- The `:core:database:jvmTest` suite is red on accepted main for the unrelated D8 guard; it
  must not be counted as an E3-008 regression or as a pass.
