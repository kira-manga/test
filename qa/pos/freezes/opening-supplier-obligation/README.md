# Opening supplier-obligation acceptance — frozen v1

Requirements-derived cases and synthetic documentary fixtures, frozen before
execution on 30 October 2026. The inputs and expected outcomes are immutable.

- [22 cases](cases-v1.md), including exact amounts, source documents, denied
  operations, retries/concurrency, restart, offline, recovery and platform variants.
- [Synthetic fixtures](fixtures-v1.json): A **1,250.75 EGP**, B **552.70 EGP**,
  C **996.55 EGP**; combined **2,800.00 EGP**. These are expected values, not
  observed application results.
- [Unresolved public bindings](bindings-v1.md).
- [Ten broader retained obligations](additional-obligations-v1.md).

All whole cases and broader obligations remain **NOT_RUN**. A passing bounded
codec or presentation assertion does not establish production persistence,
native history, current Master authorization, admitted RPC, or whole-case passage.
Concrete execution bindings and results belong in the linked traceability record;
they may not weaken the frozen expectations.

Owning development: [#18](https://github.com/ukkera/kmp-apps/issues/18),
[#51](https://github.com/ukkera/kmp-apps/issues/51). Independent automation:
[#42](https://github.com/ukkera/kmp-apps/issues/42),
[#59](https://github.com/ukkera/kmp-apps/issues/59). Manual acceptance is separate
in [#61](https://github.com/ukkera/kmp-apps/issues/61); central remains held.
