# Refreshed test installers — 17 November 2026

> **Scope update — 18 November 2026:** the owner confirms development-only status,
> no production deployment and no historical production payment data. Recovery of
> nonexistent production V1/V2 records is not applicable; #107 closes for its
> implemented and verified supported ancestor scope. Existing formats, genuine
> development fixtures, current unresolved-operation recovery and REL-08 remain
> required. See [the compatibility scope decision](../planning/DEVELOPMENT-ONLY-COMPATIBILITY.md).
> The source-specific results and earlier blocker text below are preserved as history;
> they are not changed into new test passes. Packages/runtime bytes are unchanged.

Reviewed package source: **`46b89828ea133d9d5f7f802f2fa5546bbe3c31a6`**, branch `implement/ukkera-pos-local`.
The actual production implementation is unchanged since `70c87400`; later test
exception diagnostics and documentation do not change runtime authority.

The [final combined runtime checks](2026-11-17-combined-runtime-verification.md)
passed 2,924 selected methods with 15 existing opt-in skips and zero failures/errors,
plus all five genuine process scenarios. Separate current-production metadata,
foreign-Client native and FOOD recovery results retain their exact qualifications.

## Existing infrastructure and actual source

The existing auxiliary [native run 44199867134](https://github.com/kira-manga/test/actions/runs/44199867134) passed Windows 2025,
macOS 26 ARM64 and macOS 26 Intel jobs. Auxiliary build revision is
`4139be6c93e63a6081c6a31278917d20004f1fcb`. Before dispatch, actual tracked POS/script Git blobs and modes were
matched to the reviewed source; `source_revision` was not treated as a source-copy
mechanism. Existing workflows, packaging configurations and signers were unchanged.
No source was moved out of its development repository and no private signer was
exported or regenerated. The older delivery remains separate and preserved.

## Packages and observed validation

- Android: assembly/lint, retained single signer, v2/v3 signatures, isolated
  non-debuggable package, 16-KiB ZIP alignment and all eight ARM64/x86_64 ELF load
  alignments passed. No attached device/configured AVD/installed system image was
  available locally; installation/runtime was not executed.
- Windows: signed MSIX 0.1.29.0 installed on the native runner. Package identity,
  Client key/journal reopen and automatic LocalService Master-host probes passed.
  The embedded certificate matches the retained public certificate. The separate
  MSI remains unsigned; full installed POS/cross-device workflows were not run.
- Mac ARM64 and Intel: downloaded manifests/hashes, strict native signature and
  designated requirement, architecture/image, Client key/journal reopen and startup
  passed. Service identity is configured and the LaunchAgent is bundled. Full
  installed Master/POS workflows and notarization were not executed.

[Windows ZIP](https://github.com/kira-manga/test/actions/runs/44199867134/artifacts/14380918655) · [Apple Silicon ZIP](https://github.com/kira-manga/test/actions/runs/44199867134/artifacts/14381971204) · [Intel ZIP](https://github.com/kira-manga/test/actions/runs/44199867134/artifacts/14381907552).
Android was delivered directly to the owner. Hosted artifacts expire 1 December 2026;
exact delivery copies, manifests, public diagnostics and SHA256SUMS are preserved.
[Installation steps](../INSTALL-AND-TEST.md) retain public signer fingerprints and
update instructions. No private key, password, database or live data is distributed.

| Delivered file | SHA-256 |
|---|---|
| `android/ukkera-pos-testing.apk` | `9e8dab59bcd9bd4fa7e5f10c44f0091e7a3989552d11c06b10c0f41e2b7854a4` |
| `windows/UkkeraPOS-Test-0.1.29.0.msix` | `8c4dd18836884c698e1808ef78d02658bc66ff6125ad910fbf02a30dbfa01fe6` |
| `windows/UkkeraPOS-0.1.0.msi` | `672ac75cb1def3177671c24b6df603461f38750e752b6368fb7bb01d04f435e8` |
| `macos-arm64/UkkeraPOS-1.0.0.dmg` | `31a67cc57f26081face73701af0474087061da1af6a4d904d780d265e3fcea81` |
| `macos-x64/UkkeraPOS-1.0.0.dmg` | `d78e26573e6dc55d4023a2188b9d8d7a48c479932aa2b23efcf02a1fabbbedfd` |
| `UkkeraPOS-Test-Signing.cer` | `998f39e61839e620384736fab82fec773e827314580fb69bfaccf66446026f6c` |

## Readiness and remaining requirements

These are **synthetic installation/startup test candidates**, not a product release
or Owner Acceptance Complete. The entire requested POS scope is not marked complete.

[Legacy-history #107](https://github.com/ukkera/kmp-apps/issues/107) still requires the
authentic retired V1/V2 original reservation authority/native source format and a
complete historical fixture. Current V3 journals cannot safely substitute. The old
intermittent POS post-partition `NotConnected` cause remains unproven despite the
current recovery pass and corrected SDK experiment. Other financial/frozen,
installed-platform, iOS/peripheral and owner campaigns remain separately tracked.
No accepting history/security defaults or fabricated old backing were introduced.
