# Auth-v1 executor wiring v3 — HOLD, not executed

2026-10-24. LOCAL ONLY; central/backend implementation and verification remain HELD.
Original plan: `/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`.

This is **wiring/source metadata, not application evidence**. No compiler, Gradle task,
environment probe, JVM/application, JUnit/regression, backend job or new execution packet
was run while authoring this expansion. The lead owns the build/execution slot and must
capture a fresh stable combined source cut. No readiness, acceptance or full-case pass is
claimed. Only the lead reports notifications.

## Versions and ownership

- Frozen independent designer: `/root/qa_auth`; executor: `/root/backend`.
- Authentication/security implementer: `/root/independent_review`; endpoint/kernel/grouped
  opener implementer and combined source-freeze owner: `/root`.
- Executor is not the authentication implementation or independent expectation author.
- Original `wiring.json` and `README.md` are untouched. Prior packets, failures, D055 and
  frozen inputs are untouched. The older helper-read exception and accidental adjacent
  historical assertion-helper exposure remain disclosed in the original README; those
  helper/test reads were **not repeated or extended** during this expansion.
- `wiring-v2.json` was authored, never compiled/executed, with 36 partial slices. It is
  retained unchanged. The lead then separately released frozen I003 wiring after the real
  public `revokeDevice` operation existed; `wiring-v3.json` appends those three slices.
- Active fixed profile: `independent-auth-v1-host-slices-3`; active fixed file:
  `wiring-v3.json`. Kotlin checks that exact request filename and wiring identity. There is
  no arbitrary path/profile override. An old v1 compiled packet is not a v3 preparation.

Frozen cases SHA256:
`e6fa22b836f7fd2c2face14d83544edd8554007faee6214c0ec36492a3c96100`.
Frozen manifest SHA256:
`697f7732ac1b6f24bf7b854b9f605d3cf2b2c48c32b50db2285219fbe5f52018`.
Original wiring SHA256:
`be3cf867a5a67ab120c558c4fc34481808a253e07901d49aa2bc9776018fa252`.
Original README SHA256:
`46aaa0ac4abef35135a21e776ee4b2075fdfcb5f23802ad84c72673d5caebf04`.
Unexecuted wiring v2 SHA256:
`0dfd8e1838a12d805456f9fff83f609de707c2461321bb4b16c4454b9bf8fae7`.
Active wiring v3 SHA256:
`9c6508917316935a42882019396c24a005434abd7b7f711e5ce4a624815236be`.

Every frozen expected string, all **73 cases / 301 assertions**, original dependencies,
environments and variants are retained. The evaluator is unchanged: **zero full assertion
or case passes are possible**; variants remain NOT_RUN. A successful host slice yields only
PARTIAL on its full assertion/case. A failure/error aborts further visits, which stay NOT_RUN.

## Declared coverage, not observed results

There are **39 declared partial slices**, mapped to **28 assertions in 11 cases**.
The original 13 slice definitions/mappings remain verbatim as the first 13 entries.
The 26 additions are:

| Frozen case / assertions | Added slice IDs |
|---|---|
| I005 A01/A02; I008 A01 | `sign_in_current_identity`, `sign_in_durable_issuance` |
| I008 A03/A04 | `concurrent_default_sign_in`, `sign_in_reply_discard_relogin` |
| I009 A01/A03 | `default_move_requires_confirmation`, `confirmed_device_move`, `concurrent_confirmed_device_moves`, `explicit_two_session_cap` |
| I011 A01–A04 | `refresh_wrong_device`, `refresh_rotation_committed_lineage`, `refresh_replay_no_scope_or_lifetime_gain`, `concurrent_refresh_single_lineage`, `refresh_reply_discard_relogin` |
| I012 A02 | `logout_reply_discard_duplicate` |
| I013 A01–A03 | `unauthorized_credential_reset`, `authorized_reset_old_and_new_credentials`, `stale_reset_does_not_change_target`, `reset_durable_fresh_connection`, `concurrent_reset_same_revision` |
| I004 A03; I013 A01 | `unactivated_profile_cannot_authenticate`, `authorized_unactivated_credential_establishment` |
| I014 A01/A02; I005 A03 | `authorized_disable_auth_paths`, `disable_durable_fresh_connection` |
| I003 A01–A03; I005 A03 | `authorized_device_revoke_auth_paths`, `revoked_device_other_admitted_sign_in`, `device_revoke_durable_fresh_connection` |

