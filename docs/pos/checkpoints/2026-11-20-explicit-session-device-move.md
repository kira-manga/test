# Explicit device moves preserve cash and staged work

The source review and 22 focused tests confirm the one-session default, the
explicit two-session policy and its limit, old credential refusal after
reopen, and serialized current-authority changes. The focused results
include the frozen explicit device-move case over isolated TCP and Room.

A genuine Master and two separately admitted Clients then exercised the
production UI gateways and protected Client journals over TCP. The first
Client opened a counted drawer for EGP 1,000.00 and staged an EGP 114.00
pay-in. The second Client had to confirm a move before it could sign in as
the same employee. The first session remained current before confirmation.

The moved session saw the same drawer and balance. The old UI could neither
read the drawer nor submit its staged request. Explicitly moving back
restored the same staged operation and visible summary under the original
employee. The restriction during the attempted implicit return came from
the retained credential-refresh marker. The existing sign-in UI requires
explicit password replacement in that state.

All three processes confirmed close. The Master census found one opening
result, journal, audit and outbox record and zero corresponding records
for the staged pay-in. These are synthetic Linux software-backed runs.
Installed device and owner testing remain in #61. [Session policy and moves #257](https://github.com/ukkera/kmp-apps/issues/257)

Run the same process scenario from `apps/pos` on a compatible Linux
namespace host using `./gradlew :core:database:lanSessionMoveSupporting`.
The v1.0.0 mapping remains preserved with its failed return assertion.
The v1.0.1 mapping checks the actual typed uncertainty and the explicit
return. [Supporting map](../../../qa/pos/lan-session-move-supporting-v1.0.1.json)
