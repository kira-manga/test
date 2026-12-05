# Exact approval retirement and original recovery

[E3-043](https://github.com/ukkera/kmp-apps/issues/263) was verified on
`8477b3dc3` with the test additions in this commit. The review followed the
original Client intent, endpoint handoff, protected Master tombstone and
authorized lookup. Production code and frozen independent inputs are unchanged.

**65 frozen and representation checks passed** with zero failures, errors or
skips across database (26), UI (9) and gateway (30). The existing encrypted
Client storage cases reopen the exact owner and body after a cancelled or lost
wait. Controlled endpoint replies exercise lookup-only uncertainty, exact
pre-queue refusal, stale completion, failed writes and separate replacement
confirmation. The endpoint scheduling cases also verify that accepted work
settles independently when its caller cancels.

**Both native Master supporting cases passed.** The new
[retirement scenario](../../../qa/pos/approval-retirement-native-supporting-v1.json)
uses the actual provisioner, employee authentication, approvals, Room and
native history with software custody. It withholds the observed reply from the
test caller after the real retirement returns, then cancels that caller. After
logout, another actor cannot read or retire the original. A fresh session of the
same requester recovers the exact retirement. Repeating the request returns the
same tombstone. Changed input, execution with the retired approval and disclosure
after REQUEST permission withdrawal are refused.

The Master confirmed close. Read-only inspection found one issuance and one
retirement in the native event sequence, one unconsumed approval and three
business results, journal entries and outbox entries from setup and opening.
Expected cash stayed at 100,000 minor units with zero cash movement facts.

Run from `apps/pos`:

```sh
./gradlew :core:database:jvmTest --tests '*ExactActionApprovalNativeSupportingTest'
```

Native cold approval history remains tracked by
[#279](https://github.com/ukkera/kmp-apps/issues/279). Whole arrival journeys
across the actual application, documents and fault schedules remain under
[#52](https://github.com/ukkera/kmp-apps/issues/52) and
[#59](https://github.com/ukkera/kmp-apps/issues/59). The installed and
owner-device campaigns remain [#63](https://github.com/ukkera/kmp-apps/issues/63)
and [#61](https://github.com/ukkera/kmp-apps/issues/61).
