# Employee-policy authoring — frozen v1

The independently derived cases, fixtures, assertions and expected results are
frozen unchanged before harness wiring or execution. [Original design](DESIGN.md)
retains its candidate wording as history; [FREEZE.json](FREEZE.json) establishes
this immutable specification version. All outcome slots start **NOT RUN**.

45 focused groups / 174 named vectors: 26 controlled groups / 113 vectors,
14 genuine production groups / 56 vectors, and five separate owner-platform
groups / five vectors. These are design counts, not passing tests. Driver,
network, fault and platform subruns remain separately required.

- [Cases](cases.md) · [case index](case-index.json) · [fixtures](fixtures.json)
- [Requirement mapping](requirement-map.md) · [execution bindings](bindings.md)
- [Initial outcome slots](outcome-slots.json)

Controlled behavior does not establish current Master authority, native custody,
SQLite persistence, admitted RPC or restart. Missing/unrepresentable bindings
remain explicit; do not alter expected outcomes to match the implementation.
Owner/device acceptance is separate from required automated integration.
Original requirements and all 141 scenarios remain authoritative; central work
remains held.
