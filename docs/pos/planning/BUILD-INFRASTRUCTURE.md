# Existing installer infrastructure

Read-only infrastructure audit, 16 November 2026. All POS build/installer issues are tracked in `ukkera/kmp-apps`; the auxiliary repo is execution-only. No build was launched for the tracking restructure.

| Repository | Responsibility |
|---|---|
| [ukkera/kmp-apps](https://github.com/ukkera/kmp-apps) | POS application and packaging tool source (`apps/pos`); Queue is separate |
| [kira-manga/test](https://github.com/kira-manga/test) | Existing auxiliary Actions execution, native signing/configuration and package artifacts; no active project Issue backlog |

Keep these responsibilities distinct. Continue from working infrastructure; do not
create a second packaging pipeline or relocate workflows/application source merely
to resume delivery. Existing exported-source/revision guards must retain truthful
source provenance. No repository transfer or new execution is part of this audit.

## Existing workflows and baseline results

- [`pos-desktop-native.yml`](https://github.com/kira-manga/test/blob/main/.github/workflows/pos-desktop-native.yml): JDK21, Windows2025 x64, macOS26 ARM and Intel. Produces existing MSIX/MSI/DMG candidates and native diagnostic outputs.
- [`pos-owner-test-packages.yml`](https://github.com/kira-manga/test/blob/main/.github/workflows/pos-owner-test-packages.yml): Android retained-signature candidate/test artifacts and desktop package handoff with source-revision checks.
- Existing Apple compilation/iOS signing/native workflows, Android lifecycle/original-ACK/native-I/O workflows and Windows CNG/AES/identity workflows remain available in the same repository. Do not recreate them.

| Historical successful run | Inspected artifacts | Verification boundary |
|---|---|---|
| [43550402695](https://github.com/kira-manga/test/actions/runs/43550402695) | Windows `14096085602` | Historical package/signing/diagnostic baseline; not the latest LAN source |
| [43549037745](https://github.com/kira-manga/test/actions/runs/43549037745) | macOS ARM `14095078744`, Intel `14094988819`; Windows `14094639749` | Historical package baseline; installed Master/Client acceptance remains separate |
| [43326203062](https://github.com/kira-manga/test/actions/runs/43326203062) | Android `13993313657` | Existing Android package baseline; predates latest fixes |

These artifacts were present and not expired at audit time. Availability can change;
check before reuse. A workflow conclusion is not proof of every diagnostic assertion
or platform behavior. Fresh delivery candidates must identify their actual source.

## Signing and required checks

Windows already has a test-signing MSIX path and MSI packaging; verify signature,
package identity, real current-user/service composition and installed startup
independently. macOS imports the existing Developer ID/Apple Development certificate;
Team and designated-requirement configuration affect Master identity. Earlier
`NOT_CONFIGURED` Master diagnostics remain an unresolved qualification/configuration
boundary even when packaging succeeded. Keep signed-package diagnostics truthful.

Android uses the existing retained local-testing certificate and
`apps/pos/tools/package_local_android.py`. Do not silently replace a signing key.
Key locations and credentials are private local context, never issue attachments.

The auxiliary repository's existing signing secret **names** were inspected; values
were not read or published. Signing material, databases, raw logs and generated
binaries remain out of source commits. Current owner instructions prohibit new
Actions/builds during the pause. Packaging, native runtime and owner acceptance
have separate issues and completion criteria.
