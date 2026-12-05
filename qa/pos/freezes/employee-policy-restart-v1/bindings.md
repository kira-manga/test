# Observable bindings still required

The assigned sources specify these required behaviors, but do not specify all
production fixture, request, observation or fault contracts needed to freeze an
executable test. The business assertions are **READY_FOR_FREEZE**; they do not
depend on inventing those APIs or inferring them from code. All execution bindings
are **UNBOUND**; none is an implementation finding or test result.

| ID | Required behavior-only contract | Cases affected |
| --- | --- | --- |
| B01 | Legitimate employee-policy authoring/activation boundary: supported bounded local action, trusted author/delegation, declared target/activation unit, expected/current target revision, complete active policy and refusal observations. Specify duplicate input identity, concrete invalid inputs and actual durable target-policy observation independent of client caches/ACKs. Cross-account grouping is semantically UNBOUND: no source/input puts F and E in one package or transaction; this design asserts per-target complete-policy atomicity only. A local package-consumer fixture is separately UNBOUND until genuine authenticated synthetic material is available; central publication/backend/status verification remains held. No policy API name or shared F/E revision is assumed. | EPR-01–06 |
| B02 | Genuine initial provisioning and later employee enrollment/credential activation: public supported synthetic fixture lifecycle, bounded account/role/credential inputs, usable local authentication, how to observe later E's retained account and establishment history. Every case independently reproduces this common enrollment/paid-original fixture. Also bind genuine paid-retail original/collector/portion creation and capture. Direct DAO insertion, fixture copying or directory-only evidence does not establish enrollment or genuine Finalize. | EPR-01–06 |
| B03 | Current account/session/device/authentication and result-recovery boundary: production bindings for proposed auth.me/login/refresh/revoke and account/admission disable; safe concrete refusal/status shapes and actual current-state/rotation-lineage observations. State how any policy-triggered session invalidation is observed; the frozen business oracle does not require old-session continuity. Bind explicit scoped supervisor operation-result recovery, its permission and exact authorized receipt projection/audit; RETURN_LOOKUP documentary access is not assumed to grant unrestricted operation.get. | EPR-01–06 |
| B04 | Native durable-state and lifecycle setup: actual supported production SQLite/protected-key providers, real fresh-process launch/reopen on each platform, same-branch identity/authority proof and independent durable result/policy/receipt/audit/outbox observation. State the permitted fixture/fault mechanism without exposing secrets or private machine paths. A fresh object or controlled store is insufficient. | EPR-01–06 |
| B05 | Protected report/cost access and associated report UI observations: public read/direct-ID/export/subscription procedures, exact permitted quantity-only versus revoked cost/margin projection, report subscription enforcement/cleanup and report-cache behavior. A receipt query cannot supply this missing report boundary. Bind report permission representations without guessing action IDs or field names. Ordinary receipt/editor and authentication observations in other cases do not imply a B05 report requirement. | EPR-03 only |
| B06 | Observable production failure/ordering controls: bounded barriers that prove revocation/authorization/business commit cuts, real response loss and process termination after a proved durable commit, supported missing/corrupt/unreadable/uncertain protected-state faults and retained result/lineage observations. Specify stable unavailable/uncertain distinctions. Do not use sleeps, a fake transaction callback or an in-memory service to claim these boundaries. | EPR-04/05/06 |

The concrete RECEIPT command/query names, version, request fields, grants,
read purposes, exact immutable timestamps/quantities, and no-effect rules are
already bound by its public contract. Quantity serialization must use the
supported exact normalized base-unit representation; the fixture's semantic
quantity entries are not a new wire schema.

B01/B02/B03/B04 apply to all six cases. B05 applies only to EPR-03's report/cost
assertions and associated report UI; B06 applies to EPR-04/05/06. These dependencies
match the explicit case prerequisites and outcomes. A shared policy fixture that
mentions cost grants does not by itself add report execution to EPR-01 or EPR-02.

## Semantics versus execution details

Requirements-level decisions already fixed: activated policy governs every
protected action/query, current state is checked at the authoritative transaction,
partial/refused changes cannot replace a target's healthy complete policy, a current denial wins over
historical grants, and already committed results/evidence remain. The missing
bindings cannot be answered by allowing privilege restoration or weakening these
results. No additional owner decision about those expected business behaviors is
needed for this focused specification as scoped to each declared activation unit.

Cross-account grouping is an unresolved semantic boundary, not merely a wire
detail. ARCH §14 step 5 states “Activate a valid package atomically and record its
effective local revision”; BLUEPRINT §4.1 ConfigurationRelease states “Staged then
atomically activated.” Neither states that the independent F/E changes in this
fixture belong to one such package. BLUEPRINT's AdministrativeCommand identifies a
target branch/resource, and AUTH-STORAGE's `effective_policy` profile is keyed by
local actor. The supported assertion is complete-policy atomicity within a bound
target activation unit. Legitimate intermediate F/E combinations are allowed and
retained. No all-employee atomic transaction is asserted. Any future assertion
about a shared F/E bundle requires its own explicit behavior contract and versioned
fixture; it is outside these ready business expectations.

The exact policy-management/enrollment API, revision/status serialization,
revoked-session error code, report projection, native lifecycle/fault controls and
explicit supervisor recovery wire permission are not supplied. Those are concrete
bindings, not permission to invent policy semantics. Old-session continuation is
not assumed: stale state cannot authorize work, and positive probes use a proved
usable current local session. A supervisor sees only the exact currently granted
receipt-result projection. A branch does not need to know an undelivered remote
change. Required execution scope is delegated local activation and local Master
enforcement. Central-origin publication, backend/status verification and real
central service execution remain held; a local authenticated-package consumer
check cannot claim those results. These boundaries keep the frozen oracle
independent of unbound details.

Report **READY_FOR_FREEZE** for these business assertions and **UNBOUND / NOT_RUN**
for the missing executable/native/RPC observations. Do not claim passing production
integration or complete local readiness until the relevant bindings are provided
and actually exercised.
