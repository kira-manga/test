# Protected local authentication storage contract — v1

29 October 2026. Normative test specification. All execution states are **NOT RUN**.
This is a focused contribution to the original authentication, tenancy and storage
gates; it does not close the original scenario register or establish local readiness.

The frozen inputs are [fixtures.json](fixtures.json), the observable oracles are
[cases.md](cases.md), and missing public bindings are [binding-questions.md](binding-questions.md).
Any later correction requires a separately versioned specification and retained v1.

## Meaning of the specification

Operation names in the cases describe behavior, not new required method names or
wire fields. A request identity means the stable identity of that supported
application-facing authentication attempt. An opaque capability means only a
capability actually supplied by the supported lifecycle. No case requires an
arbitrary transaction callback, mutable throttle view or caller-supplied trusted
credential result.

A successful-authentication outcome count is a count of logical attempt outcomes,
not an invented physical audit-table row count. Session/approval counts identify
actual durable issuance identities. An outstanding-attempt count identifies one
unresolved reservation, even if its protection is represented in two buckets.
`completedWrongFailures` counts genuine completed installed-verifier wrong-credential
results in the isolated sequence before any successful completion. It is not a new
required stored field. The test must also prove the resulting persistent protection
through LAS-003's timed requests; a synthetic counter projection alone is insufficient.
A valid match is required to clear delay; v1 does not infer that every failure
counter or historical wrong-attempt fact is reset. Exact counter representation,
physical schemas, error codes and failure-audit cardinality require the bindings below.

Snapshot equality in rollback cases covers all logical protected records changed
by that transaction: identities, scope, revisions, credential/policy/admission
state, throttle protection, unresolved attempts, issuance, revocation/archive facts
and authentication outcomes. Observe the committed cut before any separate allowed
startup interruption-reconciliation transaction; that later transaction must retain
the original attempt/history and cannot fabricate successful issuance. Snapshot
equality excludes separately permitted redacted diagnostics.
A transaction's own audit/result writes remain part of its rollback oracle. Do not
replace durable observation with a command return value or mock-call count.

## Required adapters

| Adapter | Required real boundary |
| --- | --- |
| Provisioning | A clearly identified synthetic local qualification fixture provisions the actual production account, protected credential, activated policy, admitted devices, active writer and both throttle dimensions. It does not invent production enrollment or a central administrator. |
| Verifier | The installed production verifier checks the fixture credentials. Scheduling can pause its operation/result delivery; it cannot substitute a caller's MATCH, skip verification or supply a test-only successful authentication. |
| Clock/scheduler | A deterministic suspend-inclusive monotonic elapsed value, boot identity and separate wall clock, with bounded barriers at admission, durable reservation, verifier-result delivery and response delivery. These do not qualify a physical OS clock. |
| Storage observation | Fresh independent connections to the actual production SQLite database, using the real protected-record reader and safe scoped state/outcome projections. Observe retained state after all original service connections are closed. Read secrets only inside the isolated verification boundary; never export their values as evidence. |
| Storage/lifecycle faults | Reproducible known-before-commit write failure, genuine uncertain-commit reporting, response loss, caller cancellation, process kill/reopen and controlled corruption of synthetic protected records. Fault checkpoints are about observable transaction phases, not private helper names or callbacks. |
| Authority changes | Supported, locally authorized account disable/reset, local policy activation, device revocation and writer retirement. Each change has its own known durable outcome before the old attempt resumes. Relevant additional generations require BQ-06. |
| Protected service | The production application-facing authentication service and protected same-device adapter. The current-policy case also binds an actual protected query and permission-controlled command/approval flow. Offline LAN claims additionally require real admitted P2pKit transport. |

Missing bindings are prerequisites. A substitute in-memory repository, fabricated
verifier, direct unauthorized state edit used as an authority operation, or invented
public endpoint cannot satisfy a blocked variant. Synthetic corruption injection is
a storage fault experiment, not an authority-change operation.

## Layers, platforms and run variants

- All cases require L2 against the actual production SQLite driver and persistence
  path where a storage result is claimed. LAS-001/003/004/006–012 additionally require
  the real application-facing service and protected same-device adapter at L3.
- LAS-005/007/009–012 have L5 clock, race, cancellation, fault or restart variants.
  A fresh reader alone does not replace the specified separate-process restart.
- The base network condition is N2: healthy local master/LAN, WAN unavailable and
  no standby. N4 applies to duplicate/lost response cases; N5 to storage/restart;
  N7 is a synthetic local policy package's pending/activated state. No central
  implementation or central-service execution is part of this design.
- Repeat relevant L2/L3 variants for every production driver and agreed master
  platform: Windows, macOS, Android, iPhone and iPad. Record unrun platforms
  separately. When offline LAN authentication is claimed, repeat through real
  admitted-client LAN transport under N1/N2; storage-only results do not satisfy
  Q-SEC-02 or native key-provider/device-custody qualification.

## Focused coverage

| Cases | Original scenario/gate contribution |
| --- | --- |
| LAS-001 | REL-01/04/07/09; Q-SEC-03; Q-DB-02/04; Q-RES-09/10 |
| LAS-002 | OWN-01; Q-DB-02/06/10; Q-SEC-03/07/08/10 |
| LAS-003/004 | OWN-01; Q-SEC-01/03/04; Q-DB-02 |
| LAS-005/012 | Q-SEC-03; Q-RES-12; Q-DB-04/06; restart/cancellation requirements |
| LAS-006/007 | CFG-02; Q-SEC-01/03/05/09; Q-RES-01/07 |
| LAS-008 | CFG-01/02/03/05/06; Q-SEC-05/06 |
| LAS-009/010/011 | REL-04/10; Q-DB-03/04/06; Q-RES-02/09/10 |

These are contributions, not complete-gate verdicts. Counter-exhaustion behavior,
full account-switch UI privacy, native secret-store qualification, full refresh
rotation, recovery replacement and all business workflows remain outside these
12 cases. No unrun or binding-blocked observation counts as a pass.
