# Station stock-route cases v1

State: NOT_FROZEN / NOT_RUN. Fixtures and reference IDs are in fixtures-v1.json and source-manifest-v1.json. No case is an executed result. A case requiring an absent prerequisite stays BLOCKED, never PASS. Completion of this bounded candidate does not roll up any full original scenario or engineering gate to PASS.

## Requirements and evidence layers

ROUTE-READ requires ReadKey("stock.normalized.station-profile", 2), one stationId in canonical request JSON, station-only current authority, zero routing-metadata revision and the exact canonical query digest. It exposes only qualified branch route metadata. A qualified legacy profile returns false, a qualified normalized profile returns true, and unqualified/inconsistent profile state fails.

ROUTE-FRESH selects the existing FOOD command only after successful exact-station observation. ROUTE-SAVED preserves original operation ID, actor, command profile and saved body through submit/retry/lookup. Saved bytes never preserve permission grants.

ORIGINAL-MASTER requires the persisted active branch assignment and exclusive operational writer; device admission is separate from the local employee session. STATION-AUTH and ORIGINAL-SCOPE/POLICY require current Master/device/local employee/session/branch/policy authority with explicit KITCHEN_TASK/PERFORM station assignment. ORIGINAL-IDENTITY and ORIGINAL-KITCHEN require stable identities, an acknowledged Master transition, unchanged original ingredient issue, and all required station tasks for readiness.

P cases are L0/L1 public value/codec checks; they have no database/network/authentication claim. S cases exercise the real client-staging boundary with explicitly synthetic display inputs and reply ports, if an existing public construction fixture can bind it. A fake workflow implementation is not the boundary under test. B and I cases are separately blocked until genuine public fixtures exist. No internal ReadContext constructor, invented provisioner, action factory or private original-body observer is allowed.

Each subrow begins with an independently reset fixture. Use the fixed synthetic observation clock; deterministic input IDs are fixture data, not a production ID generator.

## KRT-P01 — station request shape and refusal

Layer: L0/L1 public stationProfile constructor/request decoder. References: ROUTE-READ; ORIGINAL-SCOPE; Q-SEC-07. Fixture: ids.stationA/B and stationRequests.

1. Call LocalStockRelationalQueriesV2.stationProfile(DomainId(stationA)), then stationB.
2. Each request key is exactly ("stock.normalized.station-profile", 2). The payload is exactly that station's listed UTF-8 canonical JSON, with only stationId. The two payloads differ. Construction performs no read, mutation, submit or acknowledgment.
3. Present each stationRequests.invalid JSON input through the existing public request-decoding boundary. Every input is refused, with INVALID_INPUT where the declared read refusal vocabulary applies. It produces no successful profile, default station or branch inventory request. Malformed/empty/non-UUID DomainId input is refused before protected access.
4. The duplicate-field variants are refusals under Q-SEC-07; do not silently select either station.
5. Alternate spellings of otherwise valid UUIDs and noncanonical-but-valid JSON whitespace are not assigned an unstated acceptance/rejection rule by this candidate.

A public decoder/handler entry point is needed for raw-request rows. If only the request constructor is publicly available, only its constructor rows are executable; raw request refusal remains a separately blocked row.

## KRT-P02 — Boolean response codec is not a route fallback

Layer: L0/L1 public normalized(StoredBytes) codec. References: ROUTE-READ/FRESH; Q-SEC-07. Fixture: profileResponses.

Call LocalStockRelationalQueriesV2.normalized for each exact UTF-8 response:

| Inputs | Exact expectation |
| --- | --- |
| qualifiedLegacy | Returns Boolean false. |
| qualifiedNormalized | Returns Boolean true. |
| Every invalid response listed in the fixture | Fails to decode; it must not return false or true as a substitute for failure. |

Valid versions/Boolean values are not inferred from wrong-version, missing-field, null, string, numeric, malformed or non-object inputs. The catalog does not fix a decoder exception class or every cross-layer response-error code; require the failure channel and no Boolean value, not an invented exception or response status. Response extras are not given an undeclared strictness rule.

This is a codec case only. No stock qualification, permission or real reply is proved.

## KRT-P03 — exact existing FOOD profiles and whole-portion codec coordinates

