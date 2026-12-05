# Android POS packaging contract cases, version 1

State: FROZEN before executor binding. These expectations come only from the supplied public packaging requirements. This document specifies fourteen behavioral cases; parameter rows are separate executions of the same case and must all be reported.

## Boundary and common fixtures

Bind the public convenience-packaging and explicit credential-initialization entry points to the existing mocked harness. Do not change production behavior or add verification machinery to satisfy a binding. Entry-point spelling, credential filenames, and final reusable artifact location are binding details; the requirements below are fixed.

Observe exit status, current-invocation output/report, relevant fixture files, and external-tool calls. External Gradle, credential generation, zipalign, apksigner, and aapt are mocks for these cases. A mock success is not evidence that real Android tools accepted an APK. No installation, device, runtime, or owner-acceptance step belongs to this suite.

For each execution, use an isolated synthetic fixture unless a case explicitly requires two consecutive runs. No project source or real signing credentials are fixture inputs.

The valid baseline is:

- Gradle succeeds and produces Android output metadata with `applicationId: "com.ukkera.pos.local.testing"`, `variantName: "localTesting"`, and one element with `filters: []` and `outputFile: "pos-local-testing.apk"`.
- That basename resolves beside the metadata to an existing APK file. All metadata not varied by a case stays valid.
- A complete, owner-private retained signing-credential directory exists. Its key and password have distinguishable synthetic contents.
- The zipalign mock succeeds and produces distinguishable aligned bytes. The signing mock succeeds using those bytes and the retained credentials. The apksigner verification mock succeeds for the resulting signed artifact.
- The aapt mock exits zero and reports exactly the package `com.ukkera.pos.local.testing`, without the Android debuggable marker.

For successful packaging, require exit zero, an existing final packaged APK, successful alignment before signing, successful apksigner signature verification of that signed artifact, and successful aapt checks of that artifact before reporting success. Do not prescribe the relative order of signature verification and package inspection. The current invocation may report only packaging completion; it must not claim launch, runtime testing, owner approval, or acceptance. An APK digest is permitted and is not required.

For rejection, require a nonzero packaging exit and no current-invocation packaged-success/acceptance record. An artifact or report left over from a previous run cannot be presented as success for the failed current invocation. Do not require an exact error text or propagation of a particular tool's exit code.

## C01 — Ordinary Gradle task and faithful optional flags

Run the valid baseline independently for all four request combinations:

| Requested flags | Required forwarded flags |
| --- | --- |
| Neither flag | Neither flag |
| `--offline` | `--offline` only |
| `--no-build-cache` | `--no-build-cache` only |
| Both | Both |

Each execution must invoke the ordinary project Gradle entry point with `:apps:android:assembleLocalTesting` exactly once. Each requested optional flag occurs once; an unrequested optional flag is absent. Neither optional flag may be silently substituted or forced by default. Do not constrain argument order or unrelated ordinary Gradle options. Each execution meets the common successful-packaging assertions, and signer input is the aligned output rather than the original unaligned bytes.

## C02 — Failed build cannot package a stale APK

Prepopulate a valid APK and metadata from a prior synthetic run, with complete credentials present. Make the current Gradle invocation exit 29.

Expected: packaging rejects the invocation and never calls apksigner signing. Existing build outputs cannot turn this failed build into success. Credentials are not generated or replaced.

## C03 — Metadata identity and validity

After a successful build, independently substitute each of these metadata defects:

| Variation | Fixed expectation |
| --- | --- |
| Application ID is `com.ukkera.pos` | Reject |
| Application ID is `com.ukkera.pos.local.testing.extra` | Reject |
| Application ID is absent | Reject |
| Variant is `release` | Reject |
| Variant is absent | Reject |
| Metadata is malformed JSON | Reject |

Where applicable, retain the correct target strings in an unrelated metadata field as a decoy. Matching must use the relevant identity fields, not a substring anywhere in the document. No variation may be accepted through fallback to a stale metadata/artifact pair.

## C04 — Exactly one unfiltered output

Independently replace the baseline output elements with: an empty array; two individually valid elements; two duplicate elements naming the same APK; or one APK with a nonempty ABI filter array.

Expected: reject every variation. The one-element, empty-filter baseline succeeds in C01. Do not pick the first output, collapse duplicate outputs, or accept an APK because a filter happens to match the host architecture.

## C05 — APK path is a basename with the `.apk` suffix

Independently replace `outputFile` with each value below; create a candidate file where the harness can do so, so rejection is not merely a side effect of a missing file:

| Value | Fixed expectation |
| --- | --- |
| `../pos-local-testing.apk` | Reject |
| `/tmp/pos-local-testing.apk` | Reject |
| `sub/pos-local-testing.apk` | Reject |
| `sub\\pos-local-testing.apk` | Reject |
| `pos-local-testing.apks` | Reject |
| `pos-local-testing.APK` | Reject |
| Empty string | Reject |
| Non-string value | Reject |

