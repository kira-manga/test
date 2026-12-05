# Superseded zero-access renewal harness

These four unchanged sources preserve the executed version-1 harness outside the
application test source sets. The initial selected run produced **86 passing methods
and one failure**, including a failure in `LZA-C02`: expected `Current`, observed
`Unavailable` after supplying the same issued authentication-session identity.

[Frozen v1](../../../designs/local-session-zero-access-v1/FREEZE.json) remains
unchanged. [Frozen v2](../../../designs/local-session-zero-access-v2/FREEZE.json)
separately corrects the renewal oracle against the preexisting public contract:
successful refresh rotates both credentials and the issued identity while retaining
the original work deadline and authorized lineage. Six other complete cases and all
original business fixture records are unchanged.

The active harness uses the version-2 specification. This explicit replacement does
not relabel the prior failure, disable a still-current test, or establish genuine
Master/persistence/RPC lineage. See the [run evidence](../EVIDENCE.json).
