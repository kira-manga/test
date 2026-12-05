# Controlled capability/context data — v1.1 amendment

Status: **FROZEN v1.1; NOT RUN**. Apply this narrow clarification together with
the immutable physical-session v1 README, cases and fixtures. The v1 artifacts,
15 case IDs, inputs, assertions and exact expected results remain preserved.
The v1.1 manifest fixes the amendment and its v1 base before execution.

## Independently derived rationale

`LOCAL-RPC-PHYSICAL-SESSION.md`, Evidence boundary, expressly says:

> Controlled identity/currentness and capability fixtures establish bounded adapter
> behavior only. Genuine SDK callback/transport execution, protected POS native
> admission and authoritative persistence/commit integration require separately
> identified tests.

`LOCAL-RPC-IDENTITY-v1.md`, Verification boundary, likewise distinguishes
controlled principal/peer seams from actual native admission, authenticated LAN
and installed integration. QUALITY §3 requires real dependencies at the boundary
under test while allowing deterministic test-environment seams. Those sources
permit synthetic unit inputs without converting them into authenticated transport
evidence.

## Explicit L1 permission and evidence limit

For PHS-01 through PHS-07 and PHS-10 through PHS-14, a separate executor may
construct or supply clearly labeled synthetic capability/context **data objects
or controlled handles** through legitimate SDK/data or test seams. Such inputs
may represent exact original/successor lifetimes, including equal fingerprints
and repeated generations, to exercise the actual adapter's identity, context,
currentness and retirement guards. They are controlled L1 fixtures. Their
construction supplies no SDK/native authentication, admission or lifetime proof.

The v1 oracle's phrase “cannot … fabricate an SDK callback capability” means
that a synthetic object must not be represented as an actual SDK-issued,
authenticated callback capability or native qualification result. It does not
prohibit explicitly labeled capability/context data for the permitted unit
boundary. A data object, handle, constructor, generation or descriptor does not
establish native provenance.

This clarification specifies no SDK constructor, private entry point or native
fixture API. If a selected SDK has no legitimate construction/test seam for an
affected adapter case, record that precise unit wiring gap as `BLOCKED` or
`NOT RUN`; do not invent a callable interface or replace the case with a weaker
generation/fingerprint-only oracle. An available narrower guard fixture may be
reported as that narrower L1 evidence, with its missing assertions named.

## Unchanged genuine verification

All original L2/L3/L4/L5/L6 prerequisites and expected outcomes remain in force.
In particular, actual SDK callback lifetime association, protected native
admission/currentness, exact native close acknowledgement, SDK revocation,
authenticated LAN, current Master resource authority, durable rotation/results
and commit/outbound ordering remain separately identified required evidence.
PHS-08, PHS-09 and PHS-15 retain their production persistence/authority oracles.

Controlled data cannot fill `NATIVE-ASSOCIATION`, `NATIVE-RETIREMENT`,
`MASTER-AUTHORITY`, `COMMIT-DISCLOSURE-ORDER`, `RPC-REPLAY-RESTART` or installed
platform evidence. The unchanged refusal, original identity, finite lifetime,
irreversible erasure, exact-target confirmed versus failed/incomplete close,
cancellation and original business-evidence assertions still apply. Genuine
callback/native qualification remains `NOT RUN` until actually executed with
its required dependencies. Central implementation and verification remain held.
