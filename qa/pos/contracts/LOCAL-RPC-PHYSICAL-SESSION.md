# Exact local RPC physical-session ownership

Scope: #48/#49/#50, original F13 and current Master-authority requirements.
This supplements the original-login identity contract; it does not replace
device admission, qualified native authentication or business authorization.

## Observable requirements

- Consume matching suitable official P2pKit artifacts, not a maintained POS fork.
  Private serving uses the scoped physical-session API. Descriptor-only identity
  checks cannot stand in for the actual authenticated callback connection.
- A physical login binding captures the SDK-owned authenticated lifetime and the
  trusted POS peer belonging to that exact lifetime. Neither request-body IDs,
  discovery labels, a latest-fingerprint lookup nor a generation number alone
  establishes that association. Missing or conflicting evidence refuses binding.
- Authentication, original request execution and delivery/control authorization
  retain the exact original SDK lifetime. A same-key successor is a different
  lifetime even when its generation repeats. This bounded binding does not grant
  cross-lifetime recovery or private delivery to that successor.
- Fresh identity checks preserve the complete original employee/session/device/
  branch/admission identity and current physical/native currentness. The current
  Master independently enforces the operation's resource permissions. A successful
  identity check is not a business or disclosure grant.
- Handler access requires the exact original scoped login and physical context;
  unscoped handlers and descriptor-only entry points cannot adopt a physical login.
- Retirement first makes the local login irreversibly unavailable and releases
  its retained credential copy. It also revokes the original SDK application
  session and closes/awaits the exact captured physical lifetime, not a successor.
- Confirmed physical teardown is distinct from open, closing or incomplete
  teardown. A failed close remains failed/incomplete; it never restores local
  identity or claims successful closure. Caller cancellation does not interrupt
  owned cleanup. Repeated retirement preserves the same target and permits the
  SDK to reobserve its retained cleanup outcome, not start a replacement lifetime.
- Closing a physical session does not undo committed business effects, prove
  absence of delivery, cancel host-owned business work or discard unresolved
  operation/physical evidence. Those remain governed by the original recovery
  and Master transaction rules.

## Evidence boundary

Controlled identity/currentness and capability fixtures establish bounded adapter
behavior only. Genuine SDK callback/transport execution, protected POS native
admission and authoritative persistence/commit integration require separately
identified tests. Deferred installed-device runs remain #63 and owner acceptance
remains #61. Central implementation and verification remain held.
