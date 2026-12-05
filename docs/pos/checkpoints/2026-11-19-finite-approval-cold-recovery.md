# Finite purchase approval after expiry

The positive native supporting case for [#279](https://github.com/ukkera/kmp-apps/issues/279)
used an actual signed SKU, warehouse, supplier and head-approved policy. The
protected Master approved 24 units for 60,000 minor EGP units with a finite
deadline. After the original deadline elapsed, an existing-only reopen and
fresh sign-in recovered the same decision, actor, bytes, sequence and order
projection.

The same-ID retry returned the original. Extending the deadline with that ID
conflicted. Read-only inspection found one approval result, journal, audit and
outbox row. Inventory quantity, value and cash were unchanged. The approval
created no payable. The case and 49 separate approval and matching controls
passed. The first run's supplier-revision refusal is preserved and the
versioned supporting test reads the actual storage revision.

## Refusal after expiry

A separate genuine purchase approval submitted after the original end
recorded `purchasing.approval_not_current`. On the baseline, its retained
refusal held the next existing-only startup in `UNRESOLVED`. The native
scanner had a path for successful approval and lacked a closed replay
profile for this refusal.

Replay now requires the original monetary approval requirement, the
actual order and allocation identities, absence of duplicate references,
the original supplier revision and the original evaluation time. The
installed producer derives the same refusal from the validity window and
checks its exact result and native non-business mutations. The successful
approval still requires its separate retained final decision.

Both genuine native cases passed. Fresh authorization after restart
recovered the exact successful and refused results. Same-ID retries
retained one evidence set per operation. Read-only inspection confirmed
one approved order and zero payables. Inventory and cash stayed at their
pre-approval values. The 23 focused database checks and 401 catalog checks
passed with zero failures, errors or skips. The Android catalog module
compiled. Both scenarios used Linux software-backed custody.

## Held-source response

FPH-010 remains open. A structurally valid but unavailable original source
needs a bounded response under current authority. A held startup currently
withholds the normal authenticated connection and the original Room writer.
The existing matching-source reply is reachable only through that operational
authority path. The hold set can also denote an authentication or custody gap.

Closing this part requires an exact read-only held-source classification,
current authenticated recovery authority in that mode and genuine negative
native fixtures. The fixtures must distinguish unavailable final evidence
from corruption and show zero writes with the original request preserved.
The verified positive case leaves the held startup and authentication gates
in place.
