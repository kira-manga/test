# Published-original retained-RUN mismatch — review regression expectation v1

Status: **FROZEN REVIEW REGRESSION v1 — NOT RUN**

Date: 2026-11-09
Scope: one shared-coordinator regression for the review finding already fixed by
`a7d4e46c` (source tree under review `a37ccacf`/`6ef7e04c`, inherited
`a7d4e46c`). This file is not a new independent design, a native result or an
acceptance claim. It freezes the expected observable behavior before test wiring.

## Derived inputs

- The frozen existing-only-startup contract and cases
  `qa/pos/designs/foundation-existing-only-startup-v3`, especially H-09 exact
  lifecycle identity/withdrawal, H-10 forbidden effects, H-11 global assertions,
  D3-02 coordinate mismatch refusal, and D6-01 changed retained-RUN refusal.
- The independent review finding fixed by `a7d4e46c`: a currently connected and
  published saved original must not remain usable or presented as connected when
  the retained RUN launch record no longer matches the exact opened native target
  coordinates.
- No application source is used to choose the expected outcome. The finding
  identifies the boundary; the expectations below follow the frozen public
  presentation/withdrawal rules.

## Scenario

The synthetic canonical RUN scene has opened the matching native target, opened
the operational master, connected the existing client and published exactly that
client. The user explicitly re-enters the original setup action. Before that
action observes the retained record, the record is mutated to the frozen
well-formed foreign RUN vector. The re-entry must not proceed as if the original
were unchanged.

## Frozen expectations

1. The explicit re-entry is admitted once and terminates with the observable
   `STATE_UNCERTAIN` problem; it does not report success, replacement or a fresh
   connection.
2. The presentation withdraws the positive connected claim:
   `localClientConnected=false` and `localClientConnectionAvailable=false`.
3. The exact published lifecycle owner is withdrawn once through the production
   withdrawal port. At least the exact connected client and exact opened master
   receive `denyNewWork`. No unrelated lifecycle owner is used.
4. No new target, master or client acquisition occurs; each remains the same
   exact object already held before the action.
5. No close is entered for the target, master or client, and no replacement
   publication occurs. The pre-existing publication remains the only publication
   call; the retained record is not rewritten or repaired.
6. No forbidden effect is added: no employee/session/unlock, no credential
   reconstruction, no install/import/ACK/enrollment/recovery, no second
   acquisition and no replacement while owned.

## Layer and limitations

This is controlled shared L1/L5 coordinator coverage using the existing frozen
startup fixture and controlled public ports. It is not L2 Room/SQLite, L3
RPC/LAN, L4 installed workflow, L6 device/owner acceptance, Android/Apple byte
evidence or a native NOT_RUN replacement. The expected withdrawal is an
application-flow observation, not native qualification.