Exact per-slice assertion IDs, procedure boundaries and remaining obligations are in the
versioned JSON. The table does not mean every listed slice covers every assertion in its row.

## Fixture and real-path boundary

The existing actual `openLocalMasterService`, endpoint, auth/admin service, Room/protected
store, JCA storage provider and `JvmLocalPasswordHasher` are used. Initial accounts and
device admission still use actual public provisioning operations under an explicitly
synthetic initial ceremony, which closes **before any sign-in or operation under test**.
Only the previously approved inert non-writable `BranchRow` is directly seeded. No bearer,
session, credential, policy, money or stock row is directly inserted by the executor.

All actor/scope/device identities come from the frozen fixture handles. Additional initial
variants are deliberately bounded:

1. A is provisioned but not logged in for sign-in/lost-return/default-race observations;
   B and M retain actual initial login/current controls.
2. I009's explicitly company-permitted two-session variant is initial synthetic policy,
   not a manager activation action. Third login is tried via a third already-admitted device.
3. Frozen `U_UNACTIVATED_B1` initially has a null credential and no session. Its login comes
   from I004 `new_login`. Credential establishment then uses **actual M resetCredential**,
   followed by actual U password login/current; there is no reopened ceremony.
4. Only the device-revocation fixture additionally gives M the frozen initial
   `DEVICE_ADMINISTRATION/ADMINISTER` prerequisite, target-bound to CLIENT_1_B1. Actual
   `revokeDevice` receives M's real bearer, a durably journaled request ID and the fresh
   admission revision. The synthetic peer lifetime remains live, so peer closure cannot be
   the cause of denial. A subsequently logs in on the independently admitted CLIENT_2.

Generated secret arrays and every returned token are owned and destroyed in-process;
concurrent ownership registration is synchronized. Return-discard slices remove/destroy
those token objects before subsequent inspection/re-login. No secret or hash is written
to evidence. Fresh snapshots emit IDs, revisions, statuses and expiry/lineage metadata;
hash objects remain memory-only for equality checks. This is **not** a comprehensive
production plaintext-sink audit, protected client storage or OS key qualification.

`AuthV1SyntheticPorts.kt` and its APIs remain unchanged; commerce restart support is separate
and grants no restart permission to this auth executor. No secret capsule/memfd or new
process-launch behavior was added here.

## Limits that must not be collapsed into a pass

- **After-return is not before-ack proof.** A fresh protected read can serialize behind a
  writer. Complete records observed after the endpoint returns are a narrow consistency
  observation, not independent proof of the exact acknowledgment cut or crash atomicity.
- **Return discard is not network loss.** The executor destroys the real returned tokens or
  ignores the returned logout result after the endpoint has completed. This does not exercise
  RPC delivery, cancellation, saved client revocation intent, user recovery instructions,
  a physical partition or a process restart.
- **Fresh close/read is not restart.** The grouped service must actually report CLOSED before
  fresh inspection. It is not reopened, and no old issuer context is recreated. Uncertain
  retirement still halts/reaps the disposable process rather than opening a replacement pool.
- **Concurrency is bounded submission overlap.** Two calls are released together to the real
  endpoint/workers/Room. There are no manufactured internal transaction interleavings or
  fault cuts. Positive real success plus surviving protected/current identities prevents
  all-denied session-cap observations from appearing successful.
- **Refresh replay policy is unresolved.** No immediate old-access/refresh denial is invented.
  The narrow checks concern one lineage and no actor/scope/original-work-deadline expansion.
  If replay invalidates its lineage, zero final survivors are allowed after an actual
  authenticated rotation. Replay-window timing, all old-token behavior and lifetime-boundary
  semantics remain blocked by D-AUTH-TIMING / D-AUTH-REFRESH-REPLAY.
- **Reset contract/proofs are incomplete.** Actual M bearer + target revision is exercised,
  not the full controlled activation-proof matrix. Two simultaneous reset completions cover
  only part of I013 V-RACE: concurrent old-password login is not included, so the full variant
  remains NOT_RUN. The explicit frozen revoke-all fixture does not resolve
  D-AUTH-CREDENTIAL-LIFECYCLE or qualify every production reset policy.
- **No business or installed-client substitute.** The kernel is still empty/unqualified,
  and its denials are never tested as business acceptance. F-TRADE cash/stock/history/pending
  obligations, registered business queries/streams/commands, F-LIMITS monetary ceilings,
  UI locking/confirmation/one-human-per-UI and real transport/platform matrices remain absent.
  Multiple endpoint sessions sharing a synthetic physical-device descriptor do not represent
  multiple interactive users in an installed client UI.
