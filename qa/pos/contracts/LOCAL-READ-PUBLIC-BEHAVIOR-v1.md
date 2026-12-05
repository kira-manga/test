# Local protected read public behavior v1

Requirements/public contract only. No implementation source or explanation is included.

- An authenticated branch-local UI or client requests a **named, versioned typed query** with bounded inputs. It cannot assert its effective actor, branch scope, permissions or policy revision. Query names are registered by the service, not a caller-selected raw table/SQL/projection.
- Every response requires current local account, interactive session, admitted device and activated policy; expired/revoked/disabled access must not expose a partial result. Prior successful authentication or a cached list of permissions is not current read authority.
- Record ownership and company/branch/report scope apply to list, direct ID, subscription, cached view and export as specified in the original plan. Quantity access does not grant costs/margins/export. Query normalization cannot turn read authority into mutation, approval or cross-company access.
- Read projections observe a coherent branch-state cut and report its branch revision. When paginating across requests, a changed revision must not be silently represented as one coherent immutable report. Pages are bounded and have an explicit continuation; neither corrupt storage nor unsupported query behavior may be silently reported as a complete empty collection.
- Read inputs use a separate identity space from command/recovery inputs. Reading never creates a sale, stock issue, payment or other business mutation. Required security/export audit events are not business effects.
- Data may be disclosed only after the complete database operation succeeds, current authorization has been rechecked as required, and the service still owns the response context. Cancellation, storage failure or revoked context must not leak provisional/private data. A lost query response can be safely repeated with fresh authorization; it does not authorize repeating a financial collection.
- A retired/unqualified authoritative service must not masquerade as a current healthy master. Explicit stale/offline displays, if provided, must be identified and scoped rather than silently reused as authoritative current results.

Original authority: POS_PRODUCTION_ARCHITECTURE_PROPOSAL §§7–8 (accounts/current command/read permissions); POS_COMPANY_POLICIES_AND_CATALOG §§1–2; POS_ACCEPTANCE_SCENARIOS OWN-02/03/07/10, CFG-03/05/06/07, TAX-07/09, UX-08; POS_DOMAIN_AND_CONTRACT_BLUEPRINT §§5–6.
