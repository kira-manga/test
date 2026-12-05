# Original SDK serialization and provider dependencies

**29 October 2026 — source-integrated and reviewed; SDK qualification incomplete.**
Owning work: [#48](https://github.com/ukkera/kmp-apps/issues/48) →
[#16](https://github.com/ukkera/kmp-apps/issues/16) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).

The original core JVM compiler-input gate now also binds both serialization
JSON/core root/JVM pairs and the regular serialization BOM at 1.11.0, plus
Bouncy Castle `bcprov-jdk18on:1.85.2`. Exact source metadata, physical selected
variants, complete outgoing dependencies and original checksum-admitted child
JARs must agree at all four existing compiler/deferred-enumeration snapshots.
Both accepting publication/loading gates remain mandatory.

The serialization BOM retains all 15 original constraints: four join locked
components and eleven remain explicit pending declarations. Requested stdlib
2.3.20 remains distinct from the original selected 2.4.20. The provider is bound
only as its original namespace-free, dependency-free, explicit-jar POM/node/JAR;
this does not supply the remaining cryptography parents' declaration authority.

Separate source/security review found no blocking issue in the complete delta.
The **Groovy source parse/conversion passed** on the exact integrated observer;
its body was not evaluated or type-compiled. The prior Python AST pass applies
to the exact unchanged collector bytes and was not rerun. [Exact source and
results](EVIDENCE.json).

**15 of 24** original core locked components have source bindings; the remaining
nine cryptography components and other consumers/project/local/native byte
obligations remain incomplete. This is an inventory, not completion progress.
Matcher/getter/lifecycle/process/SDK/RPC behavior is **NOT_RUN**, and a genuine
positive original-caller fixture and accepted SDK receipt remain absent.

[The supplementary original-fixture candidate](../../designs/sdk-original-inputs-v1/README.md)
and [role-scope clarification](../../designs/sdk-original-inputs-v1/clarification-0.1.1-candidate.md)
remain **UNFROZEN / NOT_RUN** pending exact public original caller, inventory,
byte and finalization/negative-fixture inputs. No synthetic control was changed.

[The preceding IO checkpoint](../sdk-io-dependencies-20261029/README.md) and
[the earlier 40 PASS / 1 FAIL synthetic result](../sdk-coroutines-selection-20261029/README.md)
remain source-specific history. Neither verifies this increment or complete
acceptance. No SDK operation was replayed. Central work remains held.
