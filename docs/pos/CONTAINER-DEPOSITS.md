# Receipt-linked container deposits

Implementation owner: [#82](https://github.com/ukkera/kmp-apps/issues/82), under
[#27](https://github.com/ukkera/kmp-apps/issues/27). Original requirement:
LF-CAT-11 and frozen scenario CAT-10 in
[the original acceptance scenarios](original-handoff/POS_ACCEPTANCE_SCENARIOS.md).

The bounded #82 Master store/source implementation is complete at `91fd8c2e340fdfe846764914a2eb7baf4114f04f`.
All seven preserved store methods passed through the genuine native SKU/unit
publication ceremony, authenticated commands and file-backed SQLite; required
regressions and desktop/Android compilation passed. These are self-authored
supporting checks, NOT independent whole CAT-10 or owner acceptance.
[Review, exact results, retained failures and limits](checkpoints/2026-11-15-container-deposits-store-verification.md).

`sales.deposit.write` v1 collects and refunds a deposit against a finalized,
normalized retail sale portion. The Master derives the sold quantity and exact
signed SKU publication from the original sale. It verifies the immutable
publication and its retained original installer; current catalog terms cannot
replace either signed terms or signed absence. Deposit-only SKUs do not create
return-policy captures. Legacy quote creation refuses deposit-bearing SKUs.

Collection requires current `CASH_MOVE` authority bound to the open collecting
session and revision. Refund requires current `REFUND_RECORD` authority bound to
the deposit and revision, plus ownership of the open refunding session. Both
execute through the existing serialized Master authorization and commit path.
Known missing or untrusted original-publication content defers without a business
write or retained result. The unavailable prepared restriction cannot evaluate a
financial mutation; unexpected storage/custody failures keep their existing
uncertainty handling. The default terms source supplies no entitlement.

Each sold portion permits one deposit. Collection cannot exceed the whole sold
quantity. Partial refunds consume only returned containers; duplicate identities,
stale revisions, exhausted entitlement and insufficient available drawer cash
refuse. Entitlement, cash session, cash movement and identity claims commit
atomically with the retained result. Same-operation retries recover the existing
result. Collection adds `payIns` and expected cash; refund adds `payOuts` and
subtracts expected cash. These are deposit liability movements, never sales
revenue or spendable customer credit.

`sales.deposit.read` v1 supports lookup by deposit and paged lookup by sale.
Sale queries return one complete deposit per page, ordered by deposit ID. Pass
`nextAfter` as `afterDepositId` until it is null. Retained collect/refund originals
are joined before an existing entitlement is disclosed or refunded.

The signed SKU extension `containerDeposit` contains positive EGP amount per
container, liability mapping ID and tax category ID. Omitted extensions preserve
existing canonical publication bytes. V1 supports sellable, quantity-tracked
RETAIL SKUs with quantity scale zero. Limits are 100,000 containers per deposit,
256 deposits per sale and 64 refund records per deposit; reaching a capacity
limit refuses rather than dropping history.

Gateway actions, publication forms, labels, reports and cash-close presentation
remain [#83](https://github.com/ukkera/kmp-apps/issues/83). Native restart-history
producers remain [#86](https://github.com/ukkera/kmp-apps/issues/86); no deposit
cold-restart qualification is claimed. Container stock movement and fiscal/legal
mapping approval are separate. Owner/device acceptance remains #61/#63.
