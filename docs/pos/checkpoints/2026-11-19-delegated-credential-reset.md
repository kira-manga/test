# Delegated credential reset and exact recovery

[E3-040](https://github.com/ukkera/kmp-apps/issues/260) was verified on the
production source at `6e90fae02` with the tests in this commit. Eight existing
stored-service, administration-retirement and database reopen checks passed.
Those checks include the existing frozen concurrent reset and stale delegation
cases. The frozen expectations and production code are unchanged.

The [native supporting case](../../../qa/pos/delegated-credential-reset-native-supporting-v1.json)
uses genuine enrollment, a separate target-scoped operator, the cohost UI
gateway, an encrypted operator journal and the protected Master. It observed
the following outcomes.

- Unauthorized and stale requests produced no original reset. The operator
  durably prepared and submitted one exact reset. Account and credential
  revisions advanced once. Both live employee sessions and their refresh
  credentials were refused. The operator stayed current.
- Lookup recovered the exact original request and receipt. Resubmitting with
  a different password was refused. Same-ID lookup with a changed revision
  returned an identity conflict. The account revision stayed unchanged.
- The Master and Client journal owners confirmed close. Existing-only reopen
  recovered the original enrolled connections, the same encrypted pending
  record and the same Master receipt. Both the old and the rejected candidate
  passwords failed. The committed replacement signed in and became current.
  Read-only inspection found one original protected event and one native
  account administration event.

The first corrected runtime fixture reached the verified live reset and an
operational cold Master, then stopped before the cold lookup. The fixture needed
to recover the original enrollment connection before opening its employee
journal. The final run performed that existing-only ceremony and passed.

Run from `apps/pos` with
`./gradlew :core:database:jvmTest --tests '*NativeDelegatedCredentialResetSupportingTest'`.
The case uses software OS custody and withholds the test caller's observation
after settlement. Lost network replies, wider timing/fault schedules and
installed-device execution remain in [#59](https://github.com/ukkera/kmp-apps/issues/59)
and [#63](https://github.com/ukkera/kmp-apps/issues/63). Employee disable is
tracked separately in [#261](https://github.com/ukkera/kmp-apps/issues/261).
