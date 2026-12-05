# Exact action approval on the local Master

The named [E3-042 deliverable](https://github.com/ukkera/kmp-apps/issues/262)
was reviewed and tested on `941acf949`. The Master prepares the requirement from
the normalized request and current business state. The approver authenticates
personally on the same protected local service. Current policy and exact request
binding are checked again when committing the operation.

**101 existing focused methods passed** across security, database, UI and gateway
with zero failures, errors or skips. These include frozen provenance and exact
binding, retained history, client confirmation and encrypted journal checks.
A separate [native supporting case](../../../qa/pos/exact-action-approval-native-supporting-v1.json)
passed against the real provisioner, employee enrollment, Room, native custody and
cash writer. It observed the following outcomes.

- The preview bound the original requester, branch, cash session, revision,
  normalized digest, operation, reason code and 11,400 minor-unit amount. A wrong
  password, an amount outside the approver's ceiling and own approval without
  the named rule produced no approval or cash effect.
- Personal approval by the separate manager issued one exact original. Exact
  retry recovered the same receipt. Direct execution and changed amount,
  revision and reason were refused. The exact approved request added 11,400 to
  100,000. Retry and lookup returned the same committed result and recorded
  consumption.
- The manager's later policy activation withdrew approval authority. Its already
  issued original was refused at execution. The requester could issue a new
  own approval only after activation of the exact named-self rule. Issuance did
  not debit or credit the drawer.
- The Master confirmed close. Read-only inspection found three retained approval
  originals and four business results, journals and outbox entries. These were
  the two configuration commands, the opening and the one approved pay-in.

Reproduce the supporting case from `apps/pos` with
`./gradlew :core:database:jvmTest --tests '*ExactActionApprovalNativeSupportingTest'`.
The test uses Linux software custody and the actual same-device Master endpoint.
Existing frozen controller tests cover presentation and changed line content.
Approval retirement, cold-history acceptance, remote approval availability and
installed-device checks retain their own scope in
[#263](https://github.com/ukkera/kmp-apps/issues/263),
[#279](https://github.com/ukkera/kmp-apps/issues/279),
[#59](https://github.com/ukkera/kmp-apps/issues/59) and
[#63](https://github.com/ukkera/kmp-apps/issues/63).