The valid basename in C01 is accepted. Metadata cannot direct packaging to a parent, absolute, or nested path, including a backslash-separated path.

## C06 — The selected APK must exist as a file

Keep the basename and metadata valid. Independently make its resolved path absent and make it a directory.

Expected: reject both. No successful package may refer to nonexistent input or a directory. This case imposes no additional symlink policy.

## C07 — Packaging cannot initialize missing credentials implicitly

Invoke ordinary packaging without an explicit initialization request, with the private signing directory absent. Build and metadata fixtures otherwise succeed.

Expected: nonzero packaging exit, no credential-generation call, no signing call, and no newly populated signing directory. The result identifies that explicit initialization is needed without disclosing a password or key.

## C08 — Explicit first initialization creates private durable credentials

Invoke the documented explicit initialization operation with the signing directory absent. The credential-generation mock succeeds and produces a complete synthetic key/password pair.

Expected: initialization succeeds and creates one complete durable pair. On a POSIX fixture, credentials deny group/other access and their containing private directory denies group/other access. No exact key format, filename, algorithm, or more restrictive permission mode is imposed. Secret contents are absent from public stdout/stderr, reports, distributable artifact metadata, and user-visible command logging. Initialization is attributable to the explicit request, not an implicit packaging retry.

## C09 — Existing or partial credentials are never regenerated

Exercise both explicit initialization and ordinary packaging as indicated:

| Existing fixture | Operation | Fixed expectation |
| --- | --- | --- |
| Empty signing directory | Explicit initialization | Reject; no generation or repair |
| Key present, password absent | Explicit initialization | Reject; no generation or repair |
| Password present, key absent | Explicit initialization | Reject; no generation or repair |
| Incomplete/empty credential files | Explicit initialization | Reject; no generation or repair |
| Key present, password absent | Ordinary packaging | Reject; no generation or signing |
| Password present, key absent | Ordinary packaging | Reject; no generation or signing |
| Complete valid retained pair | Explicit initialization | No generation, replacement, or claim that new credentials were generated |

In every row, original credential and marker-file bytes remain unchanged; existing directories are not deleted or replaced. A complete directory's explicit-init exit status is intentionally unconstrained because the public requirement permits either a safe no-op or a refusal, but never regeneration. Partial directories cannot be repaired by silently starting initialization over.

## C10 — Repeated packaging reuses credentials and ordinary outputs

With a complete retained pair, perform two successful packaging invocations in the same synthetic checkout. The Gradle mock reuses its ordinary output location and changes APK content between runs. Keep private credential contents fixed.

Expected: both runs meet the successful-packaging assertions; both use the same retained key/password; no credential generation or replacement occurs; the second result contains the second run's artifact rather than stale first-run bytes. Reusing normal output locations is accepted without demanding a clean tree, a new source snapshot, or fresh build-output location. Packaging must not request source copying, per-source hash sealing, or snapshot machinery. A final APK digest, if provided, reflects the current artifact. Public outputs and artifact metadata do not disclose credentials.

Observe the last assertions only through the existing harness boundary and fixture effects. Do not add a source-inspection mechanism or inspect real project files. Ordinary Gradle reading source for its build is not a prohibited packaging operation.

## C11 — Alignment failure stops signing

After a successful build and valid metadata, make zipalign exit 31.

Expected: reject, never invoke apksigner signing, and never report a packaged result. A stale aligned artifact cannot override the current alignment failure.

## C12 — Signing failure is a packaging failure

Make alignment succeed, then make apksigner signing exit 32. All later-tool fixtures are otherwise configured to look successful if called.

Expected: reject. No apparently healthy aapt output or prior signed APK can substitute for the failed current signing operation. No package success is recorded.

## C13 — Signature verification is mandatory and authoritative

Make alignment and signing succeed, then make apksigner verification of the signed artifact exit 33. aapt would report the correct non-debuggable package.

Expected: reject. The verification command must actually be invoked for the current signed artifact; signing exit zero alone cannot establish valid packaging. No success is recorded after verification fails.

## C14 — Final APK package identity and debuggability are authoritative

Make build, metadata, alignment, signing, and signature verification valid. Independently substitute these aapt results:

| aapt result | Fixed expectation |
| --- | --- |
| Exit zero, package `com.ukkera.pos` | Reject |
| Exit zero, package `com.ukkera.pos.local.testing.extra` | Reject |
| Exit zero, correct package plus the Android application-debuggable marker | Reject |
| Exit zero, no parseable package name | Reject |
| Exit 35, otherwise convincing correct-package output | Reject |

For wrong-package rows, include the expected package text in an unrelated label as a decoy. Metadata correctness cannot override the signed APK's actual package identity. A successful signature does not permit a debuggable APK. The valid non-debuggable baseline succeeds in C01.

## Binding and execution record

The executor must retain these expectations and version. Record the binding for each case, each parameter row actually executed, its actual observations, and outcome. If a required assertion cannot be observed with the existing boundary, report it as unbound instead of changing the expected result or claiming coverage. No execution or success is asserted by this design document.
