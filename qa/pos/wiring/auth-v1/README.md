# auth-v1 executor wiring — not application acceptance

LOCAL ONLY. Original plan: `/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`.
Central/backend implementation and verification remain HELD. Do not run the historical
full verifier, mixed harness/preservation checks, Node/Go/backend jobs, or remote writes.

## Ownership and state

- Independent designer: `/root/qa_auth` (requirements-only design frozen by `/root`).
- Auth/security store and service implementer: `/root/independent_review`.
- Endpoint/kernel/grouped-opener implementer: `/root`.
- Executor and synthetic harness plumbing: `/root/backend`, not an auth implementer.
- **The lead completed a stable compile before the namespace-preflight correction below;
  no application/POS execution has occurred.** The first isolated launch refused before
  Java. That previous compiled packet is not valid for the changed executor source; a new
  stable preparation is required. Runtime evidence belongs in new
  `executions/auth-v1/<unique-run>/` packets. This document is not a run result.
- Source inspection was for wiring only: production security/authentication APIs,
  Room service/store/schema callbacks, the generated **main** Room schema delegate,
  the public read contract, and previously owned verification-tooling primitives.
  Before the first prep, existing test cases/expected results were not inspected or copied.
  The later narrowly authorized legacy-helper compatibility read is disclosed below,
  including an adjacent assertion helper inadvertently exposed by a bounded line window.
  No historical expectation is used as an independent acceptance oracle. Compiler inputs
  are byte-archived for source identity, not adopted as acceptance expectations.

### First preparation failure and bounded executor-read exception

The lead ran compilation only in
`executions/auth-v1/20261024T113407.391675Z-compile-5936376b7640498b93d6af64f711fdbc/`.
It remains preserved as `SOURCE_CHANGED_NOT_ACCEPTED` with a nonzero compiler exit:
genuine generated v6 schema input was added, and old exhaustive key-dispatch helpers plus
the separately owned commerce helper needed compile-only adaptation. All **301 assertions
and 73 cases remained NOT_RUN**. No application/JUnit case executed. Schema inputs remain
fingerprinted; this packet is neither repaired nor retroactively accepted.

After that packet finalized, `/root` authorized this executor to read and mechanically
adapt only these old regression-helper dispatches (line ranges are pre-edit):

- `core/database/src/commonTest/kotlin/com/ukkera/pos/database/ProtectedLocalSecurityCodecTest.kt:739–745`
  — `rekey` dispatch only. An earlier guessed `jvmTest` path did not exist.
- `core/database/src/jvmTest/kotlin/com/ukkera/pos/database/LocalSecurityStoreFixture.kt:274–297`
  — requested window reached the then-current EOF after `location` and adjacent close/structure only.
- `core/database/src/jvmTest/kotlin/com/ukkera/pos/database/RoomLocalSecurityStoreTest.kt:565–587`
  — `encoded` dispatch; this window **also exposed adjacent historical history and
  `assertLocalUnavailable` helper assertions**. That accidental exposure was reported to
  the lead; it is not concealed as a source-blind executor read, copied into auth assertions,
  or used to infer any frozen expected result.

Each dispatch now explicitly rejects newly added key kinds as unsupported in that legacy
fixture; no existing branch, test action or assertion is changed. This is compiler upkeep,
not new coverage. No legacy test was run by this executor. The independent designer's
original source isolation and all frozen files remain unchanged. Commerce compiler upkeep
is separately owned by `/root/qa_auth`, not edited by this executor.

### Later compile and environment-only namespace correction

The lead's stable compilation packet is
`executions/auth-v1/20261024T114927.606749Z-compile-dc4b6540284746e59ba87c8ef9e5b926/`:
`COMPILED_NOT_EXECUTED`, unchanged source identity
`4e595cbc69e2aecf00a7ec6bbc3bf453df383de960923fbc82d4158ea7ac0390`.
The subsequent packet
`executions/auth-v1/20261024T115206.202844Z-execute-da4fd483bb3249018b54a4fd960a86a3/`
refused **before Java** because this kernel automatically provides `sit0` alongside `lo`
in a genuinely new namespace. It is preserved as `ERROR_NOT_ACCEPTED`; all 301 assertions
and 73 cases remained NOT_RUN. No unrestricted retry occurred.

