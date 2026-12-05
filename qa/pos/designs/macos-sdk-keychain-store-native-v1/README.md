# macOS SDK Keychain store — frozen native API expectations v1

Status: **FROZEN BEFORE HARNESS AND EXECUTION**, 9 November 2026. This is a
requirements-first test-design increment by the lead agent; no independent
reviewer or external approval is claimed. It does not qualify native original
custody, signing identity or Master/Client authority.

The pinned official P2pKit 0.8.0-rc12 `JvmSecureIdentityStore` boundary supplies
opaque `read`, first-writer `putIfAbsent` and exact `delete` operations. The
[architecture](../../../../docs/pos/ARCHITECTURE.md) requires genuine platform
storage with no accepting security fallback. The existing
[Windows SDK-store freeze](../windows-dpapi-secure-identity-store-v1/README.md)
provides a requirements-level precedent for these public API expectations;
Windows registry/DPAPI or at-rest-format expectations are not imported.
The [nine fixed cases](CASES.json) are frozen before adding the macOS harness.

## Inputs and observable boundary

Use only fresh random 32-hex namespace prefixes `ukkera-pos-mackc-<run>-` and
synthetic byte payloads. The harness may reuse the existing bounded Windows
public-API harness structure, adapting only the concrete factory, platform
assumption, names and labels. It must never import its Windows registry probe.
The native provider, Keychain query and production access checks stay unchanged.
On macOS, missing Keychain entitlement/access or a locked profile must fail the
case, never become null, a skip or a successful in-memory/file fallback. On other
OSes all methods must explicitly skip. Cleanup uses only the exact names created
by the harness, with no Keychain enumeration, wildcard deletion, credential,
signing-certificate or production-data access.

## Runner and acceptance

Execute only on an authorized disposable GitHub-hosted Mac, JDK 21 and the pinned
project dependencies. Require nine methods, zero failures/errors/skips for an API
pass. Record source/harness/run, XML and useful command diagnostics. A stock JDK
may lack access to the data-protection Keychain; that is a real prerequisite gap,
not permission to add entitlements, sign another executable, unlock a user's
Keychain or weaken a query. Record that failure and prepare the exact rerun for
a separately authorized correctly signed native context.

No at-rest encryption, app-group isolation, other-user access, process-restart,
cross-process arbitration, crash/power-loss, native-original keys, setup/LAN,
installed app or owner-acceptance claim follows from these API tests.
