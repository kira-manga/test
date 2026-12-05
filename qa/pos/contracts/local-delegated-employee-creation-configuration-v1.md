# Delegated employee-creation authentication configuration — v1

This is a production behavior contract, not an independent test design or an
execution record. The original company policy requirements remain authoritative.

A delegated creator must have current interactive branch-account administration
for the exact requested target. Requested ALLOW grants must separately fit one
current matching grant and its explicit transfer ceiling. No configuration choice
replaces either check or constitutes authority to create an employee.

`ActivatedLocalPolicy.employeeCreationConfiguration` optionally supplies a
company-defined catalogue of complete authentication profiles. Absence authorizes
no authentication configuration for creation. The catalogue is effective only
when obtained from the actual current protected policy; constructing, decoding or
copying it produces DATA. The actual writer must repeat the complete checks.

Each profile specifies concurrent sessions, the complete throttle policy, access
and work lifetimes, and the complete optional manager-approval policy. Every field
must match one profile together. Values from separate profiles cannot be combined.
No application-invented ordering of security parameters treats an unlisted tuple
as stricter or permitted. Values are explicit company selections, not role-based
security defaults.

A profile may restrict the recipient to one exact account ID. Any nonempty named
self-approval action set requires that recipient. A generic profile cannot grant
self-approval to a future arbitrary employee. These named exceptions must be
included in the company head's complete policy review. Ordinary action grants,
request/approve/perform permissions and creation authorization remain separate.

An onward creation catalogue may include only exact choices already retained by
the creator. It cannot add a recipient, exception or parameter tuple. Onward action
grants must independently satisfy their original transfer ceilings.

The catalogue is immutable, bounded to 64 profiles and 64 KiB, canonical and
versioned. It rejects duplicate profiles and unknown enum names. Profile order
has no authority meaning. Those storage bounds are implementation capacity, not
company security settings or a permission ceiling.

Protected policy uses an additive v3 envelope around the original v1/v2 policy.
Complete enrollment and policy-replacement definitions carry the catalogue in
separate v2 semantic envelopes. With no catalogue all original encodings remain
unchanged. Original request digests and signed definitions still bind the entire
canonical protected policy. An older reader cannot interpret a new extension as
an older, less restrictive policy. The frozen founding-installation v2 packet
cannot represent the catalogue and refuses it instead of dropping it; a later
complete policy activation is a separate named-head action. No Room schema change
or schema 6-to-7 migration is introduced.

Remote display snapshots and the encrypted enrollment request journal preserve
this DATA. A client cannot use a copied catalogue or an input-review response as
Master authority, durable absence, a native permit or permission to redispatch.
Complete policy authoring and review explicitly show the profiles and named
recipients; no existing profile is inherited into a fresh complete replacement.

The Room input review reads the creator's current protected policy in its guarded
transaction and requires its exact policy revision. A missing or nonmatching
catalogue returns `CONFIGURATION_DELEGATION`; it creates no account, token,
credential, business result or native event. Authorization, currentness, absence,
canonical-input and admission checks remain required. The read frame preserves
its zero-write and confirmed-completion checks.

Actual audited native employee creation, original lookup/cancellation, cold-seed
and chronological operator history, atomic writes, client original journal,
creation RPC and shared creation presentation remain separate unfinished work.
This contract supplies no accepting native provider or creation writer.
