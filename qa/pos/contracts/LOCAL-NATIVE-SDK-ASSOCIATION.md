# Original native device and SDK identity association

Scope: #49/#16 and the protected local RPC identity requirements. This is a
required behavior contract, not an implementation or verification claim. It
supplements `LOCAL-RPC-PHYSICAL-SESSION.md` and does not grant device admission,
an employee session, business permission or permission to serve private RPC.

## Two distinct identities

- The native device signing identity and the official SDK transport identity are
  different keys. Their public descriptors must remain accurate and distinct.
  Reformatting a fingerprint cannot establish association between them.
- The device's original native key owner must explicitly prove its association
  with the actual SDK application identity. A string supplied in an RPC request,
  discovery announcement or caller-selected peer record is insufficient.
- The Master independently verifies that association and the actual authenticated
  SDK callback identity. Local native custody does not remotely attest another
  device's hardware protection, operating system or key nonexportability.

## Complete original context

- Association identifies the original branch, original Master authority, SDK
  application, native target/device key and SDK transport identity. It is also
  bound to the exact original device-pairing action and its complete requested
  admission, not merely an employee name or a device label.
- Changing any of those facts requires a separately authorized original ceremony.
  A proof for another Master, branch, application, target, pairing action or SDK
  identity cannot be substituted, even when some labels are equal.
- The complete association must be covered by the applicable explicit head
  approval and original admission/history before it can support remote trust.
  An old head approval must not silently acquire a subsequently supplied SDK key.
- Missing, conflicting, incomplete or unjoined evidence remains unavailable. A
  decoded public object or signature alone is not a native admission permit.

## Persistence and recovery

- Preserve previously signed native pairing and admission formats and originals.
  Legacy originals without sufficient association evidence remain insufficient
  for this remote integration; they must not be reinterpreted or rewritten.
- Record original identities and signing intent before an irreversible signing
  attempt. If the outcome is unknown, retain it as unknown. Do not re-sign it,
  allocate an implicit replacement or infer that no signature was produced.
- Recovery of a completed association returns only the exact retained original
  evidence. It does not change its context, renew expiry, create another signature
  or make a consumed or retired original usable for new effects.
- Recovery of an incomplete original does not report success merely because a
  public key, matching copied row or discovery peer remains available.
- Same-operation retries and restarts must preserve the original context and
  retained outcome. Missing protected state must not cause a newly created SDK
  identity to be adopted as the trusted original or bypass original recovery.
  If SDK construction obtains a different identity, refuse it before trusted
  admission, connection or private serving and close its owned resources; never
  overwrite the retained association or report original-identity recovery.

## Current authority and exact physical lifetime

- A persistent key association is not a live connection. Binding a remote login
  still requires the SDK-owned authenticated callback capability and the current
  protected native admission for that exact device.
- A same-key successor connection is a different physical lifetime. The old
  binding cannot adopt it by fingerprint, repeated generation or latest-peer
  lookup. Retirement and confirmed-close requirements remain unchanged.
- Current Master employee/session/device/policy and resource authorization remain
  independently required for protected operations and disclosures. Possessing
  association evidence never overrides revocation or grants employee permissions.

## Additive V2 descriptor profile

The public descriptor for the new native P-256 / SDK X25519 pairing profile is
bounded to 16 KiB. Its purpose is
`EXPLICIT_NAMED_COMPANY_HEAD_ONE_NEW_DEVICE_NATIVE_P256_SDK_X25519_PAIRING_V2`.
It preserves exact original acquisition and preparation IDs, the complete native
target admission/key descriptor, installed-application facts, and the actual SDK
AppId, PeerId, fingerprint and canonical pairing QR. Acquisition/preparation,
organization/company/branch, device and native key IDs must all be distinct.

AppId is nonblank and at most 255 UTF-8 bytes, with no normalization. This profile
accepts authenticated v2 PeerId text only: `p2id2-` plus 52 lowercase, unpadded
RFC 4648 Base32 characters encoding 32 bytes, including zero residual padding
bits. Fingerprint and QR use the official SDK's canonical public syntax. The QR
fingerprint must exactly equal the descriptor fingerprint. Malformed UTF-8,
trailing bytes, a different purpose/domain, a changed field or noncanonical
encoding cannot be silently normalized to the original.

Canonical fingerprint text is `p2f1-` plus the same 52-character Base32 digest
form. Canonical QR text is exactly `p2pkit:v2:<app-binding>:<fingerprint>`, where
app-binding is `p2a1-` plus that digest form. A purely syntactic example is
`p2pkit:v2:p2a1-` + 52 `a` characters + `:p2f1-` + 52 `a` characters.
That example authenticates no actual peer. The descriptor's distinct domain is
`original-native-device-sdk-identity-data/v2`; its exact re-encoded bytes and
digest retain every captured field, without trimming or identity substitution.

Descriptor decoding remains public DATA. Syntactically valid but mismatched SDK
AppId/PeerId/QR values do not prove actual Kit correspondence: native acquisition
and reconstruction must check those exact facts against the actual Kit before
it supports trusted use. Returned byte buffers cannot mutate retained descriptor
state. Legacy absent-association V1 definitions preserve their original bytes;
the new association is included before the fresh full-definition head approval.

## Boundaries requiring a separate concrete profile

Beyond the descriptor constraints above, this contract does not prescribe the
cryptographic proof envelope, native retention layout, expiry duration or
unknown-outcome status API. A concrete profile must specify those choices
compatibly before their boundary cases can be considered fully specified or
verified. Tests using
controlled keys or contexts do not establish native custody, actual SDK callbacks,
admission consumption, Master persistence, LAN behavior or restart acceptance.

Deferred installed-device execution belongs in #63; owner acceptance remains
#61. Required non-device production integration remains #59. Central work is held.
