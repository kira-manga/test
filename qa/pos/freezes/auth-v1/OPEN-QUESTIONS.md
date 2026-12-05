# Auth v1 — decisions and contract gaps

Designer: `/root/qa_auth`. Status: **design only; no application execution**.

## Resolved requirements, not questions to reopen

- A branch account belongs to one branch. A shared person reference, admitted device, central administrator title or service identity does not grant cashier authority.
- A healthy already-provisioned branch runs without recurring central login/lease or optional standby. Local credential/session expiration is still enforced locally.
- Company ceilings, explicit denies, named self-approval and separate recovery delegation are mandatory. Missing monetary ceiling is not unlimited; explicitly selected no monetary ceiling is distinct.
- **Lead confirmed 24 October:** authenticated offline first-install provisioning is an optional deployment extension. Unprovisioned operation must fail closed; an explicitly synthetic already-provisioned qualification fixture can exercise real local behavior. This does not prove real central registration.
- **Lead confirmed 24 October:** signed synthetic qualification artifacts may exercise the real local validator/atomic policy activation. No fake central service, real central registration/distribution/ingestion or online management claim is allowed.
- **Read-contract correction resolved:** initial public v1 wording required an “interactive session” for every read. Originals require narrow unattended KDS/kiosk service sessions. Lead preserved v1 and published v1.1/provenance: current permitted human/service session of its declared realm is required; service identity never grants cashier/approver rights. Cases use v1.1, retaining the service cases.

## Owner decisions / external prerequisites

| ID | Dependency | Handling now |
|---|---|---|
| OWNER-EXPLICIT-CENTRAL-APPROVAL-AFTER-LOCAL-HANDS-ON | Owner must test local system and explicitly approve central/backend phase. | **Held.** Do not start central services, call remote endpoints, publish, push, deploy or migrate live state. Central portions remain deferred, not passes. |
| OWNER-LOCAL-DEVICE-HANDS-ON-ENVIRONMENT | Actual Windows/macOS/Android/iPhone/iPad models, supported OS targets and installed-device test access, plus any named input peripherals. | Design all required roles. Missing physical environment is unverified/blocked per run, never replaced by simulator/JVM proof. Actual launch selections are not invented. |
| Optional offline first install | Does a particular future deployment require the optional authenticated offline package? | No answer needed for unconditional local qualification. I037 applies only if the extension is offered; missing optional package does not block already-provisioned local operation. |

An empty `owner_decision_dependencies` on a local case means no unresolved business-rule decision is needed for that synthetic case. It does **not** mean required hardware is available or central work is authorized. Environment/contract blockers must still be recorded.

## Public behavior/configuration to freeze before affected runs

These are questions for the requirements/public-contract owner, **not requests for source, algorithms, existing tests or implementer reasoning**. Supply allowed behavior/configuration only. Do not alter expected results to fit implementation; any necessary clarification requires a preserved new design version. Other unblocked cases can proceed after freeze.

