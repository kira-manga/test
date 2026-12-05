# Live and training setup isolation

The [E3-007 shared implementation](https://github.com/ukkera/kmp-apps/issues/228)
uses fixed native profiles for LIVE, TRAINING_1 and TRAINING_2. The original
profile and installation binding select the setup owner, database and SDK
namespace. The protected live setup-result route requires the live original.

The [supporting case](../../../qa/pos/training-master-isolation-native-supporting-v1.json)
created the three originals under one private parent using actual shared owners,
Room and Linux software-backed custody. Each had a distinct database object,
native binding, SDK AppId, peer and fingerprint. An existing-only open of an
absent training slot refused without creating its directory. Looking up another
installation's setup result refused. The live route returned its own saved result.

Each original recorded one nonmonetary custodian configuration with the same
literal operation ID. Each database held one scope-bound result, journal, audit
and outbox intent. The live native owner also refused a controlled observation
of the training public key. Existing-only reopen used the correct keys and
recovered each original receipt, SDK descriptor and operation result. Retry
left one set of effects per scope.

The three-profile case and two unchanged training cohost/setup cases passed.
The cohost test enrolled actual physical journals in the training namespace.
Fourteen unchanged profile and pairing tests passed. The initial fixture's
missing import and premature re-acquisition during failed-open cleanup are
retained with their source and logs. The bounded successor waits for the
actual native lease release before intentional enrolment.

The installed Desktop Master currently selects LIVE in its host composition.
[Desktop training selection](https://github.com/ukkera/kmp-apps/issues/362),
[installed platform checks](https://github.com/ukkera/kmp-apps/issues/63) and
[runtime verification](https://github.com/ukkera/kmp-apps/issues/59) cover
the outstanding entry point and execution, including device key stores, receipt
numbering and actual transport and outbox delivery.