Layer: L0/L1 public command constructors/codecs. References: ROUTE-FRESH/SAVED; ROUTE-DECL; STATION-WHOLE; ORIGINAL-IDENTITY. Fixture: commandCases (legacy/normalized x START/READY).

For each row construct the listed LocalFoodRequestV1.Station. Its expectedOrderRevision is Order storage generation 11, and its expectedPortionRevision is preparation-domain revision 4. Do not substitute decoy order domain revision 73, portion row generation 29 or task row generation 91.

- Legacy: LocalFoodCodecV1.command(operationId, stationRequest). Expected command key is ("sales.food.write", 1). LocalFoodCodecV1.decode(payload) returns exactly the listed Station fields.
- Normalized: wrap the same Station with LocalFoodStockRequestV2.Preparation, then LocalFoodStockCodecV2.command(operationId, wrappedRequest). Expected command key is ("sales.food.stock", 2). LocalFoodStockCodecV2.decode(payload) returns Preparation whose inner Station equals the listed fields.
- MutationRequest.operationId equals the row's exact ID in either profile. The profiles remain distinct. The Station action is exactly START or READY; confirmationId and returnDisposition are null.
- There is no taskId or quantity coordinate in the Station DTO. Wrapping it cannot introduce an extra station/task/quantity coordinate. The displayed task must correspond to the order/portion/station tuple.
- Scope and original actor are not fields supplied in MutationRequest. Codec success cannot establish them or current permission.

The codec's declared discriminator/default representation is not invented here. Assertions decode the public typed request and compare its independently specified fields; they do not claim a canonical saved-body golden or durable storage.

## KRT-P04 — explicit assignment input bounds

Layer: L0/L1 public PermissionGrant constructor only. References: PERMISSION-INPUTS; STATION-AUTH; OWN-07.

Construct KITCHEN_TASK/PERFORM grants for semantic scopeA with the listed values. Required constructor outcomes:

| targetIds | Exact outcome |
| --- | --- |
| omitted / null | Representable; default null does not constitute explicit station assignment. |
| targets.one (stationA) | Representable single-station input. |
| targets.maximum (256 distinct IDs) | Representable upper-bound input. |
| targets.empty | Invalid supplied set; constructor refuses. |
| targets.oversize (257 distinct IDs) | Invalid supplied set; constructor refuses. |

When omitted, limits is PermissionLimits(), ownerAccess is OWN_ONLY, namedSubjectId is null and delegationCeiling is null. ALLOW and DENY are representable effects. Another station, branch/company or named employee remains only an input; constructing it does not grant access.

Do not report action visibility or a display grant as admitted device, authenticated employee, current session, activated policy or Master authorization. Eligibility/current-denial assertions belong to KRT-I01.

## KRT-P05 — public query identity relations

Layer: L0/L1 queryDigest only. References: ROUTE-DECL/READ; ORIGINAL-IDENTITY. Fixture: queryDigestInputs.

Call the existing queryDigest(scope, actorId, key, normalizedPayload) with each listed input. Use publicly constructible BranchScope values matching the exact scope fixture; do not construct ReadContext.

- Every returned PayloadDigest has exactly 64 lowercase SHA-256 hex characters.
- A1 and A2, which have identical semantic inputs, are equal.
- B-station, B-actor, B-branch, B-company and key-version-1 each differ from A1.
- No computed value is treated as an authenticated decision, and no digest from A1 is reused as a binding for another scope/actor/query.
- Exact canonical JSON bytes are fixed by KRT-P01. No independently fixed digest golden algorithm/vector is supplied by the catalog; this case proves syntax and the listed relations only. It is not evidence that a handler copied the correct digest or performed current authorization.

## KRT-S01 — fresh Start/Ready chooses the exact station route

Layer: client-staging adapter subset with real production staging code and deliberately synthetic display/capability/reply ports. Prerequisite CLIENT-FIXTURE. References: ROUTE-FRESH; STATION-WHOLE/AUTH; OWN-07, KIT-14, UX-06.

Use the four freshCases. The public UI task is the listed exact tuple with displayed quantity 2, order storage generation 11 and preparation-domain revision 4. START uses QUEUED task/preparation; READY uses STARTED task and PREPARING preparation. The synthetic session actor is employeeA in scopeA.

