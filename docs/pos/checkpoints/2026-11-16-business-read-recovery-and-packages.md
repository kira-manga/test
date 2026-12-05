# Business read recovery and test packages — 16 November 2026

This follow-up to `3175684b` and `ea8184d3` records bounded runtime fixes and
installer production. It is not whole-product or owner acceptance.

## Reviewed changes

- Ordinary LAN business calls explicitly receive a **30-second total caller
  budget** for their serial current-authority/native work. The previous SDK default
  was ten seconds. CURRENT/login, each five-second SDK authorization, physical
  procedures, native bounds and the Master publication window are unchanged.
  Earlier ten-second failures remain failed; no latency SLA is inferred.
- An undelivered read-only query may make at most three fresh queries on the same
  actual connection. Every query receives fresh Master authorization. A decoded
  reply, concrete denial, cancellation or lost lifetime stops recovery. This path
  cannot execute a command, reconnect, issue credentials or return a cached view.
  Command uncertainty still uses the exact original lookup without a second Execute.
- Serialize the Master linked-resolution journal snapshot with its actual owner's
  other native reads. The previous unguarded read could overlap background intake;
  unknown or held custody still refuses the operation. No native proof is invented.
- Correct desktop artifact metadata to report observed macOS signature verification.
  Unsigned MSI, signed test MSIX, notarization and application acceptance remain
  separate claims.

The integration review checked those route restrictions, current-authority and
same-original guards, cancellation, native ownership and artifact reporting. No
independent reviewer or independent test design is claimed. Supporting mappings
explicitly version the new caller/read policy; financial, stock, permission,
cardinality, automatic-update and confirmed-close expectations remain unchanged.

## Verification before packaging

| Check | Result |
|---|---|
| RPC regression | 243 passed |
| Full sales-store regression | 613 passed |
| Indeterminate command-recovery controls | 9 passed |
| Selected authority/atomicity/concurrency and new read-recovery controls | 44 passed |
| Android LocalTesting and shared JVM desktop compilation | Passed |
| Desktop shell syntax and existing workflow/configuration checks | Passed |

All 909 methods above have zero failures, errors and skips. Six read coordinator
checks are self-authored supporting tests, not native or TCP qualification. The
only post-compilation source edit before integration clarified a comment; executable
code is unchanged. Actual-process payment, stock, continuity and recovery results
are recorded separately when their own assertions finish.

## Packages and open verification

The preceding source-specific native run
[43864249766](https://github.com/kira-manga/test/actions/runs/43864249766) successfully
built Windows and both Mac architectures from `3175684b`; its artifacts are earlier
candidates. A signed Android candidate from `ea8184d3` also passed assembly, lint,
zip alignment and signature checks. Its host unit-test task was **NO-SOURCE**, not
a runtime test pass. Fresh packages must name the reviewed source they actually build.

Use the existing `kira-manga/test` manual native workflow and retained signers.
Source and all issue tracking remain in `ukkera/kmp-apps`. No workflow replacement,
release, deployment, installed multi-platform POS acceptance or owner acceptance
is implied. Complete payment TCP lifecycle (#112), stock (#103), financial restart
(#113), remaining finite legacy ancestors and broader FOOD/additional-device
qualification retain their own deliverables.
