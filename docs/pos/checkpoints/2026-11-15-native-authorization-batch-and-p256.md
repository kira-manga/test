# Bounded native authorization cost correction

15 November 2026. Increment for #49/#50/#59 after `19e11009` on
`implement/ukkera-pos-local`. Whole LAN development and owner acceptance remain
open.

Current protected authorization previously repeated complete original-native
preflight/postflight work around each of four independently encrypted rows. The
optional bounded storage capability now opens one to four exact rows in a single
owned native operation. Issuance still authenticates separately before its actor
and device select the remaining access-verification rows. Providers without this
capability keep their existing individual-operation path.

Each selected row retains its exact metadata, key, binding, format, AAD, nonce,
authentication tag, table limit, decode and fingerprint checks. Fresh checks of
the same original native owner bracket the entire batch; every row also checks
its storage-key state. Inputs and partial outputs remain owned until actual
settlement/discard, and no partial batch can escape. The normal-return
authorization reread is a separate fresh invocation. There is no authority,
native-proof or plaintext cache between callbacks.

Fresh P-256 verification now uses the already-pinned Bouncy Castle lightweight
implementation. The existing JCA parser still validates the exact uncompressed
public point and complete fixed P-256 domain. Each call constructs a fresh point
and verifier, hashes the exact message with SHA-256, and rejects noncanonical
64-byte signatures, invalid scalars and high-S values. Native signing, nonce
generation, private-key custody and fresh possession checks are unchanged. No
global provider registration, dependency, persisted/wire/schema version, command
identity or SDK/native/authorization deadline changes.

Implementation-authored source review checked per-row authentication, transaction
poisoning, independent finalization, cancellation/cleanup ownership, public-point
validation and signature compatibility. **This is not independent review.**
Existing tests do not cover every new batch failure schedule or every
cross-provider cryptographic vector. No frozen expectation or historical failure
was changed, and no implementation-derived test oracle was added.

The ordinary Gradle verification selection ran:

```text
:core:security:jvmTest
:core:database:jvmTest
  --tests '*RoomLocalSecurityStoreTest'
  --tests '*RoomLocalAccess*Test'
  --tests '*RoomCurrentLocalAuthorization*Test'
  --tests '*DesktopMasterInstallationV2EndToEndTest'
  --tests '*DesktopMasterReopenV2Test'
:adapters:local-rpc:jvmTest
:core:security:compileAndroidMain
:core:database:compileAndroidMain
:adapters:local-rpc:compileAndroidMain
```

Security: **544 passed, zero failures/errors, 24 skipped** in 68 suites
(568 reported methods). Ten Windows DPAPI, five Windows AES-GCM supporting and
nine macOS Keychain cases require their genuine platforms; their skips are not
passes. The selected database **140 methods in 10 suites** and RPC **208 methods
in 26 suites** passed with zero failures/errors/skips. All three Android
compilation tasks passed. These checks ran on the broader mixed LAN working tree;
this bounded commit alone does not reproduce that entire tested application.
No clean full-application regression, current package or installed-platform pass
is claimed.

The subsequent genuine three-process TCP supporting run completed both native
admissions, both sign-ins/CURRENT checks, four typed reads and four authorized
snapshots per Client, and both encrypted-journal UI sign-ins and coherent CASH
subscriptions. The Master committed shared drawer metadata and Client1 adopted
it automatically. **Client2's subscription then failed with `SESSION_ENDED`
before adoption.** No Client/Master confirmed-close marker or completed executor
was recorded. The run failed; this is not full convergence or a whole frozen
case pass. The retained read-only history has 28 events with verified intent and
chunk digests and no outstanding native write/capture frames.

Earlier request-deadline failures and the earlier whole-process watchdog failure
remain preserved. The latest result narrows the next investigation to Client
credential/session lifetime; it does not establish stable repeated convergence.
Fixed-stage diagnostics for that boundary remain a separate working-tree change.

Linux software-key/file support does not qualify Android, Windows or macOS native
custody or nonexportability. Complete LIVE setup, original source/actor/physical
bindings, full frozen LAN/retention cases, conflicts, reconnect/restart, current
native candidates and actual platform/owner testing remain required. #88 stays
open, #83 and unrelated features remain queued, and central work remains held.
