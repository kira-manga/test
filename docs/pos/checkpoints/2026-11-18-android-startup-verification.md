# Android installed process-startup verification — 18 November 2026

The existing delivered application APK from reviewed source **`46b89828`** installed
and passed the existing bounded process-startup checks on four fresh hosted emulator
configurations. Application bytes are unchanged:
`9e8dab59bcd9bd4fa7e5f10c44f0091e7a3989552d11c06b10c0f41e2b7854a4`.

These are **self-authored supporting checks, NOT independent**. Each case confirms
installation, MainActivity launch with `Status: ok`, a single positive original
process ID and the same ID after five seconds. There is no continuous-liveness,
rendered-UI, setup, native custody, login, LAN, financial or owner acceptance claim.
**Zero instrumentation methods were executed.** These four observations are not
added to the earlier 2,924 module-test count.

## Observed profiles

| Actual Android API | Profile | Actual ABI | Observed page size | Bounded startup |
|---|---|---|---|---|
| 24 | standard | x86_64 | NOT_QUERIED | PASS |
| 35 | standard | x86_64 | NOT_QUERIED | PASS |
| 37 | standard | x86_64 | NOT_QUERIED | PASS |
| 35 | 16k | x86_64 | 16384 | PASS |

Standard profiles do not query page size; `NOT_QUERIED` is not a 4-KiB assertion.
The separate 16k case checks the actual shell value equals 16,384; no substitute
image/profile or property override was used.

- [Standard API 24/35/37 run 44217579547](https://github.com/kira-manga/test/actions/runs/44217579547): all three jobs passed.
- [API 35 16-KiB run 44218849282](https://github.com/kira-manga/test/actions/runs/44218849282): the single job passed.

Downloaded native startup/provenance/signature records and complete manifests and
checksums were personally checked against the recorded inputs. Both APK hashes
match the pre-execution specification, with one retained certificate and v2/v3
signatures. SDK/ABI and, for 16k, page size agree with the requested profile.

## Existing infrastructure and source integrity

The existing `pos-android-native-io.yml` workflow and `startup` harness group were
reused unchanged. Auxiliary input revision is
`5f7417676188b96eca63c8f1ba39e30c20f2e8e8`; its actual POS/script files and required
frozen harness assets match the reviewed canonical source. The prior older APK
inputs remain preserved in history; they were not relabeled as current.

A matching standalone test APK was built using the original local signer, without
exporting/replacing its key. Its required v3 signing block was applied with the
existing signing tool; every test-code/resource ZIP entry remained byte-identical.
Test APK SHA-256:
`8de0cf8c3568d4a5121c7095f691e7fba8a20a2e8f74a3c4c4c4ec10436d7342`.
This standalone harness APK is not needed for ordinary owner installation.
No application source, permission, frozen assertion, native timeout or current
recovery contract changed. The existing main APK and Windows/Mac installers were
not rebuilt or replaced for this verification.

## What remains

Full Android setup, native key/storage custody, authentication, lifecycle, actual
Master/Client and financial workflows, physical-device/peripheral and owner
campaigns retain their separate tasks (#283/#284/#332/#63). Basic process startup
is not a full Android runtime or API24 key-policy qualification.

The [development-only scope decision](../planning/DEVELOPMENT-ONLY-COMPATIBILITY.md)
records #107's supported implementation completion and the non-applicability of
nonexistent old production payment-data recovery. Current original/pending recovery,
format compatibility and REL-08 remain required. The historical intermittent POS
post-partition NotConnected cause is still unproven. Neither this decision nor
these startup checks declare whole POS Development Complete or Owner Acceptance.
