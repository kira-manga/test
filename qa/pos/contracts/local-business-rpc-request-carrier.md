# Existing version-1 business access carrier

Supplement to [request cleanup](local-business-rpc-request-cleanup.md) for
#49/#50. This clarifies an existing carrier requirement; it changes no protocol,
credential format, authorization or cleanup rule.

Each Read, Execute and Lookup request captures an access bearer of **exactly
52 bytes**. The request owns a byte-for-byte copy; it does not expand, pad,
truncate or reinterpret a shorter synthetic input. Unsupported bearer lengths
are rejected rather than accepted by a test-only production path.

Independent cleanup fixtures must use the supported carrier length and preserve
their full byte-for-byte copy/wipe assertions. A frozen fixture with a different
length is not a passing typed-request test. Preserve that version and its result;
document any independently versioned fixture correction explicitly. This carrier
requirement does not turn synthetic bytes into authenticated credentials.
