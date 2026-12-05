# Context identity clarification — version 1.1

**Separately frozen clarification · 5 November 2026 · NOT RUN.**
The version 1.0 files and original discrepancy-capture freeze remain unchanged.
This clarification distinguishes input meanings; it does not change their numbers,
authorize allocation consumption, or replace SIDC-02.

## Two different kinds of reference

| Input meaning | Required behavior |
| --- | --- |
| An explicitly selected **authoritative original PO/line/branch-allocation identity**, presented as a real linked context | Resolve and validate the actual entity, relationships and scope. Do not accept a nonexistent or unauthorized target as that valid link, silently replace it, or discard the requested link while reporting its successful capture. This is the meaning of the invalid context in SIRD-02(a)/(b). |
| The supplier's **literal documentary reference**, including text that has no corresponding internal PO | Preserve the original supported text as supplier evidence. Its failure to resolve to an internal PO is not, by itself, a reason to reject an otherwise valid actual claim. Keep unresolved association/unmatched status explicit; do not infer a valid entity, approved mapping, receipt or authority from the text. |

The original blueprint §2.1 distinguishes `DomainId` (line 31) from original
external-reference strings (line 41); §§2.2–2.3 (50–64) require verified scoped
relationships. Original purchasing §5 (63–65) requires saving the supplier's
actual discrepant claim, and §3 (41) allows an invoice without arrival/matching.
Those sources **do not require a supplier's literal reference to resolve to an
internal PO**. The immutable-evidence command requirements in §9 (109–114) do not
turn external text into an internal foreign key.

For example, a supported literal `SUP-PO-00999` with no known PO is evidence, not
a nonexistent selected entity. It must not be used as SIRD-02's nonexistent-domain-
identity fixture merely because both happen to be represented as strings. Retain
the actual claim and its original literal reference with no invented association.
This does not waive ordinary authority, bounded input, duplicate-invoice or exact
quantity validation; it removes no original no-PO/unallocated requirement.

## Binding that remains unspecified

The originals do not name a shared-application field or define whether a particular
control carries an authoritative selection, external text, or separate alternatives.
Before executing SIRD-02, establish that its supplied invalid value actually asserts
an authoritative linked entity under the documented public contract. Do not infer
that assertion from a field name, string encoding or an implementation error.
If the distinction is not defined or observable, record a public-contract binding
gap; neither an invented rejection nor an invented successful mapping is justified.

Execution records must identify this clarification and retain any earlier result.
No execution has occurred, and no original or additive frozen oracle is rewritten.
