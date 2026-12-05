# Frozen cases — retail-order-rpc-workflow-v1

All cases are **NOT RUN**. Fixtures reset independently. Fixture IDs and exact
amounts/revisions are in `fixtures.json`; source IDs/sections are in `README.md`.
Bindings enumerate layers, variants and original scenario/Q-gate subsets.

For every refused operation assert zero order mutation, zero stock/reservation/
issue change, zero collection/cash/paid-sale change, no new successful original
result and no unauthorized record/field disclosure. A safe refusal audit is allowed
and retains the authentic actor; it is not a successful quote mutation. Never infer
business success from a transport code, callback, ACK or SDK Receipt.

## RO-S-01 — closed selection and action set [SUPPORT]

Sources: R, Fixed selection and exact existing formats; D §§5.1–5.2, 6;
A OWN-03/TAX-07/CFG-06. Fixture: `F-RETAIL`, `F-CLOSED`.

Use each fixed route. Read by exact SKU-A ID and its leading-zero barcode: both
return SKU-A only with catalog permission. Page size 1 returns at most one permitted
SKU; following the existing scoped cursor gives the two seeded SKUs exactly once,
without unrelated configuration or private fields. Own list/detail returns only the
owner's quote; a catalog-only identity gets SKU discovery and no order access.

Probe the listed excluded read families directly, a request-selected other profile,
an unknown selector and every installed shared-key action outside the four admitted
create/replace actions. Each refuses without a widened dispatch or disclosure.
Only the installed legacy Create/ReplaceUnlocked and normalized
CreateOrder/ReplaceUnlockedOrder are eligible. Eligibility still requires current
authority and valid inputs; it never grants collection/handoff access. Existing
wire/page/physical-recording limits and unsupported-over-limit refusals remain intact.

## RO-S-02 — exact bearer ownership [SUPPORT]

Sources: B, all; D §§5.1–5.2; Q Q-SEC-07. Fixture: `F-BEARER`.

For Read, Execute and Lookup, construct a request from the exact frozen 52-byte
probe. Overwrite the caller's source buffer with 52 zero bytes. The captured request
still contains the original 52 bytes byte-for-byte. A 51-byte and a 53-byte bearer
each refuse before protected dispatch, with no padding, truncation or length
reinterpretation. The inert probe proves length/copy only and is not authenticated
authority. Production cases use credentials issued to synthetic local accounts.

## RO-S-03 — explicit installed writer; no fallback [SUPPORT]

Sources: R, Fixed selection and exact existing formats; D §10.
Fixtures: `F-PROFILE`, `CREATE-INPUT`.

For an explicit supported installed legacy discriminator, prepare only the installed
legacy Create; for the explicit supported normalized discriminator, prepare only
the installed normalized CreateOrder. An absent or unknown discriminator, an
unavailable advertised profile read or a missing required installed writer blocks
fresh mutation dispatch. Expected dispatch count is 0 and no alternative legacy
stock interpretation is attempted. An advertised-read failure does not become a
fallback even when a legacy writer exists.

An already retained original remains its exact saved command/version/body B when
the fresh profile read is unavailable or has progressed. Recovery does not issue a
new profile read, rewrite B, select another writer or prepare a fresh mutation.

## RO-S-04 — exact quote create/replace, honest effects [SUPPORT]

Sources: R, Current authority and honest effects; O §§3, 5, 8, 10;
D §§2.1, 4.3–4.4, 5.2; A TAX-04/STK-05. Fixtures: `F-RETAIL`.

Stage `CREATE-INPUT` without dispatch, then explicitly Submit. For each admitted
carrier family, a valid original create yields order revision 1, quantities 2 each
and 0.250 kg, net 2250, tax 315 and quoted gross 2565 EGP minor units. It produces
one original order mutation attributed to the owner and originating Client.

With catalog 7 unchanged, replace the complete unlocked selection using
`REPLACE-INPUT` and expected order revision 1. Result: revision 2, quantities 1 each
and 0.500 kg, net 1500, tax 210 and quote 1710. It does not append the old selection.
Stock remains SKU-A 5 each, SKU-B 1.000 kg, reservations/issues 0. Drawer remains
3000, collections/cash movements/revenue 0 and paid-sale count 0 after both commands.
Quote totals must never be labeled paid-sale success.

## RO-S-05 — stale/invalid source and unrepresentable edits [SUPPORT]

Sources: R, Fixed selection and Current authority; O §§3, 5, 8;
C §§3, 6; D §§2.1–2.2, 4.3–4.4, 5.4; A STK-05/CAT-01/CAT-03/TAX-01/03.
Fixtures: `F-RETAIL`, `F-REFUSALS`, `F-COMPLEX`.

Independently submit each explicit invalid input: quantity 0 or -1 on a retained
line; 0.0001 kg against allowed scale 3; incompatible unit; inactive/non-retail-route
SKU; a source belonging to another company; expected order revision 0 against 1;
or catalog/source 7/price 5 after actual activation of catalog 8/price 6. Each
refuses with its typed validation, scope or stale-state reason and no partial effect.
For stale source, client price 0.01, future timestamp and claimed grant do not
substitute for current Master validation. The quote stays revision 1/gross 2565.