The lead then authorized only executor isolation preflight/docs correction and environment
capability inspection, not application execution or new POS cases. A read-only netlink
inspection is preserved at
`executions/auth-v1/20261024T115707.491951Z-environment-inspection-1abd9132f2d64166aa4e4935b7418f54/`.
Its new namespace contained loopback and exactly this inert default interface: name `sit0`,
hardware type `ARPHRD_SIT` (776), kind `sit`, flags exactly `IFF_NOARP` (0x80; neither UP nor
RUNNING), operational state DOWN (2), hardware address `00000000`, tunnel link 0, local and
remote endpoints `0.0.0.0`, and no addresses in the complete kernel address dump. IPv4 routes
were empty; IPv6 routes named only loopback. This inspection performed **no external numeric
connect, Java, build or POS test**. Its facts are capability diagnostics, never borrowed as
the proof for a later invocation.

The corrected per-invocation proof permits only loopback, optionally accompanied by that
**exact** DOWN/unaddressed/default `sit0` shape. It reads bounded kernel rtnetlink dumps rather
than relying on a potentially differently mounted sysfs view, verifies loopback hardware
identity, rejects unknown interfaces/addresses/non-loopback routes, and repeats observations
after the required failed numeric IPv4 and IPv6 connections. Interface/address state and
namespace must remain unchanged. No arbitrary tunnel, UP/RUNNING interface, tunnel endpoint,
underlying link, or fallback to the parent namespace is permitted. No interface is modified.
The compile/parser lifecycle helper, production code, frozen inputs and POS assertions are
unchanged by this correction. The old failed/successful packets remain immutable.

Two subsequent **environment-only** probes were preserved as `ERROR_NOT_ACCEPTED`:
`20261024T120311.639403Z-network-probe-21579fbc0a834158aac1c19d3bbfe1ec` and
`20261024T120704.316324Z-network-probe-1e991afad01f4d72b4338a9290b97887` under the same
auth execution root. Both passed the strict interface/route gate but rejected the existing
numeric-refusal allowlist; the latter recorded IPv4 `ENETUNREACH` (101) and IPv6
`EADDRNOTAVAIL` (99). The previous broad exception handler could not establish whether an
errno came from socket setup or an actual connect, so it was **narrowed**, not treated as
proof. Safe stage/family/target/errno diagnostics now survive refusal in the isolated log.

The lead explicitly approved only this additional qualification: IPv6 `EADDRNOTAVAIL` may
count as a **missing local source-address refusal** only when it is an actual
`connect_ex` **return**, every observed link is administratively DOWN/not RUNNING with
operational state DOWN, the complete address dump is empty, and the same state holds after
the attempt. It is not accepted for IPv4 or any socket/setup/timeout/connect exception.
Other unexpected errnos remain fatal. Numeric destinations are fixed documentation
addresses `198.51.100.1:9` and `[2001:db8::1]:9`, attempted only after the fresh namespace and
no-egress facts have been checked. There is no DNS or unrestricted fallback.

The corrected actual preflight completed in
`executions/auth-v1/20261024T120901.767154Z-network-probe-b578e75fe4b340e69d8e1d4e71968c7e/`
as **NETWORK_PROBE_ONLY_NOT_APPLICATION_VERIFICATION**, with unchanged independent inputs,
actual returned IPv4 `ENETUNREACH` / IPv6 `EADDRNOTAVAIL`, and identical before/after
interface/address facts. Its proof SHA256 is
`17882626303725e390c745dee40710e13bb9ee47dadaf1c5c03501aa2b77a5f6`.
No Java invocation file exists; all **301 assertions and 73 cases remain NOT_RUN**.
This is not a POS result or permission to reuse that namespace proof for another run.

Frozen `cases.json` SHA256:
`e6fa22b836f7fd2c2face14d83544edd8554007faee6214c0ec36492a3c96100`.
Frozen manifest SHA256:
`697f7732ac1b6f24bf7b854b9f605d3cf2b2c48c32b50db2285219fbe5f52018`.
The original DRAFT marker is preserved; the lead's freeze manifest overlays it.
The executor verifies every frozen file against that manifest. It never rewrites them.

## Narrow coverage

`wiring.json` preserves all **73 case IDs and 301 assertions**, including unchanged
expected text, dependency IDs, environment obligations and variants. It registers
**13 partial host slices across 7 assertions in 3 cases**:

