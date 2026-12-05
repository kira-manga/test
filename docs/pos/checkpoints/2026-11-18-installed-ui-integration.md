# Installed Client journals and desktop Master console — 18 November 2026

Scope is the three owner-selected integration gaps from the
[installed application audit](2026-11-18-installed-local-backend-audit.md).
Reviewed integration source is **`e450ac51708ac9a2684187867e82467109b733d4`** on
`implement/ukkera-pos-local`. Documentation may advance separately; exact package
sources/builds are recorded in [INSTALL-AND-TEST](../INSTALL-AND-TEST.md).

## Three changes

**Client journals:** installed Android and desktop setup now call the shared
`localPairedClientConnection` selector. Branch business obtains its actual
paired-root physical binding before publishing `LocalRemoteBusinessClientConnection`.
Existing native journal enrollment/reopen, interrupted-original recovery, counted
custody and cleanup stay with their real owners. Authentication-only and narrow
profiles retain their existing compositions.

**Desktop Master administration:** the Master console opens **Master employee
administration** using the service-owned gateway over authenticated local IPC.
Existing company/catalog publication, head signing, setup completion and employee,
device and session administration are accessible through the existing UI. The
service retains native sessions, credentials and actions. Display projections
cannot acquire signing authority. Every protected request checks the current
native employee session. A stale operation review cannot retire a valid session;
revoked, mismatched or disconnected sessions cannot continue. An older setup-only
service shows restart guidance instead of advertising employee capability.

**Windows console:** the named pipe permits data read/write, read-attributes and
synchronization only for Builtin Users carrying this exact OS package claim.
Read-attributes is required by actual CreateFile, whose observed requested
`0x00100003` becomes granted `0x00100083`. Instance creation, security mutation and
remote clients stay denied. Each verified role updates only its own process and
primary-token object DACL to permit the exact counterpart's identity queries:
process QUERY_LIMITED and token QUERY only. The UI's grant additionally requires
the fixed Master-service SID. Every original ACE/order/protection and owner/group/
SACL is preserved; token defaults and privileges are unchanged. Both directions
query the actual pipe PID's OS package family; its primary token is queryable only
for the required read-only identity observation. No executable-path,
caller identity, cached result, impersonation or failed-query fallback is accepted.
Employee/head authorization remains separate from OS console access.

## Verification and packages

- 64 focused gateway methods passed: real native/Room IPC login, catalog
  signing/activation, administration, stale-review refusal, current-session
  revocation and confirmed native close. These are self-authored supporting checks
  with Linux SOFTWARE OS custody, **not independent**.
- Five desktop methods passed locally; the Windows-only access check was skipped
  on Linux and executed successfully on Windows. Android LocalTesting/desktop
  compilation and Android lint passed. Windows-only follow-up compiles/checks pass.
- The unchanged genuine TCP supplier case passed using the same installed Client
  selector: Master and two Clients, UNKNOWN original recovery, native linked
  resolution, exact retries, foreign-original denial, one payout/cash 772.00 EGP,
  both Clients' automatic safe updates, and all three confirmed closes. This is
  one supplier-advance supporting route with Linux SOFTWARE custody.
- Fresh Android source `825aafa7` passed assembly/lint, retained v2/v3 signer,
  package/non-debuggability and 16-KiB ZIP/all eight 64-bit native ELF checks. New
  installed execution remains pending; older APK startup results are not relabeled.
- Both signed Mac jobs in [run 33](https://github.com/kira-manga/test/actions/runs/44241491667)
  passed architecture, strict signature/designated-requirement, native Client
  key/journal reopen, startup and actual per-user LaunchAgent/console handshake.
  Their exact source is `825aafa7`; later deltas are Windows-only. That run's
  overall failure belongs to its older Windows access probe, not these Mac jobs.
- [Windows run 39](https://github.com/kira-manga/test/actions/runs/44257616578) passed
  retained-signature installation, native package identity, Client key/journal
  reopen, automatic LocalService hosting and the production console handshake from
  an actual non-elevated, non-administrator MEDIUM-integrity primary process.
  Actual service-process control/memory rights and token assignment, duplication,
  impersonation and adjustment rights were refused. The source is `e450ac51`.

Downloaded package manifests, source markers, file hashes and retained signing
identities are checked. Windows uses the signed MSIX; its separate MSI is unsigned.
Mac builds are signed but not notarized. Workflows, packaging configuration and
signers were reused from the existing build repository; source ownership remains
in `ukkera/kmp-apps`.

Earlier Mac Bash-3 empty-array, Windows missing read-attributes, diagnostic-token
context and probe-only descriptor failures remain recorded. Native run 36 reached
process QUERY_LIMITED successfully, then its cross-account package-family API
returned Access denied. The prebuilt native diagnostic then verified the existing
package-family API with
read-only token access under a reduced token. A proposed token-family API was not
exported by the runner DLL and was removed; the final path keeps the original
strict process package-family check. Earlier failed probes are preserved.
No RPC authentication deadline or journal format was changed for these fixes.

## Owner testing and limits

Use the [installation and nine-pair guide](../INSTALL-AND-TEST.md). All nine
Android/macOS/Windows installed Master→Client combinations remain **pending owner
execution**, including rendered UI, complete financial routes, OS reboot, hardware
keys and peripheral behavior. Native package probes and Linux supporting cases do
not establish that acceptance. Signed identity continuity is verified; update with
retained data and unresolved original IDs still requires owner-device testing.

Desktop administration and paired Client till work are separate UI routes. Android
hosting uses a foreground service and needs app reopen/resume after device boot;
Mac hosting belongs to a logged-in user's LaunchAgent; Windows uses its automatic
LocalService. Each additional Client is pinned to its approved Master. Use separate
synthetic instances when rotating Masters: IP changes are not branch migration.
A full live-peer dashboard and migration were outside these fixes. No broader
product completion is claimed. Physical testing continues in its existing campaigns;
further product work is tracked separately from this installer delivery.
