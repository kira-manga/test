# Purchasing documentary intake — proposed contract v1

Scope: purchasing documentary intake (#52 under #21). This is a behavior proposal,
with independent cases in [cases-v1.md](cases-v1.md) and synthetic data in
[fixtures-v1.json](fixtures-v1.json). All application cases are **NOT RUN**. The
bindings below need resolution before implementation/execution; this document does
not declare purchasing, owner acceptance or platform readiness complete.

## Requirements used

| Citation | Requirement and relevant source sections |
| --- | --- |
| PUR | [Purchasing and receiving](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), §§1–2, 8–9: separate documents/effects; receiving-master authority; retain actual supplier claims and originals; scoped, bounded, independently retried attachments; required evidence durable before the affected action; operation/result/audit/outbox recovery. |
| POL | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2, 8: current activated permissions, explicit limits/evidence rules, separate cost/export access, private recovery and truthful local status. |
| BLUE | [Domain and contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 3, 4.8–4.9, 5, 7–8, 10: original external references; versioned exact-byte content hashes; trusted scope; original actors; attachment capture/transfer/retention states; durable command identity; immutable retained history; complete recovery dependencies. |
| ARCH | [Production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §§7–8, 11, 18.4–18.7, 19: admission/session/current rights, account switching, master confirmation boundary, bounded integrity-checked transfers, retained outcomes and disclosed recovery gaps. |
| SCEN | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): local portions of PUR-02, PUR-07, PUR-09, PUR-16; REL-03/04/09/10; CFG-05/06/08; TAX-07; UX-05/06/07. Intake alone does not satisfy these complete scenarios. |
| QUAL | [Test and quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–12, 14: L1/L2/L3/native layers; N1–N5/N7 variants; Q-DB-02/03/04/06/09, Q-SEC-04/06/07/08/09, Q-RES-02/04/08/09/13, Q-NAV-04/06/07 and Q-UX-01/02/03. |
| OWNER | [Independent verification directive](../../requirements/OWNER-DIRECTIVE.md), test-design separation and failure coverage; [device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md): required non-device integration, separate unrun device/owner campaign, retained expectations and held central work. |

## Smallest complete connected workflow

1. An admitted device with a current enabled branch-local employee session opens
   intake for its trusted company/branch and an already usable scoped supplier.
   Capture the supplier's original reference and available document date/type;
   preserve original spelling, leading zeros and supplier assertions. A normalized
   search key is separate and versioned. No PO is required. An optional typed
   reference to an existing document must resolve within its permitted scope;
   supplier-written text is not proof of such a relationship.
2. Import an actual file, or use a qualified native capture source. Save the
   original operation identity and originating account before the first mutating
   request. A selected URI, thumbnail, preview, metadata-only row or private client
   draft is not a durable branch original. Camera output is an original digital
   capture of the paper; neither that claim nor a hash authenticates the supplier.
3. The active master checks current session/device/action permissions, scope,
   revisions and declared capture bounds. **Captured at branch** requires the
   complete original bytes in durable branch-owned storage, a verified exact-byte
   hash with algorithm/format version, byte size/media type, stable document ID,
   supplier/scope/purpose, schema version, original actor/operation/authority/
   journal origin, commit time and any supplied source date. Its durable result,
   audit/journal and required later-copy obligations agree with the saved original.
   No success may expose a committed reference to missing or incomplete bytes.
4. The user can locate the capture, reopen its permitted details and retrieve the
   exact original bytes through protected local paths. Show local capture and
   later-copy states separately. **Captured at branch** never means **Received**,
   **Invoice recognized**, **Paid**, or **Evidence accepted/qualified**. A healthy
   provisioned master can complete this flow without WAN or standby. An unreachable
   master leaves a protected private pending capture, with its original identity.
5. Add each supplemental attachment as a separate bounded, durable operation with
   its own identity, originating actor, owner/purpose, byte/hash/version metadata,
   access/retention classification and local capture/transfer state. Retry or fail
   one attachment independently. An optional image or failed later copy does not
   undo the committed original or require internet. Count/aggregate capacity is
   enforced across concurrent additions, not just in the screen.
6. Back/cancel, account changes, lost replies and restart preserve the original
   outcome. Before submission cancellation creates no branch capture. Once a
   request might have committed, recover it under the same operation identity;
   cancelling the screen cannot declare failure or erase a committed original.
   Correction captures a new, explicitly linked original with a reason. It does
   not replace the earlier bytes, attribution, reference or historical links.

This flow includes source selection, durable capture, recovery, permitted lookup/
retrieval and separately durable attachment addition. It introduces no invoice
matching, settlement, supplier-directory publication or new central service.

## Observable invariants

| Area | Required behavior |
| --- | --- |
| Original integrity | Retrieve exactly the committed bytes, including encoding and line endings. Hash those bytes, not a preview, normalized text or platform object string. Editing/moving the external source after capture cannot change the branch original. Corrupt/truncated/unavailable stored bytes are an integrity/history exception, never accepted evidence. Derived previews remain separate. |
| Scope and rights | Effective scope/actor come from trusted admission and local session. Check current rights on capture, attach, list, direct ID, original-byte retrieval, export, subscriptions and recovery. Quantity/report access alone does not expose costs embedded in a supplier original. A central-human or service identity does not acquire employee rights. Missing grants/limits never mean unrestricted authority. |
| Revocation and sessions | Serialize activated revocation with commit: a committed permitted capture survives with its original actor; fresh denied work has no capture effects. Logout clears private views and late callbacks; the next account cannot adopt another account's pending capture or retrieve its private bytes. Explicitly scoped recovery is separate from full operating rights. |
| Duplicate/retry/conflict | Matching operation identity/semantic content returns one original durable result. Changed payload, actor or scope under that identity conflicts or is denied. Distinct operation IDs are not transport retries. Identical hashes or similar supplier references may flag a duplicate candidate; they do not establish invoice identity/global uniqueness or authorize deletion, overwrite, payment or stock compensation. |
| Required versus optional | The primary original is always required to call a record captured. Other evidence is required only by an explicit action-specific activated rule. Intake may retain a supplier claim while later arrival evidence is missing: it must disclose incompleteness and must not qualify/post the affected action. Merely attaching a file does not satisfy inspection, authenticity, approval or missing-history requirements. Missing qualification rules remain unresolved, not accepted defaults. |
| Bounds and persistence | Establish finite original/per-attachment/count/aggregate/transfer/decoding limits and permitted content classes before accepting content. No numeric production values are supplied here. Missing capture bounds block this capture with a corrective action while leaving unrelated checkout usable. Interrupted/truncated transfers never expose a complete attachment. Never discard committed originals, uncopied evidence or unresolved work just because retries stop. |
| Original-history dependency | A later consumer must resolve the actual scoped retained original, its exact hash/format/schema and original operation/actor/origin, applicable evidence and any linked original history. Supplier/account/policy edits do not rewrite it. Restored history must disclose missing components/tails; an ID, summary, fabricated history provider or successful backup job is insufficient. Preserve readable old representations and original hash semantics under supported migrations. |
| Business effects | Every capture, attachment, retry, correction, denial, cancellation and recovery has zero delta to physical/sellable/quarantined/rejected custody, inventory value, reservations, PO remaining/consumed/pending-inspection allowance, receipt posting, recognized invoices/payables, invoice allocations, supplier settlements/advances/credits, drawer/safe money and selling prices. Document/audit/recovery records are the only intended additions. |

## Bindings still unknown

| ID | Decision needed before the dependent behavior is implemented or executed |
| --- | --- |
| B1 | Concrete capture/read-original/attach/retrieve/export/recovery grants, owner visibility, mandatory editable metadata, supplier-directory identity mapping and any approval required specifically for capture. Restrict this workflow to an already usable supplier; creating/publishing suppliers is outside this proposal. |
| B2 | Supported import/capture formats and native source adapters; exact hash algorithm and hash-format/semantic-digest versions; stable command/read/result/attachment schema and migration compatibility. SHA-256/text fixtures are synthetic design data, not production format selection. |
| B3 | Finite configured original/per-file/count/aggregate/transfer/decoding bounds and their provisioned source. The synthetic boundary profile in the fixtures is not an owner/company limit. |
| B4 | Which later affected actions require which evidence, accepted evidence purposes/classes, who qualifies it and which current policy/history facts are necessary. Capture conveys availability/integrity only; no accepting default or qualification implementation is proposed. |
| B5 | Retention periods, unresolved-history protection/legal hold, archive usability and separately authorized redaction/disposal. No deletion time or purge workflow is invented. |
| B6 | Actual original/history query bindings and supported old readers; normalized supplier-reference/version rules and documentary duplicate-warning presentation. Invoice uniqueness/reconciliation remains the later invoice workflow. |
| B7 | Native supported minimum OS/architectures, chooser/camera permissions where supported, crash-safe storage, protected caches and backup coverage. All agreed platforms/roles remain required; minimum versions and successful native behavior are unknown. |

The unblocked implementation boundary is the connected local capture/retrieve/
attach/recover workflow once B1–B3 are concretely bound. Missing later arrival
qualification, invoice or central bindings must not prevent saving an otherwise
authorized original, nor be replaced by fabricated accepting values. Resolve B4–B7
for their dependent consumer, retention, compatibility and native claims. Preserve
this version; any contract/oracle correction needs a separate version and rationale
before execution, with earlier expectations/results retained.
