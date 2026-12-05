# Android offline-installation signature verification

Android API24 and newer must verify the existing Ed25519 offline-installation
signatures without requiring an OS-provided Ed25519 registration. This is public
signature verification, not key custody, hardware qualification, installation
approval or writer admission. The existing native authority and current-state
checks remain required after cryptographic verification.

## Observable verification contract

- Use ordinary RFC8032 Ed25519 over the exact supplied bytes, not Ed25519ph,
  Ed25519ctx, a digest substituted for the message, or a different algorithm.
- The public key is exactly 32 bytes and the signature exactly 64 bytes. The
  verification message is nonempty and at most 65,536 bytes, inclusive.
- A valid matching signature and valid full-order public key pass verification.
  A changed message, wrong key, damaged signature, invalid/low-order public key,
  noncanonical signature or unsupported length is refused. No successful fallback
  follows refusal. Verification does not alter caller-owned key/message/signature.
- Empty RFC8032 messages remain refused by this installation-specific bound,
  even though RFC8032 itself permits them. This does not change the existing wire
  format or the meaning of signed documents.
- Document signatures bind the exact document role and canonical body bytes under
  `ukkera.offline-installation/document-signature/v1`. The frame is the big-endian
  32-bit field count (3), then three length-prefixed byte fields: UTF-8 domain,
  UTF-8 role name and canonical document bytes. Each length is big-endian 32-bit.
  Roles are `TRUST_STATE`, `SOURCE`, `HUMAN_DELEGATION`,
  `EXACT_REQUEST_APPROVAL`, `CUSTODY_BINDING`, and `CUSTODY_LEASE`.
  A signature for one role cannot validate another role or changed body/domain.

## Verification scope

Independent RFC8032 vectors, malformed-input cases and independently signed
role/boundary fixtures establish the bounded signature path. Shared document and
native-proof callers must use this actual path, not a test-only verifier.
Android-host execution is not installed API24/API31+, secure-key, enrollment,
permission, persistence or restart evidence. Installed variants remain in #63;
the broader Android implementation remains #55. Central work remains held.
