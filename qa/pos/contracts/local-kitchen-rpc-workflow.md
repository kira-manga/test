# Local kitchen station RPC workflow

Scope: #30 LF-KITCHEN-03 and #49/#50. Connect the existing station board,
Start/Ready review, immutable original submission and result recovery to the
actual original Master/selected-Client. Reuse existing business transitions.
This lane does not add remote Send, sales/payment, cancellation, remakes, PAPER
acknowledgement, delivery/COD or a new recipe/stock algorithm.

## Fixed application selection

Trusted composition chooses immutable KITCHEN and fixed
`pos.kitchen.read/1`, `pos.kitchen.execute/1`, `pos.kitchen.lookup/1` procedures,
using unchanged bounded v1 carriers and NeverReinvoke. Request data cannot
choose or widen the profile. Existing profiles, keys, persisted bytes and
original lifetimes retain their meanings.

Read admits only the existing station-directory selectors, FOOD STATION/TASK
selectors and station-scoped normalized-profile query. Station discovery keeps
its existing separate catalog permission; knowing a station ID does not grant
its task access. Do not expose ORDER/OWN/HANDOFF, financial, report, ingredient
cost or other inventory selectors through KITCHEN.

Execute admits only existing Station START/READY under the existing legacy FOOD
command or normalized Preparation(Station START/READY). Other actions on those
shared keys deny. Fresh staging uses the existing exact station storage-profile
selection; a failed advertised query does not trigger fallback. Saved recovery
never queries a new profile to rewrite or adopt the original command.

## Genuine source and current audience

Task delivery requires genuine current Master-owned DISPLAY execution and exact
original retained producer/job/body lineage. A configured station, request flag,
transport connection, passive storage point, historical source or external
callback cannot establish it. Keep its actual native Master ownership.

A genuinely admitted additional-device employee Client may view its permitted
station using the exact original Host/physical-session association. It need not
be the Master device. The actual Master independently validates the current
employee/session/device/policy, exact station and the authentic physical audience
of each in-flight request at protected read, commit and result delivery. Recovery
after restart may use fresh authentication; an old reply cannot attach to its
replacement audience. Stale grants or missed notifications never preserve authority.
Source or audience withdrawal refuses private output and uncommitted effects,
without an accepting fallback or poisoning otherwise valid Master availability.
Previously committed effects and results remain intact. Malformed retained lineage
remains an integrity failure, not ordinary absence.

SDK activity is sampled before the protected final native clock. Subsequent checks
use only irreversible retirement state; the final native witness enforces employee
access/work expiry. The SDK independently enforces its session expiry at output
commit. SDK elapsed time is not assumed equivalent to the POS authority clock.

## Existing station workflow and original recovery

Use the existing LOCAL-KITCHEN-BOARD-ACTIONS contract unchanged: exact board row,
fresh protected Task read, explicit immutable review/confirmation, Stage and
Submit are separate. Selecting an action allocates no operation and mutates no
stock/task/money. Start and Ready retain exact task/order/portion/station and
expected revisions. Multi-station readiness, ingredient issue identity and
concurrency rules remain authoritative.

Save exact original actor/device/branch/key/body/operation before dispatch.
Uncertainty, navigation, account changes, reply loss and restart preserve it;
never rekey or resubmit a changed body. Validate terminal results before durable
remembrance. Matching durable application acknowledgement clears only its matching
client presentation receipt. The separate matching durable SDK ACK may clear only
its matching retained private RPC result, never another original or the committed
business results, effects and history. Production ordering of these distinct
acknowledgements must be verified; a client journal check alone does not prove it.

Lookup validates the original canonical Station body and its authentic retained
identity, with current original-result recovery and exact station access.
It must not prepare a fresh transition against the now-progressed task or invent
a fresh grant from historical authority. Legacy and streamed normalized originals
retain their own exact formats. Missing disclosure support denies. No permission-
revocation exemption or branch-disable/draining policy is introduced.

## Verification boundaries

Reuse the immutable kitchen-board-actions-v1 freeze. Supplementary expectations
must be independently frozen before execution. Qualify complete actual Master
Send -> two-station Start/Ready -> original result/ACK -> close/reopen using real
production persistence and admitted RPC. Check unchanged ingredient/job/payment
identities, untouched other portions, stale/concurrent/duplicate requests,
source/audience withdrawal and commit-before-lost-reply recovery separately.
Controlled ports/codecs and compilation are bounded support, not native authority,
stock effects or whole-workflow qualification. Required non-device integration
remains #59 with genuine native composition #55/#56/#57. Deferred runtime is #63;
owner acceptance is #61. Central implementation and verification remain held.
