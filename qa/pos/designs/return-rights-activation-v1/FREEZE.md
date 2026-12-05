# Return-rights activation design freeze

**FROZEN — version 1; application execution NOT_RUN at freeze.**

The delivered README, cases and fixtures are immutable acceptance inputs. Their
preparation-status wording is retained; this record establishes the freeze. No
case, input, assertion or expected outcome was changed. Specification corrections
require a separately versioned independent rationale.

35 cases, 141 named variants and five separate downstream obligations. Artifact
checks confirmed unique case/variant IDs, nine canonical definition/signing/envelope
goldens, 15 wire goldens, exact domain-prefixed digests and four independently
specified byte-boundary recipes. These are specification checks, not application
or native execution results.

| Specification | SHA-256 |
|---|---|
| [README.md](README.md) | `cd270a55a48a015b79a2122ba3381e479bb8311fa58f168d915a95059ae1a895` |
| [cases.md](cases.md) | `b29509cc681b0776b420ea00c3faf339931a04b3adcb37380c44231b11cac916` |
| [fixtures.json](fixtures.json) | `0ae81afc4fb2fab15e3cd7de5f463fdeaccec67e4d7f429227d6d9c2799a12f9` |

Format oracles containing a zero signature do not establish authentic trust,
activation or persisted history. Positive integration requires genuine native
signing, protected Master transactions, durable production storage and admitted
RPC. Unit/codec slices cannot pass whole runtime cases. Unknown/negative trust,
permission/commit races, restart, fault recovery, business effects, platform and
owner acceptance retain their separate obligations. Central work remains held.
