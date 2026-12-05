# Windows test MSIX and packaged Master service identity — 12 November 2026

Sources `315c8ac0`, `3503e010`, `28947d43` and the certificate-artifact fix; packaged at auxiliary
snapshot of `implement/ukkera-pos-local` and executed on a hosted Windows x64 runner
([run 43266233706](https://github.com/kira-manga/test/actions/runs/43266233706)).

| Check | Actual result |
|---|---|
| MSIX `UkkeraPOS-Test-0.1.16.0.msix` build, sign, install | PASS (88,296,488 bytes, SHA-256 `5b888bc03273594b9de48846b018c7b502b8200b71631d5aadf2e035dced0227`) |
| OS package family name | `Ukkera.POS.Test_n9kkbga0qmnm6` (matches declared identity) |
| In-app native UI identity probe | `DATA`, AUMID `…!UkkeraPOS`, not AppContainer, exit 0 |
| Packaged service SID type | `UNRESTRICTED` |
| Service process-token packaged-service identity | `DATA`, not AppContainer; service Running |

Frozen desktop expectations (publisher ID, service SID, manifest/identity agreement): 10 JVM
methods passed. **Not independent:** the same author designed the cases and the implementation,
by explicit owner instruction. Test signing uses a locally trusted self-signed certificate
(public `apps/pos/apps/desktop/packaging/windows/UkkeraPOS-Test-Signing.cer`); the key is held only
in repository secrets.

Limits: identity observation only. No Master storage, keys, provisioner, database, IPC, LAN or
employee operation exists in the service yet; installation on an owner PC was not executed.
macOS awaits an Apple Developer ID certificate.

## In-app Windows Client target — 12 November 2026

Source `7ebd163b` on a hosted Windows x64 runner
([run 43273495930](https://github.com/kira-manga/test/actions/runs/43273495930)), installed
`UkkeraPOS-Test-0.1.17.0.msix` (SHA-256 `5421c098e374ab7b0bfc454155a961ce2f309f02c459792d6e31de5e98f3e5d8`):
the packaged app prepared a desktop Client pairing target in the isolated TRAINING_2 slot with a
synthetic scope (per-user non-exportable CNG P-256 key, write-once LocalState store, boot ledger,
NTFS file IDs), closed it and reopened it existing-only: `DATA phase=KEY_READY reopened=true`.
UI and packaged-service identity probes again returned DATA.

JVM: desktop pairing records (Android V1 bytes frozen), snapshot store/boot ledger, target slice
and additive desktop SDK identity variant — security 477 tests, 453 passed, 24 off-platform skips,
zero failures (`b4a58faf`). Not independent (same author). Remaining for the Client: SDK
acquisition, challenge response/possession, approved-Master import, credential journal, LAN RPC
client wiring and desktop setup UI; Master service storage/provisioner and IPC remain open.

## Unified pairing on Windows and Developer ID macOS signing — 12 November 2026

Source `279dd81d` ([run 43284938774](https://github.com/kira-manga/test/actions/runs/43284938774), all jobs passed):

- **Windows x64:** with the pairing ceremony now shared by Android and desktop
  (`DevicePairingTargetCore`), the packaged app again prepared and reopened its Client target:
  `DATA phase=KEY_READY reopened=true`; UI and packaged-service identity probes returned DATA.
- **macOS arm64 and x64:** the DMG app is signed with the owner's Developer ID certificate
  (hardened runtime); `codesign --verify --deep --strict` passed; the app's native identity probe
  passed the Apple-anchor + Team-ID trust check and observed designated-requirement digest
  `e159f28a07be4f6cd10269ccd44d7401dc96dc38ffe448d39d2fcd2380dd9641`. Gatekeeper assessment is
  still refused (`spctl` exit 3) because the package is not notarized; notarization needs separate
  Apple ID credentials. MAC-TRUST does not require notarization.

Not independent (same author). Android device re-qualification of the shared ceremony is pending
(owner physical testing).
