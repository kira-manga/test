# Explicit device readmission

The shared [E3-047 capability](https://github.com/ukkera/kmp-apps/issues/267) is reviewed and verified for its named implementation/integration scope.
[Current results and limits](checkpoints/2026-11-19-same-host-trust-readmission.md).
Readmission is a fresh authorized operation after withdrawal, not restoration of a
previous session or automatic acceptance of matching public identity text.

The native sub-issues separate three deliverables:

- [Exact request DATA](https://github.com/ukkera/kmp-apps/issues/357).
- [Native approval, admission and history](https://github.com/ukkera/kmp-apps/issues/358).
- [Retained Client and administration integration](https://github.com/ukkera/kmp-apps/issues/359).

[Cold qualification](https://github.com/ukkera/kmp-apps/issues/278) depends on the
complete implementation. Initial admission or revocation tests cannot close it.

## Request DATA

`LocalDeviceReadmissionDefinitionV1` is a separate canonical DATA domain. Existing
V1/V2/V3 pairing definitions, purposes, certificates and ledgers are unchanged.
The new type cannot be decoded as an old pairing and creates no permit, native
action, signature, custody, authenticated connection or employee session.

Every request binds its ID and explicit mode to:

- The last admitted original's action ID, request ID, authority digest, admission,
  complete native/SDK descriptor and Master original.
- The exact withdrawn admission, at the next revision after that original.
- The proposed target/SDK descriptor and complete sorted current admission census,
  including the unchanged withdrawn entry and exact admitted revision-zero Master.

The canonical definition digest is the requested `ADMIT_DEVICE` content digest.
This reuse of the action tag does not make an existing provisioning permit valid
for the new purpose. A native consumer must prove the actual previous consumed
original and its withdrawal; decoding the supplied references proves neither.

| Explicit mode | Requested effect | Identity constraint |
|---|---|---|
| `REINSTATE_ORIGINAL` | The withdrawn row becomes admitted at its next revision. | Complete native target and SDK original remain identical. A new physical connection and login are still required. |
| `REPLACE_ORIGINAL` | Admit a distinct target at revision zero; retain the old revoked row. | New device, native key/fingerprint and SDK original/peer/fingerprint; no adoption of the old private key or journal custody. |

An active row cannot be readmitted. Changed native or SDK identity cannot be
smuggled through reinstatement. Replacement is explicitly named and does not
implicitly transfer old financial evidence, native catalogues or sessions.
Preserving and safely recovering that evidence remains mandatory for the native
and Client integration deliverables.

## Implemented prerequisites

The actual native owner can read the complete protected admission census on its
retained Room connection, select a consumed original and its withdrawal as DATA,
and run the existing complete native/semantic history traversal on a zero-write
IMMEDIATE loan. A distinct current-source grammar checks that loan's exact live
marker; ordinary startup still requires no unfinished frame or captured effects.
The read resource must close and the outer loan must settle without a child before
its unchanged original cut can be used. This is source qualification, not approval.

Readmission challenge, possession, consent, root-certificate and unsigned-terminal
DATA also have separate outer domains and purposes. Existing pairing domains are
preserved. Explicit replacement preparation now uses the actual source-qualified
native lane, fresh target possession and fresh named-head/root approval. A changed
prior authority digest is refused. Approval alone leaves the original revoked and
the replacement absent from the admission table.

Explicit same-original preparation and target response allocation are also connected.
A separate signed append binds the prior imported approval and exact fresh challenge;
the original native key, SDK identity and old snapshots remain intact. Both old and
new approvals and possessions survive existing-only target reopening. The ordinary
response entry cannot overwrite an imported response. Android and desktop wrappers
use the same guarded target core.

Focused verification passed 31 existing compatibility methods, ten supporting DATA
methods and two genuine native preparation/approval methods, plus Android database
compilation. The native checks use Linux software custody and are self-authored,
**NOT independent**; installed-device or TCP acceptance is not implied. Both methods
also verify that approval leaves the old admission withdrawn and applies no new
admission effect.

Revisioned native effects and replay are now connected. The native refusal campaign
remains in #358; retained Client/administration integration remains in #359.

## Revisioned replay foundation

The replay coordinator now keeps every consumed admission and its withdrawal in
chronological order. Historical authentication selects the native admission before
that event; current closure selects the latest device tip. Reinstatement retains
the original throttle owner and actual penalty commitments. It creates no fresh
bucket or session. A separate V3 revocation capsule/image grammar covers later
withdrawals; the existing V1/V2 byte domains and revision predicates remain strict.

Twenty focused checks passed with no failures or skips, including the existing
withdrawal controls, new revisioned DATA controls and one genuine current-source
ceremony. Android database compilation passed. These checks do **not** establish
consumed readmission or mixed-ledger cold recovery. Their genuine verification is
recorded separately below.

## Native consumption evidence

The same original/native bridge now consumes only the explicit readmission profile,
with the complete current source, fresh possession/head approval and actual protected
BEFORE/AFTER capture. Initial admissions keep their INSERT/revision-zero grammar;
reinstatement separately proves its ADMISSION UPDATE and preserves existing buckets.
The target's existing-response shortcut requires the same challenge. A later cycle
still needs the completed, imported immediate predecessor and a fresh signed append.

Genuine supporting checks passed same-original admission/withdrawal revisions
0→1→2→3→4, original receipt retries, unchanged key/SDK identity and existing-only
operational cold replay. The existing exact-response replay/reopen control also
passed. Explicit replacement separately passed old-revoked/new-admitted state,
original receipt retries and operational cold replay. Android database compilation
passed. These are self-authored, **NOT independent**, Linux software-custody checks.
The stale, consumed-definition, real-time expiry and genuine wrong-branch refusal
checks passed with no new admission effect or history child. A genuine enrolled
employee case also passed: actual failed-login throttle state and all three sealed
buckets remained unchanged, an unrelated current session survived, and cold replay
was operational. Final combined authority, concurrency, pairing and RPC checks
passed: 376 methods, zero failures/errors/skips. Android application and desktop
compilation passed. This completes the shared native implementation/integration
scope in #358. At that native-only checkpoint, Client integration #359 and full
#267 remained open; their later complete process result is recorded below. #278
mixed-ledger cold qualification and installed/owner acceptance remain separate.

## Native completion gates

The request DATA is only an input to the native ceremony. Required gates
include actual same-original native custody, fresh target possession and named-head
consent, the original approval deadline, exact current census recapture, source and
withdrawal chronology, atomic revision checks and closed historical effects.
Existing throttle state must survive and old sessions must remain revoked.
Consumed/expired approvals, wrong branches, replaced identities, stale physical
connections and legacy missing associations must not acquire current authority.

No generic storage readmit, signed descriptor, supplied digest, cached grant or
successful DATA round-trip substitutes for those gates. Installed-platform and
owner verification remain separate from shared DATA tests.

The self-authored, **NOT independent** expectations are frozen in
[`device-readmission-data-supporting-v1.json`](../../qa/pos/device-readmission-data-supporting-v1.json).

## Administration integration

The Master setup coordinator now offers explicit reinstatement and replacement
selection, including through the desktop service console. It uses the actual
current cohost/native owner, full readmission capture, fresh possession, named-head
approval and the existing separate admission confirmation. A distinct UI intent
domain preserves the selected mode and withdrawn device through reopen; ordinary
initial intent bytes and initial-only capture remain unchanged.

Six self-authored supporting selection/metadata/IPC methods and 30 other focused
checks passed. The affected 23-method frozen pairing workflow class passed after
correcting an exact-reference fallback that had mistaken an absent response for a
later response. Android application and desktop compilation passed. These were
separate recorded runs, not one combined green campaign. The genuine native exact
old/new approved-reference/reopen check also passed separately. At that checkpoint,
retained Client controls and genuine pending-original recovery remained open; the
complete process verification below now covers them.

## Retained Client integration

The Client setup UI now has an explicit restore-access route. An existing LAN
attachment is first unpublished and fully closed, including its journal/RPC work
and outer target custody. Only after confirmed close can this route reopen the
same target existing-only. It reuses the actual native readmission response and
certificate import, and preserves the original pairing action used by credentials
and journals. A new connection and employee login follow; importing a certificate
does not restore admission or a session by itself. Unknown close or native signing
outcomes keep their existing evidence and owner held.

A genuine supporting native UI-composition case passed through the production
Desktop Client adapter and shared coordinator, actual SDK/native target,
Master/Room, named-head approval, consumption and second-coordinator existing-only
reopen. The original setup intent and pairing reference remained unchanged; target
snapshots were retained; locked projections cleared and resumed with fresh review
IDs. Android application compilation passed. This is self-authored Linux SOFTWARE
evidence, **NOT independent**. This case deliberately opens no credential or
financial journal and establishes no TCP, old-session or installed-OS result.
The later pending-operation TCP scenario below additionally opens the real
credential/financial journals and verifies current connections and exact recovery.

## Same-Host trust refresh — 19 November 2026

POS now consumes official `0.8.0-rc13` and its supported
[`RpcHost.reloadTrustFromStore()`](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc13/docs/rpc/security-and-deployment.md#refresh-host-trust-after-an-external-commit).
After native settlement, the retained owner reloads the complete store on the
same running Host. Withdrawn peers are cut; unchanged connections and application
scopes survive. Reload failure retires ownership rather than serving with stale
pins or silently reconstructing the Host. Startup-only stale-set handling remains
separate. No SDK internals or POS-maintained fork are used.

The unchanged `lan-device-readmission-supporting-v1.0.0` genuine Master/two-Client
case **passed in full**. Client2 remains Current on its same connection through
Client1's actual withdrawal and explicit readmission. Client1 confirms closure of
its actual role/journals/target, reopens the same target existing-only, performs the
fresh native ceremony and uses a new published connection/login. Old protected
sessions remain revoked. Its exact pending supplier payment and Start original
survive; UNKNOWN application, linked native PAID resolution, exact retries and
Client2 foreign-original denial pass. Both live UI updates, final read-only cash
77,200 / one payout, all three confirmed closes and executor completion pass.

The native trust source now joins the complete actual receipt lineage and every
original admission event before selecting current membership. Two genuine native
cases pass repeated reinstatement through revision4 and distinct replacement,
exact pins/originals and operational existing-only cold reopening. Native
protected-row reads retain per-row keys/AEAD/original deadline/retirement, with the
full fresh custody/pin proof before and after each unchanged bounded task.

Final combined checks: **2,126 passed, zero failures/errors, 39 classified skips**;
Android application and desktop compilation passed. Native/process supporting
cases are self-authored, **NOT independent**, on Linux SOFTWARE custody. This is
not installed-OS/hardware, nine-pair, whole frozen financial or owner acceptance.
Full mixed-ledger cold qualification remains #278. The historical intermittent
post-partition `NotConnected` cause remains unproven.

### Preserved failure history

The earlier rc12 RUI run failed at withdrawal: whole-Host reconstruction closed
unaffected Client2 before readmission or financial recovery. Official upstream
[#560](https://github.com/p2pKit/P2pKit/issues/560) supplied the missing same-Host API.
The first rc13 runs then exited70 during native source qualification; read-only
profiling exposed repeated custody work, although the specific exclusion enum was
not observed. After the bounded task correction, readmission completed and exposed
the initial-only revision-zero trust projection, which correctly caused a
fail-closed SDK shutdown. The complete native receipt-chain fix precedes the
unchanged full pass above. Earlier failures and their original expectations remain
preserved; they have not been relabeled as passes.

[Source review, exact counts, mappings and limits](checkpoints/2026-11-19-same-host-trust-readmission.md).