1. Invoke the existing FOOD_STATION_START or FOOD_STATION_READY form for that exact task with its fixed operation ID.
2. The route observation request is the stationProfile request for stationA, not a branch inventory profile read. Provide the row's successful Boolean response.
3. False chooses ("sales.food.write", 1); true chooses ("sales.food.stock", 2) with Preparation wrapping the same listed Station payload. Decode using KRT-P03 and assert the exact ID, coordinates, action and null optional Station fields.
4. Stage/save the chosen request under employeeA before any later submission. Saving/routing itself does not call execute, lookup-result acknowledgment, issue ingredients, mutate a task or create/dispatch another preparation/delivery job. A staging-only case has zero business effects.
5. Do not add an owner-order FOOD, inventory, catalog, financial or cost permission prerequisite to the exact-station route observation.

Captured synthetic calls establish route/staging behavior only. Real durable original actor/body history is KRT-I02, not inferred from a summary, an in-memory journal or fake Recorded result.

## KRT-S02 — every failed route observation stops fresh staging

Same layer/prerequisite as KRT-S01. References: ROUTE-FRESH; STATION-REFUSALS; ORIGINAL-IDENTITY; UX-06. Fixture: routeFailureCases. Independently reset START and READY for each row.

| Profile observation / capability input | Expected staging outcome |
| --- | --- |
| Missing station-profile key | NOT_IMPLEMENTED; no route chosen. |
| DENIED | DENIED, never successful false. |
| SESSION_ENDED | SESSION_ENDED; no stale-actor staging. |
| STORAGE_UNCERTAIN from profile observation | STORAGE_UNCERTAIN; no route chosen. |
| RETRY_LATER | RETRY_LATER; no route chosen. |
| UNAVAILABLE / lost transport before usable profile | Failure/unknown transport remains distinct from false; no route chosen. |
| Wrong response version or malformed reply | Decode failure; no route chosen. Exact cross-layer code is unbound. |
| True response, normalized FOOD command capability absent | NOT_IMPLEMENTED, never legacy selection. |

Every row has zero new successful saved command, no branch inventory fallback, no execute, no ingredients/task/job mutation and no acknowledgment. Do not infer a deterministic business rejection from cancellation or lost transport.

Save uncertainty after a successfully chosen route is a different row: retain the fixed original operation and chosen actor/profile/body, report unresolved storage, do not claim a durable saved success, fork an ID or reroute to legacy. Do not assert that no durable record exists when the storage outcome is unknown; KRT-I02 needs a genuine storage witness/recovery binding.

If a profile reply arrives after custody moves to employeeB or the session ends, it cannot stage employeeA's input under employeeB. A late usable Boolean is not renewed authority.

## KRT-S03 — saved commands retain outbound identity after route changes

Layer/prerequisite: same real client adapter subset as S01; synthetic reply/capability fixtures do not prove persistence or real actor authorization. References: ROUTE-SAVED; STATION-WHOLE; ORIGINAL-IDENTITY; REL-04/08, UX-06.

Run savedCases independently: legacy saved then current normalized profile; normalized saved then current legacy profile.

1. Stage the initial exact command under employeeA with its fixed ID and verify its decoded fields as in S01.
2. Change the active profile/capability observation. Exercise existing submit, matching same-ID retry after an unavailable response, and lookup for the saved operation.
3. Outbound submit/retry retain the exact original operation ID and command key. Both decode to the exact original Station/wrapper fields, and outbound saved payload bytes are identical across these sends. They must not become a new ID, the other command profile, refreshed revisions, another station or a quantity/task variant.
4. Where the declared captured lookup boundary exposes OperationIdentity, its branch/operation/originalActor/digest identity retains the original values. Lookups cannot become a replacement submission or presentation acknowledgment.
5. Any independent navigation observation is not forbidden by this case; it cannot reinterpret the saved command. Do not claim a per-operation saved actor/body observer from the UI summary.

Comparing captured outgoing bytes proves outbound consistency only. Initial durable saved bytes, original actor history through account change, current result disclosure and native recreation remain blocked production obligations.

## KRT-B01 — captured exact current handler requirements (BLOCKED)

