# Local credential entry

Scope: shared sign-in and employee-enrollment entry, not Master authentication
policy. These are transport/presentation bounds; satisfying them grants no access.

- Keep the exact edited account, password and display name in transient UI state.
  Do not truncate, trim, normalize or silently retain an earlier value when an
  oversized edit arrives. Passwords remain masked and are never saved in routes,
  persistent state or diagnostics.
- Sign-in accepts for dispatch only a nonblank account of at most 128 characters
  and a password of 1–256 characters. Bounds count Kotlin UTF-16 code units.
- Enrollment uses those same bounds. If display names are supported, require a
  nonblank name of at most 120 characters; otherwise require an empty name.
- Invalid entries must not dispatch authentication/enrollment, generate an
  enrollment request identity or replace an accepted session. Mark overlong fields
  invalid; submit buttons and keyboard submission use the same shared validation.
- Correcting invalid input makes it eligible for dispatch again. This does not
  approve enrollment or device-session replacement. Changing an enrollment input
  clears its previous explicit consent; changing a sign-in account clears any
  device-move confirmation.
- Shared runtime entry independently enforces these bounds before its gateway.
  Submitted credential buffers are cleared on every return/cancellation path;
  no plaintext credential is retained in a result. The Master still enforces all
  current credentials, permissions, devices, sessions and native requirements.

Related requirements: original authentication and shared UI/security
requirements, Q-SEC-01/Q-SEC-07. Implementation ownership: #14/#40; deferred
installed-input testing #63 and owner acceptance #61 are separate.
