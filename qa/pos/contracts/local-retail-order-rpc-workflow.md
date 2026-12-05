# Local retail order RPC workflow

Scope: #25, #49 and #50. Connect the existing shared retail item picker,
unlocked quoted order editor, own-order browser and original result recovery to
the actual original Master/selected Client. An unlocked order is not a paid sale.
This scope does not add collection, payment, refund, handoff, reassignment, FOOD
preparation or a new catalog, pricing or inventory algorithm.

## Fixed selection and exact existing formats

Trusted composition selects immutable RETAIL_ORDERS and fixed
`pos.retail-order.{read,execute,lookup}/1` routes. Existing bounded v1 carriers,
NeverReinvoke, persisted identities and other profiles remain unchanged. A request
cannot select or widen its profile.

Read admits only existing SKU configuration selectors (including exact ID,
barcode and bounded pages) and own-order list/detail selectors. It does not admit
incoming handoff, manager review, cash, collection, paid-sale, customer receipt,
cost, report or other configuration selectors. SKU discovery retains its own
catalog permission; it does not grant order access or mutation authority.

Execute admits only existing legacy Create/ReplaceUnlocked and normalized
CreateOrder/ReplaceUnlockedOrder. Exclude every other action on those shared
command keys. The fresh editor uses the actual explicit order storage-profile
discriminator and installed writer; an unavailable advertised read cannot trigger
fallback, and absent profile information cannot be interpreted as legacy stock.
Saved originals retain their exact versions and bytes without a new profile read.

The editor changes the complete unlocked base-unit retail selection. It must not
erase variants, modifiers or portion splits that it cannot represent. Installed
SKU validity, unit/scale, activity/channel route, catalog revision, effective
price, tax and source lineage are validated by the actual Master, not client
prices, timestamps or permission hints. Existing bounds remain; do not expand
wire or physical recording budgets to accommodate this attachment.

## Current authority and honest effects

The Master independently validates current employee/session/device/policy and
exact resource/owner authority at protected read, mutation and result disclosure.
Stale client grants, missed notifications, a network connection or a known ID
never preserve authority. A stale revision or source refuses without changing
the order, stock or money. Creating or replacing an unlocked quote neither
reserves/issues stock nor collects payment or creates a paid sale.

The application retains the original actor/device/branch/key/body/operation before
dispatch. Stage and Submit are separate. Unknown outcomes, reply loss, navigation,
revocation and restart never rekey, rewrite or automatically repeat the operation.
Current ownership and permission checks remain independent of client presentation.

## Original result and recovery

Validate the terminal result's exact original association and typed outcome before
durable client remembrance or matching application acknowledgement. Applied
create/replace outcomes describe only that original order mutation; unavailable,
rejected, mismatched or transport outcomes cannot become paid-sale success.

Lookup uses the authentic retained original identity and canonical body, current
original-result recovery access and the original order resource. It must not
prepare a new mutation or reprice the original against progressed order/catalog
revisions. An old reply cannot attach to a replacement in-flight audience; fresh
authenticated recovery preserves the original business identity.

Application acknowledgement and SDK transport Receipt are separate. Neither
deletes independently durable business results/effects/history or another
original. P2pKit #543 tracks the official API gap for durable application acceptance
before terminal Receipt; this attachment must not bypass it or claim that a
client-journal acknowledgement satisfies that unfinished integration.

## Verification boundaries

Independently freeze relevant behavioral expectations before wiring tests. Use
focused selector, canonical body, installed-profile, immutable intent, typed
outcome, refusal and current-access tests as bounded supporting evidence. Genuine
production acceptance requires actual original native Master/Client, admitted
RPC, durable quote/result/audit/outbox and close/reopen recovery in #59. Controlled
ports and passing compilation alone do not qualify those observations.

Native composition #55/#56/#57 and P2pKit #543 remain genuine implementation
dependencies, not deferred device tests. Deferred installed tests belong in #63,
owner acceptance in #61. Central implementation and verification remain held.
