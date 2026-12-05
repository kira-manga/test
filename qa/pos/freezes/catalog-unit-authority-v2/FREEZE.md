# Catalog unit authority — frozen v2

The five specification files are unchanged copies of the independently specified
[candidate-v2](../../designs/catalog-unit-authority/README.md). Their identities and
the clarified public contract are recorded in [FREEZE.json](FREEZE.json).
SKU codes are plain strings; nested unit Codes retain their separate exact format.
Numeric, historical and business expectations have not changed.

Expectations were frozen before harness wiring or execution. Candidate-relative
documentation links should be read in the linked original candidate directory.
All twelve whole groups and production/platform/failure variants are **NOT_RUN**.
A separate bounded execution record must identify assertions actually exercised;
it must not claim native history, activation, persistence/RPC or restart from
value/codec/isolated tests. The wider #17 obligations remain required.

Owner manual acceptance is separate in #61. Central work remains held.