- **Actual device operation is narrower than I003.** Real persisted revocation and actual auth
  refusal/control paths are wired. Encrypted old/reconnected channels, pairing/readmission,
  financial/response-completion races and restart remain absent. No broader hardware or
  delivery-lifecycle claim follows from a live synthetic peer.
- **Policy/reactivation remain blocked.** No M-facing trusted policy 10→11 activation,
  authenticated stale-profile delivery or proper newer account reactivation was substituted
  with a temporary synthetic authority. Initial policy is not that action under test.

Frozen F-TIME access/work durations remain **non-boundary configuration only**, under a
fixed synthetic monotonic observation. Actual throttle defaults are disclosed as wiring
parameters; the frozen lock policy is neither mapped nor tested. Real grants/current policy
are inspected, but successful host observations cannot clear unresolved D-AUTH dependencies.

## Wrapper preservation and lead-only commands

Only wrapper metadata changed: fixed profile, versioned filename, slice registry, the
`active_wiring_file` input record and request filename/hash binding. The lifecycle classifier,
offline single-worker compile task, network proof, allowed error stages/errnos, reaping,
archives/source checks, packet sealing and all-301 zero-full-pass evaluator are unchanged.
The metadata inspection record reconstructs the original runner bytes outside those edits
and compares the complete hash to the known v1 runner.

The strict per-invocation namespace requirements from the original README still apply,
including the exact optional DOWN/default/unaddressed `sit0`, no non-loopback routes,
actual fixed numeric `connect_ex` returns and identical before/after interface/address
state. No unrestricted fallback, old proof reuse, or broad errno/exception acceptance exists.
The source/metadata inspection here did **not** call that probe.

After the lead reserves a stable-source slot, from `/root/projects/ukkera/ukkera-pos`:

```sh
# NEW v3 compile-only packet; no JUnit or application execution:
python3 tools/execute_independent_auth_v1.py --compile --timeout-seconds 1200

# Only after a stable COMPILED_NOT_EXECUTED v3 packet; use its actual absolute path:
python3 tools/execute_independent_auth_v1.py --execute /absolute/path/to/new-v3-compiled-packet --timeout-seconds 600
```

These are **proposed commands, not executed commands or permission to use a slot**.
The execute phase already requires its own fresh isolation proof. It never runs Gradle.
Do not replace the placeholder with an old packet, skip source binding, auto-pin an observed
schema or use the historical mixed/backend verifier. Preserve any new compile/runtime failure.

## Read boundary for this expansion

Instructions read: repo `AGENTS.md` and QA `AGENTS.md`, `wiring/AGENTS.md`,
`executions/AGENTS.md`; the owner's supplied PocketTerminal instructions apply, with lead
notifications. Frozen/public inputs: `freezes/auth-v1/cases.json`, its manifest binding,
and `contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md`. Prior owned wiring README/JSON and the
owned AuthV1 harness/runner were read. Source reads were for public value types, operation
signatures, production-store inspection methods and fixture composition only:

- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalAuthentication.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/Session.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalAuthenticationRecords.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalAccessIssuance.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/ProtectedLocalStorage.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/Approval.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/Authorization.kt`
- `core/security/src/commonMain/kotlin/com/ukkera/pos/security/Throttle.kt`
- `core/types/src/commonMain/kotlin/com/ukkera/pos/types/Identifiers.kt` (DomainId value-type declaration)
- `core/database/src/commonMain/kotlin/com/ukkera/pos/database/LocalMasterEndpoint.kt`
- `core/database/src/commonMain/kotlin/com/ukkera/pos/database/LocalMasterSecurity.kt`
- `core/database/src/commonMain/kotlin/com/ukkera/pos/database/RoomLocalSecurityStore.kt`
- Signature-location queries over the production `*LocalMaster*.kt` paths and read-only
  metadata query of `tools/independent_auth_v1.gradle`.

The implementer supplied a public `revokeDevice` signature handoff; no auth cases/expected
results were exchanged. This is not a source-blind executor claim: production source was
read for integration, never adopted as an independent expected-result source. Existing test
oracles, commerce-owned harness code, backend source, remote services and historical mixed
verification entry points were not inspected or executed for this expansion. No delegation,
production/root-build edit or commit was performed.