The complex own unlocked quote has revision 4, two units, gross 2280, an explicit
variant, zero-price modifier and two one-unit portion identities. Attempt a flat
replacement that cannot retain, independently, the variant, modifier or split
identities. The destructive edit is refused; all original identities/quantities/
snapshot fields and revision 4 remain intact. The base-unit editor cannot silently
flatten, erase or invent a representable order.

## RO-S-06 — current Master access at every boundary [SUPPORT]

Sources: M, all; R, Current authority and Original result; O §2;
D §§2.2, 5.1–5.4, 6; A OWN-01/02/03/TAX-07/CFG-05/06.
Fixtures: `F-AUTHORITY`, `F-RETAIL`.

Probe protected own-order Read, Execute and original Lookup independently using
another owner, wrong branch/company/organization, unadmitted/retired device,
expired/revoked session, disabled employee, current explicit deny and catalog-only
permission. Each refuses without order/result leakage or mutation. Possession of
the ID, connection, old bearer/grant, missed-notification state or claimed UI role
does not satisfy current Master authority. Catalog permission alone remains limited
to permitted SKU discovery.

Revoke mutation/read access after Stage and before the authoritative commit cut:
Submit refuses and quote remains revision 1/gross 2565. Revoke original-result
recovery access: Lookup discloses no original. Independently retained committed
results remain durable. A fresh authenticated session with an explicit currently
allowed original recovery grant may retrieve the original; it gets no general new
order-mutation permission and never changes historical actor/device attribution.

## RO-S-07 — canonical original, separate Stage/Submit, unknown audience [SUPPORT]

Sources: R, Current authority and Original result; D §§2.1, 5.1–5.3, 7, 10;
A REL-03/04/08 and the original-identity subset of OWN-02/UX-06.
Fixtures: `ORIGINAL-CREATE`, `ORIGINAL-REPLACE`, `F-INTENT`.

Stage retains original actor, device, branch, installed command key/version,
operation, target/source references and canonical body B before any Execute.
Stage alone dispatches 0 mutations. Submit dispatches the retained original once.
Change the draft afterwards, lose the reply, navigate Back, revoke access or recreate
the Client: the retained original still has identical identity and exact B. These
events do not automatically dispatch, rekey or reprice it.

Duplicate delivery of identical O-CREATE/B to the authoritative boundary yields
the same original order/revision 1/gross 2565, not a second mutation. Reuse O-CREATE
with the changed selection (1 each/0.250 kg), actor or branch refuses as payload
conflict or current access denial. The first original stays intact. A new connection
incarnation/fresh permitted bearer does not change canonical business identity.

While O-REPLACE is the selected in-flight audience, an old terminal reply for
O-CREATE cannot become O-REPLACE's result or acknowledge O-REPLACE. Retain/recover
O-CREATE independently under its current permitted recovery route. No prior audience
callback can attach to a replacement original.

## RO-S-08 — typed terminal validation before remembrance/ACK [SUPPORT]

Sources: R, Original result and recovery; D §§5.1–5.4;
Q Q-SEC-07/Q-RES-02. Fixtures: `F-TERMINAL`.

For the authentic original applied-create terminal, validate its original
association and create-quote type: order 1/revision 1/gross 2565. Durably remember
that exact original before a matching application ACK. The applied-replace terminal
belongs only to its original and describes order 1/revision 2/gross 1710.

Independently corrupt original operation, body association, original actor/device/
branch/key/version, order resource, outcome shape or the create/replace outcome
type. Include a paid-sale payload on the quote action and a bare transport-success
signal. Each yields no validated successful remembrance and 0 matching application
ACKs. The in-flight original remains recoverable; no quote/money/stock success is
invented. A valid typed rejection remains a rejection with no business effects.
Unavailable/nonterminal/transport unknown states retain uncertainty. Neither may
be promoted to paid-sale or an applied quote by an SDK Receipt or callback.

## RO-S-09 — original lookup and independent result retention [SUPPORT]

Sources: R, Original result and recovery; M, all;
D §§5.1–5.3, 7, 10; A REL-04/08 and acknowledgement subset CFG-07.
Fixtures: `F-PROGRESSED`, `F-ACK`.

With order now revision 2/gross 1710 and catalog 8 active, use an authentic retained
O-CREATE/B with fresh current original recovery access. Lookup returns the original
create quote revision 1/net 2250/tax 315/gross 2565 and original actor/device. It
does not return the current revision 2 quote, calculate the hypothetical repriced
original gross 5130, query a fresh storage profile or prepare an Execute. A transient
not-recorded/in-progress/unknown observation does not become a durable final absence
while the original can still commit, and never causes an automatic reinvocation.