| ID | Missing precise contract / evidence | Independent constraint already fixed |
|---|---|---|
| D-AUTH-TIMING | Public configuration fields and time-boundary semantics for access, refresh, absolute work session, approval and restart-safe throttling. | Fixture explicitly chooses access 120 s, refresh/work-session absolute 900 s, 3 failures then 60 s lock, approval 60 s. These are synthetic settings, **not production defaults**. At expiry new protected access fails; restart/clock rollback never resets guessing or resurrects access. If configuration differs, do not silently substitute observed implementation values. |
| D-AUTH-CREDENTIAL-LIFECYCLE | Allowed local account activation/reset proof, required user-change state, revocation policy and safe canceled/lost-response recovery. | Profile alone is not credential. Reset must be controlled/scoped. Synthetic fixture explicitly selects reset revokes all existing sessions; original user/history remain. No plaintext credential synchronization/default administrator. |
| D-AUTH-LOGIN-NORMALIZATION | Login-key case/Unicode/whitespace rules and optional PIN presentation, password/PIN format and allowed bounds. | Freeze accepted/rejected vectors before testing; exact same login key is unique within branch. Do not invent a production password-length rule or treat a staff-directory record as sign-in proof. |
| D-AUTH-SESSION-MOVE | Public confirmed-move flow, session-limit representation and safe handling when new login/move reply is lost. | Default one interactive session/account and one user/UI. Same-branch device movement allowed without transferring cash. Explicit independent fixture permits two sessions; never a third or another branch. Atomic old/new session state. |
| D-AUTH-REFRESH-REPLAY | Is there an explicitly bounded lost-response recovery window, and how is reused refresh handled after successful successor use? | One transactional rotation lineage; no unbounded old-token replay or multiple independent sessions. Unrecoverable refresh may fall back to local re-login without cloud. No exact replay window is invented. |
| D-AUTH-NONDISCLOSURE | Public failure-code/message equivalence and independently reviewed timing/anti-enumeration budget. | Unknown identifier, enabled wrong credential, disabled wrong credential and unactivated wrong credential reveal no account existence/role/status. No need to force a particular code spelling or invent a latency threshold. |
| D-AUTH-PAIRING-CONTRACT | Public challenge lifetime, specific device/key/branch binding, retry semantics and unpaired bootstrap allowlist. | Replay/wrong key/branch cannot admit a new device; discovery/IP is not trust. Device and human authentication remain distinct. No numeric pairing TTL invented. |
| D-AUTH-LIMIT-REPRESENTATION | Public typed representation of absent limit versus explicitly authorized no monetary ceiling; applicable product/channel/reason/evidence fields. | Both amount and percentage ceilings apply. Omission/null/unrecognized sentinel cannot become infinity. No monetary ceiling cannot remove other constraints. |
| D-AUTH-CONFIG-TRUST | Public artifact schema/version and designated **synthetic** qualification issuer/trust material for real local verifier; supported dependency/activation result contract. | No direct database edit replacing validator, no fake central. Signed test artifact proves local verification/activation only. Invalid/incomplete scope/dependency leaves prior complete policy usable. |
| D-AUTH-SUPERVISOR-RECOVERY | Public narrow recovery projection/action for old unresolved obligations after account disable/revocation or epoch change. | Original account or explicit supervisor grant only; preserve actor, cash custody and stable operation. Evidence cannot be deleted or adopted by next user. New work remains denied; recovery is not unlimited cashier rights. |
| D-AUTH-OPTIONAL-FIRST-INSTALL | If advertised: public authenticated package schema, enrollment trust/target binding and safe replay/restart policy. | Optional extension only. Unconditional fresh install cannot mint insecure admin/master. Synthetic fixture is not real central registration. |
| D-AUTH-BOUNDARIES | Published request/credential/depth/bytes/page/stream limits and resource/anti-flood budgets. | Test at and beyond each frozen bound. No arbitrary numeric production size/latency chosen. Invalid request cannot bypass authorization, exhaust unbounded resources or return private partial data. |
| D-AUTH-LOCAL-QUERY-CONTRACT | Registry of named typed query/version/input schemas, explicit continuation/revision/error shapes; authentic human versus scoped service applicability. | v1.1 fixes semantics: current auth, coherent cut/revision, bounded continuation, separate query/command identity, no partial disclosure after failure/cancel/context loss, no fake complete-empty success. Exact wire names are not implementation-derived expectations. |
| D-AUTH-CREDENTIAL-KDF | Independently approved qualified credential algorithm/version/parameter and platform secret-store policy, plus non-secret qualification evidence. | Unique salts; appropriately expensive qualified verifier; no unsalted fast digest/plaintext/fallback default admin. Designer selects no arbitrary work-factor or library version. Full Q-SEC-10 review remains separate. |

## Deliberate coverage limitations

- 73 cases contain 27 business E2E and 46 production-path integrations. All remain `NOT_RUN`.
- Every OWN/CFG/UX/REL ID is mapped, sometimes only its auth/setup/identity intersection. `cases.json` lists exact limits; these are not 37 full-scenario passes.
- Complete return, kitchen, purchasing, stock/cash conservation, master fencing, backup, migration, reporting families, physical navigation/peripherals and whole-system load need the other independent suites and actual execution.
- True central-session tests require real approved central identities later. A fabricated central-looking token rejected locally is **not** proof of the real separated-realm integration.
- Qualified local provisioning does not prove company registration, legal/fiscal launch readiness, central recovery coverage or an absent independent copy.
