# Protected Local Backend route inventory

This records the installed route census and admission checks for
[#269](https://github.com/ukkera/kmp-apps/issues/269) on the production source
at `da9287ee`. The earlier
[commerce census](../installed-commerce-route-inventory-20261111/README.md)
remains a historical snapshot.

| Inventory | Observed |
|---|---:|
| Fixed RPC procedures | 77 |
| Workflow profiles | 14 |
| Command keys | 85 |
| Read keys | 80 |
| Registered business-history producer objects | 40 |
| Commands with a registered producer | 62 |
| Commands without a registered producer | 23 |
| Native-original import domains | 5 |

[Procedures with versions, byte limits and retry safety](rpc-procedures.md) ·
[Command handlers and history producers](commands.md) · [Read handlers](reads.md) ·
[Machine-readable inventory](inventory.json).

The procedure census includes 42 fixed read, execute and lookup descriptors,
28 typed snapshot/pull descriptors, one LAN batch snapshot, two authentication
versions, one current-identity descriptor, two physical-recording descriptors
and one delegated creation descriptor. The renderer checks the Host registration
sites, each versioned compiled descriptor and all three exact Client business
selections. An unclassified registration stops the renderer.

## Admission and result behavior

| Procedures | Authority required at the Master | Result and history |
|---|---|---|
| `pos.auth.exchange/v1` | Actual current admitted physical peer. LOGIN uses the employee's own credential. CURRENT, REFRESH and LOGOUT carry their own exact original bearer and action. | Each protected authentication action retains its own durable disposition. Credential issuance and private projection require their respective current native checks. |
| `pos.auth.exchange/v2` | Actual admitted peer and CURRENT-only owned request, with the exact current bearer. | A fresh authorized view for the exact application exchange. The fixed sharing of common carrier shapes gives other actions no access to this procedure. |
| `pos.session.current/v1` | Exact authenticated identity binding and current employee, session and device on the original physical link. | Checked identity/status only, with current checks on the protected disclosure. |
| Fixed business READ procedures | Current interactive employee and physical session. The registered profile and installed read key select typed resource requirements. | The complete authorized projection is bounded by the wire contract. REPORTS selects exact document or export resources. Export also checks the applicable export authority at delivery. |
| Fixed business EXECUTE procedures | Current employee and original physical scope, supported key/version and exact prepared command requirements. The real owner checks native writers, effects and final authority for accepted work. | The stable actor, operation, digest and typed outcome bind original result, effects, audit, journal and outbox. Native-action entry points admit physical stages separately. |
| Fixed business LOOKUP procedures | Current authorized recovery of the exact original actor, request and resource evidence for the fixed profile. | Original stored response and operation metadata. A retained delivery or transport receipt supplies no authority for execution. |
| Snapshot, pull and LAN batch snapshot | Current exact employee, registered profile and typed query resources. Cursor and expected cut data remain bound to the original authorized observation. | Bounded coherent projection and progress. Before another private delivery the Master rechecks current authority. The UI subscribes by requesting current snapshots and pulls. |
| `pos.physical.original/v1` | Exact admitted device scope, original physical link, request binding and actual original native journal custody. | Pre-existing physical evidence can be retained through the typed intake. This route supplies no new employee session or fresh financial action. |
| `pos.physical.interactive/v1` | Current employee, exact scoped resource and typed native recording action on the approved original. | Native begin/continuation and receipts preserve the applicable original journal and authorization. |
| `pos.employee-creation/v1` | Actual current employee and target-bound administration with the exact retained native original. | First action, original lookup and retirement follow their own durable administration evidence. |

The protected [Host installation](../../../../apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcMasterSessionIngress.kt)
binds profiles to the actual SDK physical callbacks. The [Master
kernel](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt)
checks the installed handler, typed request, resources, current identity and
required native original evidence. Registry metadata is a census of available
declarations. Each business producer still has its exact subtype and source
conditions. Wider native history and whole-workflow cases remain tracked in
[#51](https://github.com/ukkera/kmp-apps/issues/51) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).

## Verification

All 243 RPC tests and eight official SDK bridge methods passed. The existing
wrong-version case reached the official SDK and returned `UnknownProcedure`
before Host admission, with zero handler executions. The suite also checked
exact operation/result association and receipt release.

The [admitted-only case](../../lan-prelogin-admission-supporting-v1.json)
passed with the production registration, pairing and native original owner on an
isolated Master and two real Client JVMs. Issued employee authority remains
absent during the pre-login CURRENT, typed read, snapshot, execute and lookup
attempts. Both Clients then use their first real session and automatically
observe the normal Master update. Read-only inspection after all three
confirmed closes found one setup acknowledgement, two custodian additions and
one drawer creation. The attempted pre-login commands added zero records.

[Reproduction](../../../../scripts/pos/route_inventory/README.md). The probe
builds metadata without starting a Host. Genuine runtime evidence above uses
Linux software OS custody. Installed and owner verification remain separately
tracked.
