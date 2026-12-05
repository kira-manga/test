# Later-enrolled staff authentication on admitted devices

Frozen specification v1, 3 November 2026. All cases are **NOT RUN**. This design
covers staff provisioned after device admission, current local Master authority,
and retained authentication protection. It makes no implementation, native
qualification or acceptance claim. Central implementation and verification remain
held; all fixtures are synthetic.

An enabled branch-local employee with an established local credential can sign in
on a currently admitted device even when the employee did not exist at admission.
Neither admission nor a device label grants employee permissions. Before a login
attempt, protected state must contain its account bucket and its actor/device
bucket; a missing bucket cannot become a fresh zero-attempt bucket during login.
The sources do not specify whether later employee provisioning creates every
admitted-device bucket immediately or a separate supported provisioning step does
so before use. The cases preserve this distinction.

## Frozen cases and layers

| ID | Observable requirement | Required boundary |
| --- | --- | --- |
| LDEA-01 | Later staff signs in on an existing admission; local activation and user isolation | Production L2/L3 authentication; L4 for UI assertions |
| LDEA-02 | Account protection follows the actor; device protection is actor/device scoped | Production L2/L3 authentication with durable protected storage |
| LDEA-03 | Later account/device changes preserve existing penalties | Production provisioning, admission and authentication |
| LDEA-04 | Current Master state wins over stale attempts and sessions | Production L2/L3 authoritative transaction and protected operations |
| LDEA-05 | Restart, cancellation and uncertain completion retain original state | Production L2/L3 plus L5 fault/lifecycle schedules |
| LDEA-06 | Missing or incompatible throttle state fails closed without reset | Production authentication and durable storage |
| LDEA-DATA-01 | Protected throttle coordinates cannot be substituted | DATA/codec slice only; no native login claim |

Full cases require the actual original operational Master, its current protected
security/persistence owner, installed credential verifier, and supported local
provisioning/attempt lifecycle. Remote cases also require current native admission,
the original native/SDK association and the exact official SDK authenticated
physical-session context. Recovery obtains retained originals through their actual
owners. Scalar IDs, decoded DATA, copied certificates, controlled MATCH results or
independently constructed capabilities cannot supply these prerequisites.

Use actual production SQLite/Room paths and the selected production driver. Read
committed outcomes through a fresh authorized connection/projection, checking the
complete relevant protected history, not only responses. A controlled codec or
storage fragment receives its own verdict and cannot make a full case PASS.
Missing production bindings are prerequisites, not an invitation to invent APIs.

## Execution profiles and evidence

Run local obligations with WAN/central unavailable: N1 and N2, including startup
without WAN. Exercise the protected same-device adapter and genuine P2pKit LAN
routes separately. N3/N4 cover partitions, missed notifications, lost replies and
duplicate delivery; N5 covers storage/process/lifecycle failure; N7 covers local
activation of changed policy. No central substitute is needed or authorized.

Required platform roles remain Windows, macOS, Android, iPhone and iPad as Masters
and Clients. Record each case's role pair, minimum OS, actual driver, official SDK
version and prerequisite bindings before execution. The native contract calls for
Android API24 and API31+ variants, Apple and Desktop; minimum Apple/Desktop
versions remain to be established by the supported platform profile. Physical
iPhone/iPad qualification cannot follow from a simulator result. Required
non-device production integration belongs in #59; applicable deferred runtime
runs belong in #63 and owner acceptance in #61. Missing implementation, known
defects and failed required non-device tests remain distinct from deferred runs.

[cases.md](cases.md) freezes actions and oracles; [fixtures.json](fixtures.json)
contains IDs and independently calculated timing. [source-manifest.json](source-manifest.json)
maps exact sources, original scenario portions and engineering gates. Record
observed outcomes, tested revision and non-secret evidence separately. A mapped
scenario is not fully satisfied by this focused design alone. Preserve v1 before
any separately justified specification revision.

## Unspecified decisions and bindings

- **LDEA-D01 — later-account inventory:** exact provisioning timing and total
  bucket inventory at the enrollment response are unspecified. Successful use on
  D1/D2 requires the three distinct keys listed in the fixture before their
  attempts. Additional existing-device identities must be captured and preserved;
  their number is not guessed.
- **LDEA-D02 — changed numeric policy:** migration/recalculation of accumulated
  penalties when throttle parameters change is unspecified. Cases change policy
  revision while retaining the explicit numeric values. No new defaults apply.
- **LDEA-D03 — explicit security recovery:** no assigned source authorizes an
  implicit throttle reset by ordinary account, credential, role or device changes.
  Any separately authorized unblock/reset exception needs a concrete observable
  policy. These cases contain no such exception.
- **LDEA-D04 — new boot timing:** wall time cannot pay a retained delay. The
  concrete new-boot rebasing rule is unspecified; immediate bypass is frozen as
  denied, while an exact subsequent new-boot admission instant is left open.
- **LDEA-B01 — production bindings:** identify supported provisioning, fault,
  barrier, protected-observation, native-original reconstruction and safe status
  bindings before full execution. The assigned contracts expose no independent
  native-capability constructors. Missing bindings block the corresponding full
  assertion, without changing its expectation.

These gaps do not change the specified local identity, fail-closed, persistence
or current-authority requirements.
