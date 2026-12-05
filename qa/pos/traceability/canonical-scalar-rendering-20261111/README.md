# Canonical UUID checking and SHA-256 hex rendering — 11 November 2026

The [retained managed diagnostic](../payment-finalization-sample-20261111/managed-analysis.json)
charged558,277 sampled inclusive CPU microseconds to `DomainId.constructor-impl`
and423,889 to `hexDigest`. Those are diagnostic sample observations, not whole-run
measurements or an isolated cause of the native finalization failure.

The shared UUID checker now examines the exact36 UTF-16 code units directly:
hyphens at8/13/18/23, and ASCII lowercase hexadecimal at every other position.
This is the same language as the predecessor fixed regex. It adds no version or
variant restriction and preserves error messages, serializers, random generation,
all accepted spelling and all refusal checks. No identifier validation is cached.

Shared digest rendering appends the high/low lowercase hexadecimal character for
every original byte. SHA-256 still executes in its existing platform primitive;
`PayloadDigest` still validates the resulting64-character spelling. This changes
no digest input, output, algorithm, custody, signature or authentication decision.

[Exact changed source and preserved existing tests](source-binding.json). [Existing regression results](results.json) at `418792d2`: types 66/66 passed;
security 447 discovered, 423 passed, 24 platform-only skips, zero failures/errors.
Android and both iOS target compilations passed for both modules (`BUILD SUCCESSFUL`,
2m 11s). Differential comparison remains unexecuted.
No test oracle or assertion was changed; no native speedup or finalization fix is
claimed. This is implementer source inspection, not independent review.

The failed native records and their known original/application/unresolved
finalization identities remain intact. The original unsplit shared30,000-ms work
budget is unchanged. No same-condition financial-original redispatch is planned.
