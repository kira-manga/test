# Carrier fixture correction — version 2.0

The [public carrier supplement](../../contracts/local-business-rpc-request-carrier.md)
clarifies that the existing version-1 Read, Execute and Lookup carrier accepts
exactly **52 bytes** and owns an exact byte-for-byte copy. It rejects unsupported
lengths. This is the requirement basis for this correction; no application source,
implementation algorithm or production fix is used to define the expectation.

Version 1.0 chose 32-byte synthetic vectors without that carrier requirement.
Those fixtures are unbindable to the supported typed carrier and establish no
passing typed-request result. Its five files, source/contract hashes and all
99 NOT RUN results remain preserved in the original directory. No application
execution or passing result is claimed for either version.

Version 2.0 independently specifies fresh supported vectors: caller A is 52
bytes of 0x41, caller B is 52 bytes of 0x42, caller A's mutation is 52 bytes of
0x43, and every cleared witnessed owned copy is 52 zero bytes. Every copy,
held-borrow content and wipe assertion covers all 52 positions. There is no
runtime padding, truncation, prefix slicing, reinterpretation or test-only
production path. Synthetic carrier bytes do not confer authentication.

The 15 templates and 99 logical cases retain their original ownership,
claim/refusal, cancellation, capacity, expiry and shutdown expectations. They
use the same IDs qualified by freeze version 2.0. In particular, BRC-011's
all-unclaimed initial census still requires 256 retained requests to become
terminal/incomplete while all accepted borrows remain held; shutdown remains
pending and all 52-byte borrowed copies remain intact. Returning and clearing
each exact borrow is required before its retention can be released. No oracle
is weakened to accommodate implementation behavior.

Version 2.0 is NOT RUN. Genuine admitted RPC/native authority/persistence/restart
and installed-device/owner qualification remain separate NOT RUN groups. Only
document/fixture structure is validated at this freeze. Later execution must
record the binding, exact tested revision and actual results without replacing
the predecessor's records.