Application ACK for O-CREATE and SDK Receipt are separate observations. Duplicating,
losing or mismatching either cannot erase O-CREATE's durable result/quote/history,
erase O-REPLACE, issue stock or create money. ACK of O-CREATE cannot acknowledge
O-REPLACE. A client-journal ACK alone supplies no evidence about official SDK
durable-acceptance-before-Receipt integration.

## RO-P-01 — complete original native quote workflow [WHOLE_PRODUCTION_L3]

Sources: R, all; U, genuine production verification; Q §§3–5, 7, 9, 16.
Fixtures: `F-RETAIL`, authenticated local synthetic provisioning.

Use the actual original native Master, selected admitted Client, fixed profile/
routes, real RPC, installed discriminator/writer and production database. Perform
RO-S-01's admitted SKU/own reads, Stage then Submit CREATE-INPUT, own detail, and
Stage then Submit REPLACE-INPUT. Assert the exact RO-S-04 quantities/totals/revisions
and unchanged stock/money from independent durable reads on a new connection.
Observe one original quote/result/audit/outbox association for each successful
command, authentic actor/device/branch and typed results. Repeat same delivered
original at the Master without a new application operation: still one mutation.

Direct disallowed selector/action and another cashier's list/detail/edit/lookup
must refuse through real admitted RPC, not only disabled controls. Close/reopen
the durable services and read again: current quote revision 2/gross 1710 plus both
original results remain. Run with WAN/central/standby unavailable as well as healthy
LAN. No central substitute is part of the fixture. Record platform, minimum OS,
official SDK version and actual driver; controlled ports do not qualify this case.

## RO-P-02 — authoritative revision/revocation cut [WHOLE_PRODUCTION_L3]

Sources: M, all; R, Current authority; Q Q-RES-01/Q-SEC-06/Q-DB-03;
A OWN-03 and local-authority subset CFG-05. Fixtures: `F-RACE`.

Use two real admitted Clients with the same authorized owner and order revision 1.
Release the two retained replace originals at an explicit barrier: one selects
1 each/0.500 kg, the other 3 each/0.250 kg, both expecting revision 1. Exactly one
commits revision 2: respectively gross 1710 or 3705. The other gets a stale-order
refusal. No revision 3, combined selection, partial quote, extra successful result,
stock reservation/issue or money effect is permitted.

Reset. Order an actual Master permission/session revocation against the mutation
commit cut. If revocation is activated first, replacement refuses and quote stays
revision 1/gross 2565. If mutation commits first, one revision 2/gross 1710 result
persists; activated revocation prevents subsequent protected read/mutation/lookup
without an independently current recovery grant. Both serialized outcomes preserve
original actors and zero stock/money deltas. A disconnected Client that misses the
notification receives no special authority on reconnection. Also activate catalog
8 before a staged source-7 replacement: refuse with original revision 1/gross 2565.

Observe actual durable result/audit/outbox and safe refusals on reopen. Save the
barrier/cut ordering. A pre-check or mocked revocation signal cannot qualify the cut.

## RO-P-03 — durable unknown recovery and official ACK/Receipt boundary [WHOLE_PRODUCTION_L3]

Sources: R, Original result and Verification boundaries; D §§5.2–5.3, 7, 10;
Q Q-DB-03/04/06/Q-RES-02/09/Q-SEC-09; A REL-03/04/10 and original-identity subset UX-06.
Fixtures: `F-RETAIL`, `F-PROGRESSED`, `F-ACK`.

Inject loss after actual O-CREATE commit and before terminal Client delivery.
Terminate/reopen the real Master and Client, reauthenticate without resurrecting
the old bearer, progress the quote to revision 2 and activate catalog 8 using valid
independent fixture operations. Recover O-CREATE by Lookup with the retained
canonical original and current original-resource grant. Expected original remains
revision 1/gross 2565, not current 1710 or repriced 5130; there is no recovery Execute,
new operation ID, new profile read, repeated quote mutation or stock/money effect.
Private UI changes never attribute it to the next user. Read quote/result/audit/
outbox from a genuinely reopened durable store and verify exact original identity.

Separately terminate the Client before/after durable accepted-result remembrance
and lose/duplicate its application ACK. Qualify the official SDK terminal-Receipt
boundary using the actual native/RPC integration: validated exact original durable
application acceptance precedes terminal Receipt; reopening retains the accepted
original and independent Master business evidence. A mismatched terminal/ACK or late
old audience reply must obey RO-S-08/09. SDK Receipt cannot substitute for the ACK
and neither can delete either original's durable business evidence.

If the official API cannot establish that ordering, record the dependent boundary
unqualified with P2pKit #543; do not replace it with a client-journal ACK, fabricate a
Receipt or relabel missing integration as pending device testing. Run records keep
earlier recovery observations distinct from the unqualified case as a whole.

For an actual before-commit storage failure/termination variant, no successful
quote/result is reported and reopening contains no order mutation; if the real cut
is uncertain, preserve uncertainty and use original Lookup. Actual hardware power
loss/OS lifecycle remains separate L6 evidence. All branches retain zero financial
and stock deltas because this attachment has no collection/fulfillment effects.
