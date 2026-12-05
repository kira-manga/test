# Focused employee-policy verification — 1 November 2026

**18 bounded JVM methods passed; whole/native acceptance remains NOT_RUN.**
Owning work: #13/#51, production automation #59/#42. Owner acceptance #61 is separate;
central implementation and verification remain held.

## Source and executed result

The [independent focused v1 freeze](../../freezes/employee-policy-activation-focused-v1/README.md)
was reviewed and frozen before harness authoring. Four separately wired test files
exercise unchanged production dependency sources at `fcab0008824c5ce61dd845241898bf661b732383`;
those tests and this record are integrated together. Unrelated receipt-editor edits
were not part of the database test dependency closure. Source/harness review accepted
the bounded assertions without changing the frozen inputs or expected outcomes.

`./gradlew :core:database:jvmTest --tests 'com.ukkera.pos.database.independent.employeepolicyfocusedv1.*' --offline --console=plain`
completed successfully. The three actual JUnit reports contain **18 methods, zero
failures/errors/skips**. Test-source compilation executed; unchanged production tasks
were up to date. [Exact class/method results](EVIDENCE.json). Normal logs and matching
JUnit XML were retained; no APK, emulator, native activation or LAN test was run.

## Traceability and evidence boundaries

| Frozen case | Passing bounded assertions | Still unverified/unbound |
|---|---|---|
| EPF-01 | Five mapped policy value round-trips; three declared definition/predecessor/target and canonical-byte bindings | Complete approved activation, ordering, per-target durable state and all unmapped snapshot dimensions |
| EPF-02 | Negative/overflow Revision constructor/serialization refusal, foreign codec binding refusal, missing-limit safety predicate | Actual activation/refusal/result, current authentication and absence of durable/business effects |
| EPF-03 | Independent cap-three and cap-one pure sign-in inputs | Persisted cap reduction, survivor selection, original lineage/refresh/deadline and stale in-progress authentication |
| EPF-04 | Exact both-ceiling rows: 1500/20000 false, 600/5000 false, 1000/10000 true; quantity/cost/export grant carriers | Current Master decision, payable amount, approval route, protected content/artifacts and business effects |
| EPF-05 | Subject11/12/13 and peer41/42 RECORD/LOOKUP matrix; own-owner/peer isolation | Authenticated receipt writes/reads, immutable original result and persisted policy cut |
| EPF-06 | Named actor/target/scope matcher, finite-value codec carrier and explicit disable reducer | Actual tighter/excess limit-change adjudication, delegated administration, authorized disable/commit and stale non-reenable |
| EPF-07 | Auxiliary activation-definition buffer custody only; not an R1 test | Literal original receipt identity/result, before/after transaction cuts, lost response and restart |

The six codec, nine grant and three reducer methods supply partial assertions,
**not seven completed cases or passing L2/L3 slots**. The frozen seven cases and all
21 layer slots stay NOT_RUN; all12 concrete production bindings stay UNBOUND.
Historical grant comparison creates no authenticated principal or AuthorizedAction.
Constructor/codec refusal is not an authoritative Master refusal. No accepting
verifier, fake native store or original-startup bypass was introduced.

The earlier49 pre-assertion fixture failures at the original-native-startup guard
remain unresolved and were not rerun. See the [native prerequisite record](../employee-policy-native-prerequisite-20261101/README.md).
Native persistence, actual activation/session changes, receipt/history/effects,
concurrency/cancellation/retry/restart/restore, admitted RPC and supported-platform
checks remain required. Official [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531)
was reread OPEN; no SDK fork or security bypass is used. No Feature/Epic closure or
owner-ready application is established by these methods.