- I001 A01/A02: paired-without-bearer auth/admin denial; unadmitted valid password/access.
- I012 A01/A02/A03: actual logout/admin revocation, old access/refresh denial,
  duplicate logical effect, ordinary A's attempted B revocation, fresh committed reads.
- I015 A01/A02: wrong-branch synthetic peer and malformed/tampered real access.

No full assertion/case/scenario PASS is possible in this executor. A successful slice
is `PASS_SLICE`; its full assertion/case remains `PARTIAL`. Missing slices are `NOT_RUN`;
failures and malformed/aborted evidence remain visible. A green process exit means only
the named preparation/probe/partial-slice action completed, never application acceptance.
Results from an invalid source/freeze/runtime run are diagnostic, not accepted evidence.

Actual `openLocalMasterService` / `LocalMasterEndpoint`, `LocalMasterSecurity`, Room
authentication/credential administration, protected codecs/store, bundled SQLite and
`JvmLocalPasswordHasher` are used. No fake auth/repository/principal/session/admission
guard and **no seeded bearer session** are present. Same-peer real-login/current controls
are required around negative probes. Busy, unavailable or an unrelated authentication
denial cannot masquerade as an admission/revocation refusal.

Only an inert, non-writable `branch_authority` row is directly seeded, through a real
Room transaction, as the lead's explicitly approved synthetic initial trust. No security,
credential, policy, session, stock or money row is seeded. Admission and account/policy
provisioning then use the real endpoint under a run-local request/action/target allowlist;
that **synthetic** initial ceremony closes before actual sign-in. Initial branch onboarding
is not covered by this seed.

Synthetic ports: ephemeral in-memory JCA AES-GCM/HMAC keys, authenticated-peer descriptors,
fixed monotonic observation and initial provisioning ceremony. None qualify OS secure
storage, physical pairing, clocks or a production delegated provisioning authority.
The production hasher runs its real configured work factor; this is not KDF calibration.
No passwords, bearer tokens, salts/verifiers or private key bytes are emitted or retained.
After safe close/readback the harness destroys its run-local secrets; encrypted fixture
files and nonsecret snapshots remain local in the packet for diagnostic preservation.

Frozen F-TIME access/work durations are supplied only for non-boundary setup. Throttle
defaults are disclosed as wiring parameters; their relation to the frozen failure/lock
semantics is **not resolved or tested**. No timing/KDF/policy dependency is cleared.
A/B have only the frozen own-order/own-drawer read grants needed as ordinary non-admin
controls; other role/trade grants are not exercised. M has named B1 local account admin.

The business kernel remains `UnqualifiedMasterRuntime`, non-writable and has no business
handlers. **No universal denial from an empty registry is used as business/read acceptance.**
F-TRADE, protected business queries, payment/stock/history invariants, UI locking, intent
persistence, service/KDS/training vectors, real same-device OS protection and P2pKit RPC,
all other case variants and physical ordered platform pairs remain NOT RUN.

Fresh connection inspection uses the real protected codec/store on a new Room connection,
including after the grouped service actually returns `CLOSED`. This proves only that narrow
committed-state observation, **not process restart, power loss or old encrypted-channel
behavior**. No old issuer context is recreated. Uncertain service close causes immediate
child process retirement (exit 75), with parent-owned bounded reaping and no replacement pool.

## Coordinated commands (lead reserves the only heavy slot)

From `/root/projects/ukkera/ukkera-pos`:

```sh
# Optional inert plan (no fingerprint/build/application):
python3 tools/execute_independent_auth_v1.py --show-plan

# Optional cheap OS probe, in its own preserved packet; no JVM/build/tests:
python3 tools/execute_independent_auth_v1.py --probe-network --timeout-seconds 30

# Compile-only. NO jvmTest execution and NO application main execution:
python3 tools/execute_independent_auth_v1.py --compile --timeout-seconds 1200

# Only after COMPILED_NOT_EXECUTED with unchanged sources, use its printed ABSOLUTE path:
python3 tools/execute_independent_auth_v1.py --execute /absolute/path/to/compiled-packet --timeout-seconds 300
```

Preparation invokes the fixed offline, no-daemon, one-worker Gradle task
`:core:database:prepareIndependentAuthV1 --rerun` with **both**
`tools/local_only_guard.gradle` and `tools/independent_auth_v1.gradle`.
The inert task depends on `jvmTestClasses` and classpath **producer** dependencies, never
the `jvmTest` task. Its graph rejects all Test, JavaExec and Exec tasks. No existing guard
was weakened and no generic task/command/init bypass was added. Test discovery cannot find
an auth case here: the main and helpers contain no test annotations.