Layer: genuine prepared-read/permission binding observation, not a display-grant check. References: ROUTE-READ/DECL; STATION-AUTH; ORIGINAL-MASTER/SCOPE/POLICY. Prerequisite PREPARED-READ-FIXTURE.

A genuine Master-created current ReadContext for the exact canonical stationA read must produce PreparedRead.requirements with KITCHEN_TASK/PERFORM and ActionBinding.documentId = stationA, revision = 0, payloadDigest = that context's semanticDigest. It must require the exact current scope/actor/query and cannot reuse the same authorization for stationB, another branch/company, employeeB or another semantic query. Inventory/catalog/owner-order/financial/cost permissions are not extra requirements.

Zero is routing-metadata revision only; it proves neither station existence, current task revision nor mutation authority. Start/Ready still binds the expected Order storage generation, not zero. The narrow requirement cannot authorize the broader existing branch inventory read.

ReadContext has no public constructor. The declared queryDigest and 64-character syntax do not fix this. No captured-handler pass is allowed until a genuine public prepared-read fixture can supply and observe the current context/requirement without an invented factory.

## KRT-I01 — genuine Master route qualification and access (BLOCKED)

Layers: L2 production Master/SQLite and L3 protected same-device adapter plus admitted real RPC. Prerequisites AUTH-PROFILE-FIXTURE, PREPARED-READ-FIXTURE, STORAGE-RPC-FIXTURE. References: ROUTE-READ; ORIGINAL-MASTER/SCOPE/POLICY; OWN-01/07, CFG-03/05/06; Q-SEC-01/02/03/06/07/08/09.

Use an already-provisioned, documented synthetic local qualification fixture: persisted active Master, admitted deviceA, enabled local employeeA, current sessionA and activated scopeA policy. The operational actor has only explicit stationA KITCHEN_TASK/PERFORM; no inventory/catalog/owner-order/financial/cost grant. A separate authorized evidence reader may observe stock/issue/history facts; its grants are not prerequisites on employeeA.

Required independently reset variants:

- Genuine qualified legacy profile -> successful version-2 false response.
- Genuine qualified normalized profile -> successful version-2 true response.
- Unqualified/inconsistent profile -> failure, never successful false or guessed route. Exact profile-qualification provisioner and failure code are absent.
- Null station targets, only stationB targets, wrong named employee, wrong branch/company grant, inventory-only grant, and matching explicit DENY even alongside ALLOW -> refused protected read, with DENIED for station permission denial. No successful Boolean or unauthorized fields.
- Session revocation/expiry, device/actor/scope custody mismatch or unavailable current Master authority -> refusal through the applicable declared session/authority channel; never a cached successful profile.
- Reuse of a captured stationA authorization with stationB/another scope/actor/query -> refused.
- A narrowly allowed station read does not authorize the existing inventory profile read; that broader read retains its own contract.

Successful data exposes only version/normalized inside the declared ReadReply.Data wrapper. Wrapper branch revision/time are separate observation metadata. No stock quantities, item/cost/customer/owner-order/task fields are exposed. Every read has zero command/ingredient/task/job effects.

Repeat with healthy LAN and BASE-OFFLINE N1/N2, including startup without WAN, real protected one-device access and real admitted remote access. This does not require or simulate new central enrollment. Initial central enrollment and server verification remain separate held obligations.

## KRT-I02 — durable stage, original history, Start/Ready and recovery (BLOCKED)

Layers: L2/L3/L4/L5 and required native L6 variants. Prerequisites AUTH-PROFILE-FIXTURE, STORAGE-RPC-FIXTURE, ORIGINAL-HISTORY-OBSERVATION, FAULT-RESTART-FIXTURE. References: ROUTE-FRESH/SAVED; STATION-WHOLE/AUTH; ORIGINAL-MASTER/IDENTITY/KITCHEN; OWN-02/07, KIT-02/14, REL-03/04/08/10, UX-06; Q-DB-03/04/06/09, Q-SEC-04/06/09, Q-RES-02/04/09/13, Q-NAV-07.

