# Local supplier RPC workflow — version 1

Required observable behavior for the next bounded #49/#50 workflow, with #59
production integration. This is not an implementation or completion claim. Reuse
the original supplier/configuration and operation-recovery requirements; this
profile does not replace the remaining POS business workflows.

## Scope and availability

An authenticated, admitted additional Client of the actual original branch Master
may browse a bounded supplier page/detail, create or update a supplier's localized
names and active flag, observe the original committed/refused result, recover the
same operation after uncertain delivery and acknowledge its displayed result.

Only this implemented supplier profile may be advertised by the limited attachment.
Shared configuration keys or received employee grants do not enable other catalog,
purchasing, stock, payment, invoice, approval, administration, reporting or physical
workflows. Missing required integration is unavailable, never an accepting mock,
empty successful page, synthetic receipt or fabricated healthy Master.

Reuse the same common business/session/workflow implementation on Android,
Desktop and iOS. Native code supplies genuine protected storage, keys and lifetime
adapters. Android remains API24+; missing Apple/desktop native composition is not a
passing platform result.

## Identity and current authority

Requests run through the actual retained, selected original Host/Client and exact
physical attachment. Discovery, an endpoint, transport READY, caller actor/device
fields or cached policy cannot establish identity or authority. Device admission
and authentication exchange scopes are not business scopes.

The Master independently checks current employee/session/device/activated-policy
state and the requested resource for execution, recovery, controls and private
result disclosure. Supplier reads require current purchasing-read permission;
supplier mutation requires current supplier-administration permission. Original
result recovery requires its current recovery permission and original ownership.
A read grant, administrative grant or successful login cannot imply the others.

Revocation must fence the authorization-to-output-commit interval, not merely
update Client UI. Grants-only changes may preserve identity/status availability
but cannot preserve unauthorized supplier disclosure. In-flight, duplicate/status,
cancel/receipt and reconnect/restart paths must retain the same rules. Already
committed business results remain durable; later revocation does not undo them or
permit moving their original actor/identity to a replacement session.

## Data and persistence

Preserve the existing supplier names/active and optimistic expected-storage-revision
rules. Names are bounded to 160 characters per language, without control characters.
Pages are bounded to 1–50 entries with an explicit continuation and observed branch
revision. A changed revision across pages is not silently one immutable report.
Malformed, unsupported, corrupt or unauthorized input/results return truthful
unavailability with no partial private projection or business effects.

Mutation staging and dispatch are durable in the genuine exact actor/device/branch
intent owner. Do not borrow cohost credentials, reuse the credential file as an
intent journal, infer pristine history from absence or substitute an in-memory
pending list. Native enrollment/reopen/recovery must preserve original keys/history
and confirmed-close invariants. Credentials and passwords never enter ordinary
intents, logs, drafts or exports.

The Master performs the actual normalized supplier command and commits original
result/effects/audit/outbox before success. Preserve immutable operation identity,
semantic digest, original actor, optimistic revision and durable deduplication.
Transport deduplication is not business idempotency. Lost delivery, decoder failure,
cancellation or disconnected storage is not authoritative absence or rejection.

Explicit lookup/recovery of the saved original is distinct from replaying a stale
queued response under another session. Only a genuine current authoritative lookup
may establish absence; caller bytes cannot manufacture that fact. Do not weaken
existing initial-dispatch/continuation rules to accommodate a missing transport.
Acknowledgement clears only the appropriate displayed original; uncertainty remains
discoverable. Restart must preserve the original pending/result state without
automatic login, financial resubmission or replacement empty history.

## Compatibility and verification

Use official P2pKit, additive versioned descriptors and strict bounded codecs.
Preserve existing domain, credential and operation identities/formats. Account for
actual outer encoding overhead in finite wire limits; do not silently truncate,
change domain limits or turn oversized/unavailable data into complete empty success.
Transport DTO decoding is not independently authenticated authority; production
reconstruction must be tied to an actual qualified delivery and its captured
request, original actor/operation and current retained owner.

Development completion requires the whole above production workflow, source review,
independently designed unit and required non-device integration tests. Include
actual persistence/RPC/application behavior, fresh resource authorization, races,
wrong-owner/scope/input, duplicate/retry, original recovery and restart. Controlled
codec/port tests are supporting only and cannot qualify genuine native custody or
Master/RPC persistence. Deferred installed/emulator/physical testing is #63; owner
acceptance is #61. Central implementation and verification remain held.

## Requirement references

- [Protected reads](LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md).
- [Exact RPC physical session](LOCAL-RPC-PHYSICAL-SESSION.md) and
  [original employee identity](LOCAL-RPC-IDENTITY-v1.md).
- [Authentication attachment](local-application-authentication-attachment-v1.md)
  and [authentication exchange](local-rpc-authentication-exchange-v1.md).
- Original production architecture §§7–8, domain/contracts §§5–6, company policies
  and catalog §§1–2; acceptance OWN-01/02/03/07/10, CFG-03/05/06/07, REL-03/09/10
  and applicable original supplier/purchasing scenarios. Preserve the complete
  original scenario set; these references are not new passing evidence.
