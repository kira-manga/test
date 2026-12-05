# LAN Master discovery — public behavior v1

This additive discovery path preserves the existing original-device admission and
trusted selection requirements. It does not replace the approved document-based
pairing ceremony or make a discovery claim authoritative.

1. The owner explicitly starts advertising an operational Master on a reviewed
   native LAN interface. Available interfaces and addresses are OS observations;
   selecting one is network configuration, never a trust decision.
2. An approved Client can start discovery on a reviewed native LAN interface.
   Results are bounded current untrusted display/fingerprint claims, with an
   indication of whether they match its retained approved original Master.
3. The user explicitly selects an opaque candidate from the current retained
   discovery lifetime. Connection rechecks that candidate and negotiates only the
   approved original Master identity. Wrong, changed, stale or unpaired candidates
   cannot produce a trusted connection, employee sign-in or business grant.
4. A discovered candidate is not converted into an invented numeric endpoint.
   Explicit numeric address/port fallback remains available when discovery is
   blocked; it requires the same retained original Master trust.
5. Closing discovery drains that exact discovery/SDK owner and clears candidate
   presentation. Late results from a closed or replaced lifetime cannot reconnect
   or repopulate the current candidate list.
6. Discovery and trust are distinct from employee authentication, session continuity
   and business authorization. A connected SDK transport alone grants no business
   access and never promotes a Client to Master.

V1 adds discovery after actual original pairing approval. An earlier unpaired
candidate may not bypass that approval. Automatic restart/reconnect must preserve
these checks and the confirmed-close ownership requirements.
