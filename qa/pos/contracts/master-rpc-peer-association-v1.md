# Original Master RPC peer association

Scope: #49/#50, F13, original device admission and Master-authoritative access.
This supplements `LOCAL-RPC-PHYSICAL-SESSION.md` and
`LOCAL-ORIGINAL-DEVICE-ADMISSION.md`; it does not grant a login or resource access.

## Observable requirements

- A remote SDK key is associated with the unchanged native admission identity only
  through this original Master's current, protected, settled consumed admission.
  Native P-256 admission descriptors and SDK X25519 transport descriptors are
  separate identities. Neither may be renamed or substituted for the other.
- Lookup requires the original branch's canonical AppId and the exact authenticated
  SDK PeerId and fingerprint. Missing fingerprints, changed AppId/PeerId/fingerprint,
  absent admissions, withdrawn devices, duplicate associations or unsupported
  history never produce an accepting association.
- The complete admission census and original admission events must remain consistent
  with the original native receipts. Approval DATA, supplied admissions or a parsed
  SDK descriptor alone cannot create qualified association evidence.
- Association publication occurs only after actual native/storage settlement and
  final original-owner/currentness checks. A retired original or uncertain read is
  unavailable; no caller-provided currentness flag establishes qualification.
- Association evidence is not a physical connection, employee principal, permission,
  session issuance, disclosure fence or business commit permit. Actual Host callback
  provenance and the exact SDK physical lifetime remain required separately.
- Any accepting physical login route preserves the original native scope/device/key
  descriptors, exact POS connection ID and exact SDK lifetime. It freshly verifies
  the original employee/session and current Master state, never a latest connection
  chosen by fingerprint or a same-key successor.
- Existing identity-only and physical compatibility routes retain their fingerprint
  checks. Missing original-association evidence cannot turn a refusal into acceptance.
- Closing or retiring the original login/physical lifetime denies further identity
  publication without undoing committed effects or discarding recovery evidence.

## Verification boundary

DATA/refusal/cancellation checks are bounded supporting evidence. Successful native
association, actual Host callback origin, current-schema persistence, protected RPC
and restart require separately identified integration tests. Unexecuted cases stay
NOT RUN; device tests belong in #63 and owner acceptance in #61. Central work is held.
