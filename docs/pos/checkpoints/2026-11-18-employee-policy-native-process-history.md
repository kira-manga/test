# Employee/policy native process history — 18 November 2026

Reviewed source: [`ef01cab4`](https://github.com/ukkera/kmp-apps/commit/ef01cab49f87af46fe2fd3ea67ece09b545d0f81),
`implement/ukkera-pos-local`. This qualifies the named shared native-history
family in [#277](https://github.com/ukkera/kmp-apps/issues/277). Production code
is unchanged. The original E3-059 requirements and independent employee-policy
restart expectations remain preserved.

## Actual verification

[EPH v1.0.0](../../../qa/pos/employee-policy-native-process-supporting-v1.json)
was frozen before implementation/execution. The executor reuses the existing
persistent native process fixture, original provisioner, production Master factory,
company-head approvals, original/staff journals, cohost UI sessions and protected
authentication/catalog services. It does not construct historical authority or
insert setup/account/policy rows.

One original account F is genuinely installed and E is genuinely enrolled once.
F initially has catalog-read authority; E does not. Each complete next policy is
separately head-approved: F revision1 loses the permission and E revision1 gains it.
Actual protected catalog requests prove both transitions. First/staff native journal
ownership is exercised through their separate acquisition and actual UI sign-ins.

| Process variant | Actual outcome |
|---|---|
| Abrupt restart | Seed worker exits **137** after SIGKILL; a fresh JVM opens existing native state, recovers original enrollment/activation IDs, uses lookup-only enrollment recovery and `REOPEN_EXISTING` journals, and confirms close |
| Missing enrollment event | Independently genuine fixture confirms close; the actual provisioning frame is deleted with exact SQL guards restored; a fresh JVM refuses operational access |
| Damaged current employee policy | Another independent fixture confirms close; one ciphertext byte is changed; a fresh JVM refuses operational access |

All **three variants passed**, using **six worker JVMs**. This JavaExec task has
process assertions/markers, not a JUnit method count. Fresh source hashes, logs,
markers and independent read-only SQL observations were reviewed.

After valid reopening there are still exactly two accounts and two complete current
policies at revision1. Each original enrollment/activation lookup returns its same
event ID on three repeated lookups. Changed actor/version inputs are denied and
create no replacement activation. F remains denied and E allowed by the current
Master; replay never restores original grants. Original enrollment definitions and
activation sources remain available independently of the current policy.

Fault setup preserves genuine native history/head/intent bytes. Refusal must be
exact `STATE_UNCERTAIN` or `UNRESOLVED` without an operational client; arbitrary
exceptions do not count. No existing-only path calls installation/enrollment or
replaces absent key/identity directories. The five business-ledger counts remain
at their genuine installed baseline.

## Reproduction

On the Linux SOFTWARE fixture host, from `apps/pos`:

```sh
./gradlew --init-script ../../qa/pos/wiring/employee-policy-native-process-v1/executor.init.gradle \
  :core:database:employeePolicyNativeProcesses
```

The tracked init script is byte-identical to the executed configuration. Each run
retains independent private roots under the executing user's home. Review is by
the primary implementer, **not independent review**. No production source, schema,
format, permission, signing identity or deadline changed; no platform rebuild was
needed for this test-only increment.

## Remaining qualification

This is **Self-authored, NOT independent**, with persistent exportable SOFTWARE
test keys and explicit OS-identity stand-ins. JVM termination/reopening is real;
actual macOS/Windows identity/key protection, OS reboot/power loss, admitted TCP,
additional-device and installed UI/owner acceptance are not qualified here.

The SIGKILL cut occurs after known durable effects and before parent verification.
Private result metadata is an oracle, not a production reply or SDK Receipt.
**Production reply-loss/Receipt qualification is not inferred.** The full six
independent EPR receipt/report cases and their paid baselines, transport/failure
variants and platform layers remain in the required production-integration campaign
[#59](https://github.com/ukkera/kmp-apps/issues/59) and platform/device campaigns.
This named source-family result does not close those cases or product acceptance.
Admission/revocation #278, approvals #279 and growth #280 remain separate.
Delivered installers retain their exact earlier source revisions.
