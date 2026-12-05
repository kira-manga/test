# Local warehouse directory RPC workflow

Bounded development scope under #19/#16/#49/#50: browse and inspect the warehouse
directory, create a warehouse or rename its existing names, retain the original
submission, recover its actual result and explicitly acknowledge that result.
This is not complete stock, transfer or warehouse-retirement functionality.

## Shared and native boundaries

Use the existing common configuration, authentication, session and durable-intent
workflows. An explicit WAREHOUSES attachment selection installs only warehouse
directory reads and configuration actions. Platform adapters supply genuine
protected device credentials, exact actor/device/branch intents and retained native
lifetime. Both native custody dispositions must be explicit; transport readiness
or a selected workflow grants no authority. Existing supplier and authentication-only
selections retain their behavior.

Reuse the existing version-1 business request/result carriers, 52-byte access
bearers, bounds and NeverReinvoke semantics. Add separate `pos.warehouse.read/1`,
`pos.warehouse.execute/1` and `pos.warehouse.lookup/1` routes. Existing
`pos.business.*` supplier routes and all persisted formats remain unchanged.
The actual original Host/Client owns calls, scopes, cleanup and confirmed close;
no detached RPC facade, synthetic authority or maintained library fork is allowed.

## Current Master authority

The Master independently validates the current employee, session, device admission
and activated policy at protected operation and private-disclosure boundaries.
Warehouse reads require CATALOG_READ/PERFORM; configuration requires
WAREHOUSE_CONFIGURE/ADMINISTER with the actual resource and original revision.
Recovery requires current original-result recovery permission and original
ownership, not permission to create a new warehouse. Login, cached grants, Client
UI restrictions and revocation acknowledgements never replace Master checks.

Each route fixes its warehouse profile independently of untrusted request data.
Supplier, tender, sales-route, SKU, receiving, physical and approval-selector
requests cannot acquire warehouse authority through a shared configuration key.
Revocation/commit and output-cutoff rules remain the existing authoritative rules.
Already committed results remain durable; revocation is neither rollback nor retry
permission. Retired/replaced connections cannot publish late private results.

## Directory and command behavior

Preserve the existing warehouse ID, two-language names, active flag and optimistic
expected storage revision. Names retain their existing 160-character per-language
bounds and control-character rejection. Reads use the existing warehouse query,
direct ID or 1–50-entry keyset pages, explicit continuation and observed revision.
Validate complete pages before filtering/presentation; malformed data or refusal
must not become an empty successful page. No barcode or unrelated selectors apply.

Creation uses no expected storage revision; editing binds the actual displayed
warehouse and expected storage revision. Stale edits preserve the original request
and return the actual recorded refusal rather than silently replacing its revision.
Setting active=false retains the existing `warehouse.controlled_retirement_required`
noncommitted result: disabling needs a separate stock/obligation-aware procedure.
Do not turn directory configuration into warehouse retirement or fabricate success.

## Original submission, recovery and acknowledgement

Save one immutable normalized operation in the genuine exact intent journal before
dispatch; confirm durable dispatch before invoking the mutator. Repeated/edited UI
input cannot rewrite that original or mint a replacement over unresolved work.
Master effects, result, audit and outbox commit atomically before success.

Lost delivery, cancellation, decoder failure and failed result retention preserve
uncertainty. They are not authoritative absence, rejection or permission to invoke
again. Explicit recovery uses the saved identity/digest and current original owner;
another actor or same-coordinate successor cannot adopt it. Acknowledgement clears
only the displayed, genuinely retained terminal result after durable matching
acknowledgement. It cannot clear another original or unresolved physical evidence.

## Completion and verification

Required focused unit and non-device production-integration checks, source review
and complete production/platform wiring remain implementation obligations. Controlled
ports or passing compilation alone do not establish genuine persistence, admitted
RPC, current authority or restart. Preserve independently frozen expectations and
report supporting coverage separately from whole-workflow qualification.
Deferred emulator/simulator/device runs belong in #63; owner acceptance is #61.
Missing native composition and failed required non-device tests stay in #56/#57/#59
and the implementation owners. Central implementation and verification remain held.
