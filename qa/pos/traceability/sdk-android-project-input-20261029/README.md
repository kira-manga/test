# Original SDK Android project compiler input

**29 October 2026 — integrated and source-reviewed; behavior unverified.**
Tracking: [#48](https://github.com/ukkera/kmp-apps/issues/48) →
[#16](https://github.com/ukkera/kmp-apps/issues/16) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).

The compiler-input gate now binds the original Android caller's `:p2p-core`
project compile JAR. It checks the public component CLASSES_JAR selection,
outgoing variant/artifact, compiler and bundle task dependencies, output
identities, and complete compiler-directory/JAR member-byte correspondence.
Compiler libraries include the selected component files and SDK boot files;
raw dependency-configuration equality cannot replace that input set.

The collector authenticates boot and Gradle API files against the exact immutable
same-run request, captured root paths and FILE rosters before both accepting
observer boundaries. Separate source review rejected the earlier correction for
missing request-root authority, then accepted the corrected source. All four
snapshots, both accepting boundaries and the existing 24 original core component
bindings remain mandatory.

Python AST parsing and Groovy 4.0.32 parse/conversion passed on the exact integrated
files. The observer body was not evaluated or type-compiled. These checks do not
establish compiler, producer, matcher, public-getter or RPC behavior.
[Exact source hashes and results](EVIDENCE.json).

Genuine positive/negative original fixtures, PUB-ORIG-01–04 public-finalization
bindings, other required Android/module/consumer/project/local/native inputs and
actual SDK/RPC qualification remain incomplete or NOT_RUN. There is no accepted
SDK receipt or development completion. Earlier syntax and synthetic failures
retain their original source boundaries; no consumed operation was replayed.

[Previous core dependency evidence](../sdk-cryptography-dependencies-20261029/README.md)
remains preserved. Owner acceptance is separate; central work remains held.