1. Stage fresh legacy and normalized START/READY on separate reset snapshots. Before submission, a fresh authorized durable observation must prove the chosen original ID/employee/profile/exact saved bytes. Restart the actual client; recover that same staged record before submitting. Routing/staging has zero business effects.
2. For each saved direction, change the active branch stock profile after save. Submit and recover the same original command/profile/body/actor. Drop the response after actual outer commit, restart the actual Master/client, then concurrently retry/lookup under the same identity. Recover one original committed result and original actor; no additional ingredient issue, preparation ticket or independent operation. Same ID with another body/actor is rejected/denied without mutation.
3. Required START success: existing stationA QUEUED task becomes STARTED; stationB remains QUEUED and preparation becomes PREPARING. Existing CANCEL_PENDING preparation, if supplied as an independent START snapshot, remains CANCEL_PENDING; this is not a cancellation mutation test. Result code is food.started.
4. Required READY success: stationA STARTED -> READY. If stationB is QUEUED, preparation remains PREPARING; if every other required captured task is READY, preparation becomes READY. Result code is food.station.ready. Readiness is not pickup/service or collection.
5. In every accepted Start/Ready variant, existing stock remains bread 8 and meat 1200 g, the single original issue/allocation is unchanged, exactly two captured station tasks remain, and exactly the baseline durable preparation/delivery intent remains. No added issue, stock/cash movement, pickup/served transition or new delivery job occurs.
6. Activate a station DENY after profile/save but before protected submission: no proposed task/preparation/stock/job effects. Preserve saved original identity. Separately revoke after an original commit: lookup/result disclosure is refused under current authority, while original durable facts remain unchanged. Restoring explicit lawful access may disclose the original committed result; it does not replay effects. Saved bytes and earlier display grants cannot preserve authorization.
7. Stale expected order/portion coordinates reject without proposed business effects. Incompatible profile/codec capability or lost/uncertain storage cannot reinterpret saved history as the other route. A missing result is not license to generate a replacement ID.
8. Repeat supported production SQLite drivers, fresh-connection/process recovery, protected one-device and admitted RPC paths, N1/N2 ordinary local operation, N3 disconnect/reconnect, N4 duplication/concurrency/lost response, N5 I/O failure/process termination, and N7 activation. Required Windows/macOS/Android/iPhone/iPad roles, native storage/lifecycle and owner manual acceptance remain unverified until actually executed.

No exact post-commit numeric generation is invented where the public contract gives none. Assert the stated state transitions, original revision coordinates, result codes, exact unchanged numeric stock/counts and identity/history. The wider migration/backup/platform gates retain their full original requirements; this bounded case is not their full completion.

## Missing prerequisites and completion limits

| ID | Exact missing public fixture/binding |
| --- | --- |
| CLIENT-FIXTURE | Supported construction of the real client staging boundary with synthetic display/capability/read reply ports and captured public outbound requests. Calling a fake workflow port proves nothing about production staging. |
| PREPARED-READ-FIXTURE | Genuine Master-created ReadContext and public PreparedRead.requirements observation for current scoped employee/station/query authority. Its internal constructor cannot be bypassed. |
| AUTH-PROFILE-FIXTURE | Documented genuine synthetic local admission/employee/session/policy provisioning plus qualified legacy/normalized/unqualified/inconsistent stock-profile inputs. No new provisioner/action factory is declared. |
| STORAGE-RPC-FIXTURE | Actual production SQLite/driver/transaction and protected same-device/admitted RPC bindings, independently authorized committed-data observations and exact environment/revision. |
| ORIGINAL-HISTORY-OBSERVATION | Authorized per-operation original actor/command profile/canonical saved bytes or body digest observation in durable original client/Master history. Summaries, task state, stored result bytes and journal owner identity are insufficient. |
| FAULT-RESTART-FIXTURE | Deterministic real commit/response-loss/storage uncertainty and actual process/native restart bindings with independent durable evidence. No production fault witness is declared. |

An independent fixed query-digest golden is missing, but not a prerequisite to finish P01–P05's stated constructor/codec/relational oracles. It is required before claiming a fixed canonical digest golden proof. Cross-layer malformed reply/profile qualification error codes require observable public clarification before exact code assertions can be added in a separate version.

Owner hands-on local acceptance and separate explicit approval precede central implementation/verification. Central-only enrollment/backend checks remain deferred; current local Master, persistence/RPC and mixed scenario duties remain required. No unrun/blocked/central-deferred variant is passing, and no broader Kitchen cancellation/financial work is claimed by this candidate.
