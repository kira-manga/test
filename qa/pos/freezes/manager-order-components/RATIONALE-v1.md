# Recorded pricing component presentation — independent v1 rationale

This supplement freezes eight focused observable cases for the read-only manager
retail target review prerequisite in #25 / LF-ORDER-02 / OWN-06. It supplements
the assigned immutable presentation v2 specifications and payable-summary v3
values. It does not change their inputs, expected results, full-quote obligations
or integration limits. No application was executed during this design.

## Derivation from permitted behavior

The presentation contract's **Observable behavior** requires actual recorded
quote/line quantities and values, no fresh repricing or substituted catalog labels,
read-only nonselectable content, preserved durable originals, and credential and
cancellation guards. The Master review contract's **Public behavior** preserves
actual source/stock-profile bindings and original quote components, rejects
incomplete/incompatible sources, and prohibits business writes. The assigned
component scope identifies the supplied observable fields and four supported
kinds. The resulting oracle is exact preservation of every supplied supported
entry's kind, key, optional IDs, posted amount and category facts together.

The oracle checks accessible facts and occurrence multiplicity. Several entries
with the same kind or amount may have distinct keys, categories or bindings;
totals alone cannot replace them. The specification does not impose a component
card, field order, simultaneous visibility, list ordering or rendering algorithm.
The singleton contract counts the order-level target summary. All supplied
supported portions and components must remain accessible under that one target.

The original operational specification section 10 requires separate stored
net/tax/gross and explicit applicable charges, and separates tax inclusion from
category/rate. The original domain blueprint section 2.1 requires exact posted
values and retained allocations; its OrderPortion/PriceSnapshot group preserves
original identity and pinned quote facts. TAX-03, TAX-05 and TAX-06 supply the
snapshot, payable/discount and charge context. Q-UX-01/02 require English/Arabic
meaning parity and unchanged amount interpretation in RTL/LTR. The bilingual
examples state required meanings, not mandatory translation strings.

## Independent monetary derivation

Legacy shirt net is `2 × 12000 − 1500 = 22500` minor units; original 14% posted
tax is `3150`, and line payable is `25650`. Scarf net is `7500`, tax is `1050`,
and payable is `8550`. Summing the original lines gives net `30000`, tax `4200`
and payable `34200`. The unchanged pre-discount merchandise subtotal is `31500`;
its original pre-discount tax is `4410`. Before-discount payable is therefore
`35910`, and payable reduction is `35910 − 34200 = 1710`. Merchandise-net
discount remains `1500`, with distinct tax reduction `210`. A net discount of
`1500` cannot be relabeled as the payable reduction of `1710`.

Normalized fabric net is `1.250 × 8000 = 10000`, tax is `1400`, and payable is
`11400`. Belt net is `2 × 4500 = 9000`, tax is `1260`, and payable is `10260`.
Totals are net `19000`, tax `2660` and payable `21660`. There is no discount or
original charge, so before-discount payable is `21660` and advertised reduction
is zero. Fully recorded collection leaves remaining due zero; original exact
payable and component amounts remain unchanged.

The original many-portions fixture contains exactly 31 supported portions. Each
is net `1000`, tax `140` and payable `1140`, totaling net `31000`, tax `4340` and
payable `35340`. All 31 original identities and values remain required. This
fixture does not establish exactly two recorded components per portion or a
maximum component count.

These calculations use only the frozen original illustrative 14% and zero-charge
facts. They validate the independent oracle; production presentation must display
recorded postings without applying a current rate or reconstructing a quote.
The payable-summary supplement's exact three mappings remain unchanged.

## Explicit unresolved bindings

The legacy and normalized base semantic fixtures do not give concrete component
keys, portion/charge IDs or category codes. A tax-basis description or SKU does
not establish those identities. The equality oracle is frozen, but actual valid
public-response inputs must be bound and frozen before application execution.
No new category code, metadata field, identifier default or public schema is
invented. The two base examples are not proof of a particular component allocation
schema.

All three numeric fixtures state zero original charges. Their totals do not
establish charge entry counts or a nonzero CHARGE_NET/CHARGE_TAX fixture. Exact
preservation applies to any valid supplied charge entry, including a valid
supplied zero entry; nonzero charge numeric inputs remain unbound. The optional
ID and multiple-category matrix must use public-type-permitted combinations,
with concrete exact inputs frozen before execution.

The assigned contracts state a 2048-byte **input** bound, a singleton order target
and no continuation. They give no component-count or response-byte maximum.
The 31-portion fixture and original section 13 provisional workloads are not
response limits. The exact large-list boundary case is unbound rather than
assigned a guessed count. A later assigned behavior-only response-limit
clarification may establish a separately frozen boundary fixture.

## Preserved limits and no stronger completion claim

A supplied component list cannot replace full merchandise-net discounts or
required tax-component allocations. The original MP-v1-013 rejection of missing
required quote/line data remains: no partial private target content, success,
repair, fresh repricing or empty-result substitution. Genuine authorized absence
is a separate revision-zero-authorized result. Denial, unavailability, uncertainty,
retirement and cancellation remain failures/cancellation, with no private component
publication or business effects.

Read-only component content cannot enable owner routes, mutation forms, payment,
handoff, reassignment, command staging, client-journal writes, automatic pending
recovery or physical controls. Original operation/actor/session/reference facts
remain intact for separate recovery after leaving review. Review still explains
in both languages that it does not establish transfer eligibility and does not
supply creator, earlier collectors/custody or unresolved-payment facts.

The native/current-authority/admitted-RPC/installed-platform obligations in the
assigned cases remain unrun, as does the separate reason-bearing audited manager
transition for OWN-06. Controlled component replies and specification checks do
not verify those boundaries, physical devices or owner acceptance. Central work
remains held. Any correction keeps v1 and requires a separately independently
derived frozen version before execution.
