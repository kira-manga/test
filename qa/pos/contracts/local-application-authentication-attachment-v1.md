# Local application authentication attachment — version 1

Behavioral scope for #49/#50, not an implementation or acceptance claim. This
extends [the authentication exchange](local-rpc-authentication-exchange-v1.md)
and [application LAN attachment](local-application-lan-attachment.md).

## Application identity and availability

A connected approved original Client may expose the actual Master authentication
service to the application. Endpoint text, discovery, a transport-ready flag or
received policy data must not substitute for native approval or currentness of the
exact retained original. Its local connection correlation is not supplied to the
Master as physical/device identity. No second Client or first-cohost credential
owner is substituted for the enrolled additional device.

Authentication may be connected before business RPC is available. That state must
be explicit: a real authenticated session may show its account/branch/status and
support Current, refresh and logout, but unavailable business capabilities must
remain unavailable. No accepting mock service, invented healthy business endpoint,
trusted peer or financial journal may bridge the missing capabilities.

## Authentication and custody

Reuse the shared application authentication/session rules. Explicit device-move
consent remains explicit; caller input and private credential buffers are cleared
according to their owners. Passwords never enter durable intent, logs or drafts.
Local sign-in dispatch intent precedes dispatch, and received credentials must be
durably retained by the genuine branch/device encrypted credential owner before
an interactive session is published. Missing, corrupt, uncertain or wrong-owner
custody refuses publication; it does not initialize a replacement empty history.

A session becomes interactive only after fresh Master Current verifies its exact
issued employee/device/branch/session identity. Its policy is presentation data,
not permission for an unavailable or unauthorized operation. No received Master
monotonic deadline is compared against the Client's unrelated clock.

Unknown login/refresh delivery requires explicit re-login, never automatic
reissuance or rotation. Refresh preserves employee/device/branch and work lineage,
retires the old local attachment before adopting the durably retained successor,
and never migrates a session to another original Client. Restarted stored tokens
are revocation material, not an automatic login.

## Lifetime and retirement

Display/current/refresh results belong to their captured attachment; late results
cannot revive a retired publication. Application adoption synchronously checks the
exact local owner, not merely an ACTIVE flow snapshot. Transport loss, owner
denial, connection retirement and application close immediately prevent new
interactive use. Retained work and credentials remain owned until cleanup settles.

Local close locks without waiting for remote revocation. Logout uncertainty remains
pending and discoverable; a confirmed original revocation does not erase an unknown
refresh successor. Retiring an attachment does not stop the authoritative Master,
rewrite business identities or discard unresolved financial/physical evidence.
An unknown exact native close does not authorize another owner's replacement.

## Explicit native credential disposition

Before transferring the raw additional-device target to its selected Client, the
operator may explicitly choose ENROLL, REOPEN or RECOVER credential custody. This
selection is retained with the exact attachment and cannot change on retry.
ENROLL is only for an actually approved pristine native allocation and refuses
existing/uncertain artifacts. REOPEN is existing-only; RECOVER completes only
original native-fenced pending writes. Neither may create replacement keys/history.
No chosen disposition keeps the existing transport-only path; it does not silently
enroll credentials or make authentication available. A chosen custody failure
refuses authentication/target transfer for that attempt, without affecting other
independent transport or development work.

## Verification

Required automation covers genuine production service/RPC and protected durable
custody; controlled lifetime/session/journal checks are explicitly supporting only.
Emulator/simulator/physical runs remain #63 and owner acceptance #61. Missing
implementation and failed required non-device tests remain #49/#50/#59 work.
