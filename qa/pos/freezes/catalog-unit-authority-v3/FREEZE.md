# Catalog unit authority — frozen v3

The five specification files are unchanged copies of independently specified
[candidate-v3](../../designs/catalog-unit-authority/README.md); the exact public
contract is included. [FREEZE.json](FREEZE.json) identifies these frozen inputs.
Candidate-relative documentation links refer to that original candidate directory.

This corrects v2’s mistaken numeric Revision wire assumption to the existing
canonical decimal JSON string contract. Numeric values and business/history
expectations are unchanged; no production serializer was changed. The former
[v2 freeze](../catalog-unit-authority-v2/FREEZE.md) remains unchanged and NOT_RUN.

Frozen before harness wiring/execution. All twelve whole groups and production,
platform and failure variants remain **NOT_RUN**. Bounded value/codec/history
assertions cannot establish genuine native custody, persisted activation, RPC,
concurrency or restart. The wider catalog/receiving/sales requirements remain
required in #17; owner acceptance is separate in #61; central work remains held.
