# Owner test packages — 12 November 2026

The requested manual workflow now provides macOS Apple Silicon and Intel DMGs,
a Windows x64 MSI and the retained-signer Android application/runtime-test pair.
**These packages support inspection, not complete POS operation or owner acceptance.**
The auxiliary repository remains **PUBLIC**, per owner instruction.

| Platform | Verified artifact | Expires (UTC) |
|---|---|---|
| Windows x64 | [Download ZIP](https://github.com/kira-manga/test/actions/runs/43179326171/artifacts/13925473115) | 2026-11-26 |
| macOS Intel | [Download ZIP](https://github.com/kira-manga/test/actions/runs/43177650760/artifacts/13925671503) | 2026-11-26 |
| macOS Apple Silicon | [Download ZIP](https://github.com/kira-manga/test/actions/runs/43177650760/artifacts/13925765614) | 2026-11-26 |
| Android application + separate runtime tests | [Download ZIP](https://github.com/kira-manga/test/actions/runs/43179698847/artifacts/13926298925) | 2026-11-26 |

Sign in to GitHub if artifact download requires it. Extract the downloaded ZIP.
Open the appropriate `UkkeraPOS-1.0.0.dmg` on macOS or run
`UkkeraPOS-0.1.0.msi` on Windows. Install `ukkera-pos-testing.apk` on Android;
the separate runtime-test APK is not needed for ordinary owner inspection.
No Android installation or instrumentation was performed by this campaign.

## What passed

Both macOS architectures and Windows passed native packaging, package extraction/
mount inspection and bounded packaged process startup. Android passed retained
input/source verification, a matching source build and fatal lint before publishing
the previously signed APK pair. No signing key was uploaded. Android is min24/
target37; the application is nondebuggable. Complete source inventory, single signer,
v2/v3 signatures, alignment, APK hashes/sizes and package identities were checked.
Every downloaded artifact was read back against its manifest, file
sizes and SHA256SUMS. [Exact artifact/source bindings and package hashes](artifacts.json).

The initial combined run is retained: Windows built and started but strict
publication rejected its native MSI log encoding; Android failed DEX merging
with `OutOfMemoryError`. Windows succeeded after BOM-aware log conversion to UTF-8;
Android succeeded after increasing the build heap. Neither retry changed application
source, retained signing, APK bytes or the public publication checks.

## Exact source and readiness limits

The application tree is `a00d8303`; manifest source `c14284d0` has the identical
`apps/pos` tree. Auxiliary snapshot revisions are recorded per artifact. The later
employee-creation original lookup is **not included** in these packages.

Desktop installers are unsigned and macOS is unnotarized. Default desktop
launchers remain unconfigured for trusted native setup/Master/Client services.
Desktop startup therefore does not establish branch setup, employee login, checkout
or pairing. Android has native setup/service integration, but creation remains
unavailable and incomplete workflows still refuse. Existing data must not be
replaced or reset to work around a refusal. Use synthetic data; no real payments.
These results do not qualify native custody, financial recovery, full installed
workflows, iOS, peripherals or owner acceptance. Epic and platform scope remain open.

## Reusing the workflow

[Manual owner package workflow](../../../../.github/workflows/pos-owner-test-packages.yml)
accepts `platforms=all`, `android` or `desktop`. Android requires the retained signed
pair, pair metadata and complete matching application source inventory staged in
the auxiliary snapshot. [Packaging runbook](../../../../docs/pos/NATIVE-PACKAGING-HANDOFF.md)
records the dispatch and publication boundary. Signing material stays local.
