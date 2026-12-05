# Original core SDK dependency binding — 29 October 2026

**Source-reviewed increment; SDK/RPC qualification incomplete.**
[#48](https://github.com/ukkera/kmp-apps/issues/48) →
[#16](https://github.com/ukkera/kmp-apps/issues/16) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).
[Exact source and results](EVIDENCE.json).

## Implemented

The existing original core JVM compiler-input gate now also binds these three
dependencies, without weakening the original coroutines root/child checks:

- Kotlin stdlib 2.4.20: complete original Gradle metadata, the original POM's
  metadata-preference marker, dependencies, all constraints and the compiler JAR.
- JetBrains annotations 23.0.0: original POM-derived compile variant and JAR.
- Coroutines BOM 1.11.0: complete original dependency-management POM, regular
  platform capability and absence of a compiler artifact.

The four existing snapshots retain complete selected variants and outgoing edges.
Descriptor, selector, capability, original lock, default-artifact and compiler-file
joins must agree. Pending constraints remain in the derived result even when the
original compile graph has no selected target. Unsupported metadata or ambiguous
inputs refuse; no generic Maven evaluator or guessed variant is introduced.

Both initial publication and later loading retain the same mandatory gate. The
unaccepted selection-record protocol is versioned separately; source and
instrumentation pins, persisted SDK identities and acceptance flags are unchanged.

## Review and actual verification

- Separate source review found no blocking finding in the exact two-file change.
  Original descriptor/JAR checksums and pinned Gradle POM/constraint semantics were
  checked against retained original inputs. This was not producer execution.
- Python AST parsing and Groovy source parse/conversion **passed**. Source hashes
  matched before and after. Neither check executed the matcher or observer body.
- New matcher, getter, lifecycle, process and SDK/RPC behavior: **NOT_RUN**.
  No application build or production integration result is claimed.

## Remaining development

Five of the original compile lock's 24 owners now have these source bindings;
**19 owners remain unbound**, as do other consumers and project/local/native
obligations. This inventory is not a completion percentage or evidence of an
accepted positive result. Genuine positive caller/descriptor fixtures, relevant
behavior tests and actual SDK qualification remain required.

The earlier [40 PASS / 1 FAIL / zero whole-case passes](../sdk-coroutines-selection-20261029/README.md)
belong only to their recorded source revision. They were not rerun or credited to
this change. The ACCEPT fixture lacks the original caller; three matching
rejections reach that earlier guard rather than their intended checks.

No accepted SDK receipt, completed Feature or owner-ready build is established.
Central implementation and verification remain held.