The observation reader preserves `SKIPPED` as non-execution, with only three explicit
typed lifecycle exceptions: `checkKotlinGradlePluginConfigurationErrors` (actual Kotlin
diagnostics task type; sole same-project `kmpPartiallyResolvedDependenciesChecker` dependency),
and `processJvmMainResources` / `processJvmTestResources` (actual `ProcessResources` type;
sole same-project canonical `jvmProcessResources` / `jvmTestProcessResources` dependency
of the same type). The canonical dependency must have its own `EXECUTED`, `UP-TO-DATE`,
`FROM-CACHE` or `NO-SOURCE` outcome; none is relabeled as work it did not perform.
Skips must have `didWork=false` and the exact `SKIPPED` message in fresh bound
telemetry for a registered project. They are labeled **NOT_EXECUTED**, never a passed
diagnostic/resource task, test or case. Compiler, KSP, jar, target and unknown skips remain
rejected; the runtime-descriptor target must actually execute. This narrow classifier is
not a change to the local guard or a general skip allowance.

The standalone profile reuses only the existing local-only source/filesystem and owned
process-group/signal primitives. It does not call the regression verifier or its `run_phase`
and does not disguise acceptance execution as the regression profile. The local compile-only
registry now includes app-gateway; all existing regression floors remain unchanged.

Compilation byte-archives the actual JVM runtime classpath (including test/main classes and
dependency jars), descriptor, source/config inputs, frozen inputs and wiring. Execution
requires the same source/freeze/wiring and intact sealed preparation packet, then launches
the archived main directly, not Gradle. Sources and independent inputs are checked before
and after. Generated new schema files can invalidate an initial compile packet; preserve it
and prepare a new stable cut rather than ignoring the change. Fingerprint method exclusions
are inherited from the explicit local-only profile, including held backend inputs before
descent. JVM launcher/release/modules are hashed, but other native/OS/toolchain/environment
bytes are not comprehensively captured; this is not hermetic-build qualification.

Execution and every optional network probe require a **new Linux network namespace**.
The child verifies a distinct namespace, only loopback plus the exact optional inert default
`sit0` described above, no non-loopback routes, and actual failed numeric external IPv4/IPv6
connects before starting Java. It records exact interface/address/route facts before and after
those denials. No DNS/WAN/central/public discovery
is attempted outside that namespace and there is no unrestricted fallback. The proof is
per invocation, not borrowed from another executor's capability probe. This is not a real
LAN/P2pKit test or a hostile-root/AF_UNIX/process sandbox. Compile `--offline` is separately
labeled dependency resolution behavior, not a network sandbox.

Packets contain start/finalization/terminal records, logs, complete assertion results,
redacted sequential observations, manifests and source/runtime identities. The runner
creates unique paths, preserves nonzero/timeout/signal failures, and never overwrites a
prior packet. Files become read-only at seal; this is not a tamper-proof hostile-root seal.
The shared local-verifier lock supplements, but does not replace, lead slot coordination.

## Fresh schema observation — review input only

Before the auth fixtures, the main creates a genuinely fresh production Room database.
It invokes the actual KSP-generated table/index/FK validator using test-only reflection of
the protected generated delegate, and the actual named production trigger `onOpen` callbacks.
The full installed production open chain must also return normally. Extra production
callbacks added later are not falsely claimed as members of the explicit named observation.

`fresh-main-schema.canonical.bin` records **all** `main.sqlite_master` objects ordered by
binary type/name, including autoindexes/null SQL/Room metadata. Algorithm:
ASCII `ukkera.sqlite-main-schema/v1` + NUL; then, for each of four cells in each row,
SQLite type byte + 4-byte big-endian length + exact bytes (TEXT/BLOB use raw blob projection;
integer/float use 8-byte big-endian value/raw bits; NULL has zero bytes). The readable JSON
contains the actual schema version, Room identity, DDL, writer PRAGMAs and SHA256.

This is **not** an accepted backup pin, migration test or compatibility approval. A v6 source
produces v6 observations, not a fabricated v5 result. No archive-derived hash is auto-approved.
Independent backup/profile review remains required, with every prior packet preserved.
