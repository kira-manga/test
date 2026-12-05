# Remote employee-creation RPC (V1)

## Scope

- Frozen, self-authored expectations (`EmployeeCreationRpcV1FrozenTest`, commit
  `34e9743e`) were committed before the implementation. They are NOT independent.
- `LocalMasterEmployeeCreationRpcProtocolV1`: one dedicated procedure
  `pos.employee-creation` v1, `NeverReinvoke`, 1 MiB request/response bounds. Context,
  Capture, Review, Lookup, Execute and Cancel calls with the owned 52-byte bearer; only
  Execute carries a password, held in owned custody and wiped with the request.
- Master Host ingress: per-request creation scope (resource `pos.employee-creation`),
  never reused as an identity entry, bounded lifetime, retained resource session. Each
  authorization and handler re-checks the exact current interactive session, device,
  branch and peer; the Master creation service independently enforces the creator's
  target-bound account-administration grant. Stale outputs stay undisclosed and
  remain recoverable through Lookup.
- Client: `LocalRpcRemoteEmployeeCreationClient` uses the same retained original
  Client/directory bridge. The actor comes from a fresh actual Current; responses bound
  to another actor/target/original are refused. Failed Execute/Cancel delivery maps to
  storage-uncertain (never safe absence). The password copy moves into the request once;
  an abandoned caller destroys it so a late worker refuses rather than sending it.
- Android and Desktop Client roots compose a creation-only administration lane for
  directory workflows. General account administration stays unavailable remotely.

## Checks (synthetic data, through the shared build gate)

| Check | Result |
|---|---|
| `EmployeeCreationRpcV1FrozenTest` | 7 passed |
| core:database jvmTest | 1,103 run, 15 skipped, 0 failures/errors |
| adapters:local-rpc jvmTest | 208 passed |
| adapters:app-gateway jvmTest | 1,332 passed (after restoring a reflected private signature, see below) |
| apps:android compileDebugKotlin, apps:desktop compileKotlin | compiled |

A first app-gateway run had 7 failures: supporting tests reflect on the exact private
five-parameter `display` signature, which this change had extended. The signature was
restored and the creation navigation hint moved into a separate wrapper; the rerun passed.
Two supporting-test helpers gained a refusing `else` branch for the new sealed request
subtype; no inputs, assertions or expected results changed.

## Limits

- No Host/Client network-level harness exists in the project; the end-to-end
  Client → Master → Client creation path is not executed by these checks and belongs
  to the device/owner campaign (#61/#63).
- Actual creation requires the native runtime history owner, available on an Android
  Master only. A desktop Master stays unavailable until the Desktop Master stages land.
- Transport receipts are withheld; result recovery uses Lookup of the retained original.
- Not established: physical pairing, creation over LAN, login of the created employee
  on real devices, or owner acceptance.
