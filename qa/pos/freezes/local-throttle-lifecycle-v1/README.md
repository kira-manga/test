# Local credential-attempt and throttle lifecycle — v1

Status: **READY for freeze; NOT RUN**. This is a focused specification, not a
qualification result. Freeze the files and their hashes before binding or
executing the cases. Corrections retain v1 and require a separately versioned
requirements rationale.

The design covers the supported reserve → installed credential verifier →
completion operation and its durable account/device protection. It covers local
session or action-approval application only at that authentication boundary.
It does not establish the complete login UI, native key custody, LAN admission,
all session/refresh workflows, or all 141 business scenarios.

## Files and finite scope

- [cases.md](cases.md): 34 stable case IDs, `LTL-01` through `LTL-34`, with finite
  named variants and observable oracles.
- [fixtures.json](fixtures.json): synthetic semantic seeds, exact identifiers,
  revisions, policy inputs, delay tables, dependency changes and fault schedules.
  These are fixture values, not a proposed production database schema.
- [source-manifest.json](source-manifest.json): requirements citations and source
  hashes. No execution outcome or tested revision is claimed.

Each variant resets its own fixture unless the case explicitly requires a
sequence. Every rejection checks the lack of authentication side effects from
that operation. Existing audit facts remain immutable. A required rejection
audit may be appended through its authorized path; it must never claim a match,
successful issuance or a wrong password when the verifier was unavailable.

## Requirements mapping

The abbreviations below are used by every case. Line references identify the
read requirement version; section names remain the primary citation.

| Anchor | Requirement source and section |
| --- | --- |
| C-A | [Public authentication/storage contract](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md), “Credential-attempt boundary,” lines 10–38 |
| C-T | Same contract, “Throttle policy and clocks,” lines 42–54 |
| C-P | Same contract, “Protected record compatibility,” lines 76–90 |
| C-V | Same contract, “Verification boundaries and requirements anchors,” lines 94–106 |
| O-2 | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 “Accounts, ownership and everyday access,” lines 26–30 |
| B-I | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.1–2.2, 3 and 4.2: identity separation; revision/overflow rules; protected persistence; local authentication/approvals |
| B-T | Same blueprint, §5.2–5.4: current transaction checks, durable completion and honest failure/result classification |
| Q-L | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3, 4.1–4.3 and 5: real path, synthetic fixtures, platforms, networks and race/failure expansion |
| Q-D | Same quality plan, §7: Q-DB-02/03/04/05/06/10 |
| Q-S | Same quality plan, §9: Q-SEC-01/02/03/04/05/06/07/08/09/10 |
| Q-R | Same quality plan, §10: Q-RES-01/02/04/07/09/10 |
| A-I | [Acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): OWN-01/02; CASH-06 (login/device changes only) |
| A-R | Same register: REL-01/04/06/07/09/10 (local obligations only) |
| A-P | Same register: CFG-01/02/05 (locally activated policy/approval obligations only) |
| D | [Owner directive](../../requirements/OWNER-DIRECTIVE.md): synthetic local provisioning; independent frozen design; actual integration; honest unrun/platform/central gaps |

This provides focused coverage contributions to these scenarios and gates. It
does not close the complete scenario rows. Central implementation and
verification remain deferred under the owner directive.

## Exact values and the limits of the public numeric contract

`P-main` selects `freeFailures=2`, `initialDelayMillis=1250`,
`maximumDelayMillis=10000`, `attemptTimeoutMillis=6000`. For a sequence containing
only confirmed mismatches, the independent delay function is

```text
D(n) = 0                                      when n <= freeFailures
D(n) = min(maximumDelayMillis,
           initialDelayMillis * 2^(n-freeFailures-1)) otherwise
```

Thus failures 1 through 7 require exactly `0, 0, 1250, 2500, 5000, 10000,
10000` ms. The lower and upper domain policies have their own explicit tables
in the fixture. No delay default is inferred as company policy.

Seed revisions are exact: account `11`, local authentication configuration
`31`, policy `13`, admission `17`, and throttle rows `41`, `73`, `97`.
Pre-admission rejection and conclusive transaction rollback retain the specified
prior revisions exactly. For an admitted reservation, call its separately read
durable cut `R`: the two affected revisions must advance together from their
seed values and never be reused or wrap. A completion rollback retains `R`
exactly. Successful completion advances the affected current revisions together.
The requirements do not specify an increment of exactly one or a particular
physical row count. The design does not invent either.

