# Shared original-history startup

**29 October 2026 — reviewed extraction and compilation, not runtime acceptance.**
Scope: [#15](https://github.com/ukkera/kmp-apps/issues/15),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#56](https://github.com/ukkera/kmp-apps/issues/56) and
[#57](https://github.com/ukkera/kmp-apps/issues/57).
[Exact source and results](EVIDENCE.json).

## Implementation and review

`core/database` now owns the original startup selection in `commonMain`:
allocation checks, pending-original fencing, rollback-pager recovery, complete
read-only history traversal, actual read close and native reobservation, then
hold, explicit acknowledgement recovery or existing opaque Room admission.
The shared selection does not acquire a native driver or open a database.

Android maps that selection to its existing API and native opener. Separate
source review confirmed unchanged Android signatures and result types, a
byte-identical native opening/cleanup body, identical first-open checks, and
equivalent moved workflow apart from result-type/return substitutions.
No blocking source finding remained in this bounded extraction.

Pending recovery still fences before reading; acknowledgement remains explicit;
neither recovery path grants RUN or opens Room before acknowledgement. There is
no new trust callback, schema migration, accepting fallback or public authority
constructor. The existing native owner remains mandatory.

## Actual verification

| Check | Result | Limit |
|---|---|---|
| `:core:database:compileKotlinJvm` | Executed successfully | Shared/JVM source compilation only |
| `:core:database:compileAndroidMain` | Executed successfully | Android source compilation only |
| Before/after source snapshots | Matched | Dependency-cache/toolchain bytes were not comprehensively fingerprinted |

No new unit, native startup, persistence, restart, RPC or complete acceptance case
ran for this extraction. Earlier protected-storage regression passes are separate
evidence and do not verify this startup change.

## Remaining integration

JVM still lacks genuine original native custody/history controllers and the bound
Room-driver composition. Its deliberate legacy-profile guard remains unchanged;
changing a schema constant cannot supply authority. Apple requires actual native
storage/key/lifecycle composition and separate compilation/runtime verification.
General command history and interrupted startup/recovery remain under #51/#59.

No Feature is development-complete and no owner-ready build is established by
this checkpoint. Owner acceptance is separate in #61; central implementation and
verification remain held.
