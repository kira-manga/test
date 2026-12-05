# Approved iOS P1 policy — current additive record

The owner approved conditional same-Team-ID/same-Bundle-ID updates/replacements on
9 November 2026. [The current decision](P1-DECISION-RECORD.md) and
[implementation boundary](IOS-P1-APPROVED-IMPLEMENTATION.md) preserve native
verification, current active-app observations, custody and independent authority gates.

The original twelve-file [identity-v3 packet](../foundation-installed-application-identity-v3/README.md)
is frozen historical input and remains byte-for-byte unchanged, including its pending
P1 policy. Its historical refusal expectations remain executable. This successor records
the current approval without revising the old packet or treating pending-state test
results as approved-policy qualification. The 17-method controlled policy execution is in
[its separate freeze](../../freezes/ios-installed-identity-native-boundary-v1/EXECUTION.md).

A full security run at `ebfe6a13` executed 423 methods and failed 26 at the frozen
packet inventory check because current-policy notes had been added inside that packet.
The correction relocates the new notes and restores the two changed historical files
to their declared manifest hashes. No test assertion, input, hash pin or policy gate is
changed. This record is a documentation-integrity correction, not native signing proof.

After restoration, the full security JVM suite at `7f6dc27f` executed **423 methods
with zero failures, errors or skips**. This includes the 17 controlled iOS policy
methods; it does not establish every semantic in the frozen IOSID cases.
[The qualification review addendum](../../traceability/ios-identity-policy-review-20261109/README.md)
records their narrower coverage and outstanding native/custody checks.