The logical wrong-password history is separate from unavailable/interrupted
classification. A genuine mismatch contributes one confirmed wrong-password
failure in a mismatch-only sequence. Verifier unavailability contributes **zero
wrong-password facts** and imposes **at least** the initial delay. Historical
wrong-password audit facts are not erased by a later match. The following
numeric subchecks remain **UNBOUND**: internal reservation counter changes;
current-counter reset on match; exact unavailable penalty and general-attempt
counter; exact expired/interrupted penalty and counter; boot-change delay
rebasing; exact per-record revision increments. These gaps do not change the
finite rejection, atomicity, minimum-delay or one-use expectations.

An independent behavior clarification should specify those observable
transitions, including whether “failure count” denotes a current mismatch
streak, all admitted attempts, or another named counter. A correction must
version the relevant oracles before execution. These are specification gaps,
not a request to invent a policy or an authorization blocker for other cases.

## Layer and platform separation

`L2-storage` means the actual production service and durable SQLite path, with
committed state read through an independent fresh connection. It may establish
paired durability, retained revisions and atomic application. It does not
qualify an OS key provider or full native authentication. Any case claiming a
real Match/Mismatch requires the actual installed verifier; caller-supplied
outcomes and test-only authentication cannot satisfy it.

`L3-native` repeats the authentication boundary using the installed native
verifier and qualified platform secret store through the protected same-device
adapter and real P2pKit client/master RPC. Its evidence must separately show
device admission and offline operation. `L5` supplies reproducible barrier and
fault schedules. `L6` supplies actual suspend/termination/reboot and key-custody
observations. `L0` checks the application-facing type/procedure surface.

The finite platform register is Windows, macOS, Android, physical iPhone and
physical iPad as masters. Applicable L2 variants require each production SQLite
driver. L3 login boundary variants use the 25 ordered master/client pairs at
candidate qualification and the protected one-device adapter on each master.
N0, N1 and N2 are the baseline network variants; cases name N4/N5/N6/N7 where
needed. Missing platforms, RPC, key providers or physical boot experiments are
UNRUN/UNBOUND, never covered by a storage-only pass. Do not execute central work.

## Unbound execution seams

| ID | Required binding before the affected check can run |
| --- | --- |
| U-PROVISION | Authenticated synthetic local provisioning that creates the exact branch/account/device dependencies and valid protected semantic seeds without a default production administrator or fake central registration |
| U-OBSERVE | Independent committed-state observation: protected row coordinates/revisions, outstanding attempt identity, classified outcomes, issuance/approval facts and associated audit; no plaintext verifier, credential or bearer export |
| U-VERIFIER | Actual installed verifier with a provisioned synthetic correct credential and a distinct wrong credential; a controllable real availability failure and barriers around admission/verification/completion |
| U-CLOCK | Suspend-inclusive monotonic elapsed and boot-identity control for deterministic L2 schedules; separate real OS observations for L6 |
| U-FAULT | Production SQLite transaction boundary faults that distinguish conclusive pre-COMMIT failure, applied COMMIT with lost acknowledgement, and genuinely indeterminate COMMIT; fresh-connection/process reopen observation |
| U-CHANGE | Supported atomic local activation/reset/disable/revocation/retirement and lifetime changes using the fixture's explicit revisions and generations |
| U-SURFACE | Public procedure/type inventory and a supported way to exercise caller verdict/capability misuse where such caller input is reachable; do not expose a mutable throttle view to make a test possible |
| U-APPROVAL | Actual supported action-approval authentication path and the exact synthetic locally activated grant/document fixture |
| U-NATIVE | Qualified OS key custody, real platform verifier, protected same-device adapter, real offline admission/P2pKit RPC, and physical lifecycle devices |
| U-NUMERIC | Separately versioned public clarification of the numeric transitions listed above, result-code mappings not stated publicly, and the supported counter ceiling |

Bindings may adapt input serialization and observation plumbing. They may not
substitute a reducer/in-memory repository, feed a fabricated Match to the
completion operation, weaken an expected result, or report an unbound check as
passing. A narrower completed layer must retain all broader gaps.

## Execution record requirements

For each case/variant record the frozen design hash, tested source revision,
fixture, platform/driver and network profile, controlled schedule, normalized
result and actual safe code, prior/retained row revisions, classified verifier
observation, issuance/approval counts and redacted audit linkage, reopening
observation, and PASS/FAIL/UNRUN/UNBOUND outcome. Preserve failures and earlier
versions. Runtime evidence must come from the actual named path; document
authoring and arithmetic checks are not execution evidence.
