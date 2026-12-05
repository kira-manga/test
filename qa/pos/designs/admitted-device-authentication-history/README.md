# Admitted-device authentication and history — frozen v1

Status: **FROZEN v1; every case NOT RUN**. No implementation revision, execution
result, native qualification or readiness claim is attached to this design.

The first boundary is one genuine distinct device admission on the original
operational branch Master, followed by withdrawal by its current local
administrator, actual protected/native settlement, confirmed close and reopening
of that same Master. Recovery must preserve both the original admission
completion and the later withdrawal. Historical admission, approval, session or
permission DATA must never become current authority.

[Cases](cases.md), [logical fixtures](fixtures.json) and
[requirement mapping](source-manifest.json) form v1. Preserve these expectations
when wiring execution. A correction requires a separately versioned rationale
and retention of this version and any actual outcome.

## Bounded scope

| Cases | Required observable scope | Execution lane |
| --- | --- | --- |
| ADAH-01–06 | Original admission, current administrator withdrawal, preserved chronological history, replay/interruption and refused malformed/foreign/incomplete sources | Required genuine non-device production integration, #59; installed/native variants in #63 |
| ADAH-07–08 | Founding and previously enrolled staff login/refresh on the admitted distinct device, current permissions, disconnect/revocation, captured-attempt races and reopen consistency | Later required production integration; genuine authenticated extra-device transport is a prerequisite; installed variants in #63 |

The first lane keeps the same two branch accounts from admission through
withdrawal. It creates no employee session on the new device. The second lane
explicitly supplies real extra-device login prerequisites; a fabricated peer or
controlled authentication permit cannot supply a successful login.

This design contributes to T08, T09 and the applicable local part of T28E. It
covers focused portions of OWN-01/02, CASH-06, REL-01/03/04/07/10, CFG-05/06 and
UX-06; it does not roll any complete original scenario up to PASS. Complete
reports, exports, business workflows, device acquisition and protected RPC
attachment retain their separate requirements. No new RPC identity factory,
attachment contract or SDK implementation change is specified here.

## Fixtures and observation

All fixture IDs, UUIDs, ordinal times and permission labels are synthetic logical
references. They contain no credential, native key, proof, actual SDK peer or
bearer secret. Matching these values is never proof of native custody, original
ownership, current authorization or settlement. Execution must map them to its
actual isolated production originals while preserving the frozen relationships.

Use the real supported account/credential/attempt/session paths and durable
protected persistence. Read outcomes through an independently opened, authorized
production observation path. A returned success, matching scalar IDs, a copied
certificate, a SQL row, a journal terminal label or a mocked cleanup callback
alone does not satisfy an oracle. Do not expose credentials or an arbitrary
mutable throttle callback to make the observations possible.

The conceptual words `admitted`, `withdrawn`, `refused` and `unresolved` describe
observable predicates, not invented wire statuses, audit names or procedure
names. The admission event name `DEVICE_ADMITTED` is required by the public
admission contract. Withdrawal must retain its original durable identity and
attributable audit; its event name and status encoding remain unspecified.

## Required integration and deferred campaign

Required non-device checks use actual production services, SQLite durability,
original native producers/retention and the protected same-device adapter where
available. Unit or controlled-port observations can support the design but cannot
qualify these boundaries. A missing production/native/transport binding or a
failed non-device integration check remains development work, not a deferred
device result.

Each installed run records the unchanged case/version, exact implementation and
dependency revisions, OS/minimum OS, master/client roles, original data mapping,
fault schedule, actual observations and evidence. Every row below is NOT RUN.

| Installed profile | Cases and relevant variant | Minimum OS / prerequisite |
| --- | --- | --- |
| Windows Master | ADAH-01–06; real native retention, service close/restart and continued service independent of login/UI | Minimum OS/architecture unspecified by these inputs; record the supported packaged profile |
| macOS Master | ADAH-01–06; same obligations plus genuine native/library lifecycle | Minimum OS/architecture unspecified; record the supported profile |
| Android Master | ADAH-01–06; API24 and API31+ native admission variants, lock/background/force-stop/reopen truthfulness | API24 and API31+ named in original-admission contract; record actual OS/provider/SDK prerequisites |
| iPhone Master | ADAH-01–06; actual active-app hosting, manual lock/background/termination and reopen | Minimum iOS unspecified; physical qualification remains required |
| iPad Master | ADAH-01–06; the same native/history requirements on tablet, including its applicable multitasking/lifecycle | Minimum iPadOS unspecified; iPhone evidence is insufficient |
| Supported Master with a distinct ALL-CLIENT device | ADAH-07–08; real login/refresh, user switch, partition/reconnection and lifecycle variants | Genuine native/SDK association and authenticated transport owner; record both device/OS profiles |

Apply the original ALL-MASTER/ALL-CLIENT and network definitions. The focused
cases do not replace the original cross-platform core-workflow campaign. The
emulator/simulator/physical campaign is #63, owner acceptance is #61, and central
implementation/verification remain held. Pending campaign execution does not
waive required non-device integration or resolve missing code/known defects.

## Contract prerequisites and unresolved boundaries

1. A concrete public binding for withdrawal result lookup/same-original retry,
   native settlement, chronological history observation and fault injection is
   needed before those boundaries can be fully executed. Do not invent an API,
   event name, withdrawal revision increment or proof envelope. Existing supported
   original-result mechanisms may be used without changing the expectations.
   An authorized observation binding independent of a revoked administrator
   session is required for the stale-administrator cases; do not grant staff
   additional permissions merely to inspect the result.
2. Public association contracts leave cryptographic proof envelope, retention
   layout, expiry duration and unknown-outcome API unspecified. Execution must
   supply a compatible concrete profile, not fake proof bytes or a new deadline.
3. Exact session expiry/credential-generation values are chosen from the actual
   explicitly configured supported profile and captured before each run. They are
   not inferred from illustrative token defaults or wall-clock passage.
4. Adding an account after this admission is outside the first boundary. Its
   enrollment/throttle cardinality and subsequent history are unspecified here
   and unverified; the design asserts no new policy for it.
5. Extra-device login requires the genuine current transport/native ownership
   boundary. Missing attachment or provider integration cannot be replaced by a
   caller-selected peer, copied grant or synthetic context.

Until these prerequisites are supplied, all affected cases remain NOT RUN;
there is no accepting fallback. No numeric or legal policy beyond the explicitly
permitted synthetic throttle configuration is invented.
