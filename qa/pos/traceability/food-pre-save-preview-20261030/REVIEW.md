# Bounded source review

Review scope: new selection preview codec/read and its same-stock registration,
shared Create/Add parser extraction, endpoint read and pricing mapping, common
input/controller and localized panel. This is source review, not test execution
or native/RPC/application acceptance.

The parser extraction preserves fresh Create/Add bytes and original recovery
paths. The exact installed stock loan and current Master authorization are reused;
Add checks actual order/owner-index provenance and revision without treating prior
sent portions as this new unsent batch. Quotation occurs after authorization.
The endpoint creates no operation ID and does not stage/execute a command.
Mapping verifies exact request/selection binding and engine-posted reconciliation;
it does not invent price, rounding or fixed-charge allocation.

UI review identified and corrected two lifetime defects: menu refresh must clear
old confirmation while preserving compatible input, and observed lifecycle
interruption must invalidate an in-flight preview rather than merely hide it.
The final input guard, net/tax/inclusion presentation and ACTIVE-bound button
enablement were separately reread and accepted at source level.
Current company capability authority and genuine native integration remain outside
this accepted bounded source scope and must not be inferred from it.

Initial harness review identified a currency-denomination binding error. Frozen
minor-unit prices must be converted exactly to the UnitPrice major-unit decimal
representation; self-consistent wrong controlled replies cannot qualify an oracle.
This is a harness correction, not a change to prices, business rules or production
rounding. Final bounded production source review found no additional blocker. The corrected bounded automation is recorded in README.md and RESULTS.csv;
complete Master/native/RPC acceptance remains unverified.

Gateway harness compilation review found an inaccessible internal serializer.
The corrected harness uses strict JSON and the same public DTO serializers,
without widening production APIs or test friendship. An exact-unit review found
that posted-Money conversion alone could conceal sub-minor drift. UI/store/gateway
now additionally compare the returned exact rational unit amount with the
unchanged frozen minor-unit amount divided by 100. Existing Money, tax and total
assertions are preserved. Separate source reread accepted both focused corrections.
