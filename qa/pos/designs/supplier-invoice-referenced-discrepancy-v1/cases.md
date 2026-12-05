# Referenced discrepancy cases — frozen 1.0

All three cases are **NOT RUN**. S is supporting; I is required; D is separately
tracked as described in the README. Reset fixtures between variants.

## SIRD-01 — Explicit original reference does not replace actual goods

**Sources:** purchasing §§3–5/9; PUR-02/PUR-07 (supporting contribution only).
**Profiles:** S/I/D; N1/N2.

**Action:** Start with `ORIGINAL`. Through the shared application, deliberately
supply the actual existing original line/branch-allocation reference `REF-A` as
documentary context, then enter `DIFFERENT_ITEM_UNIT` or `DIFFERENT_CONVERSION`.
Use current authorized capture authority, with no receiving/amendment/approval/
payment authority. Save and independently reopen the persisted invoice and PO.
If line and branch-allocation references are separate documented entry choices,
exercise both; do not invent additional controls or fields.

**Exact expectations:**

| Evidence | Item / purchase quantity / conversion / unit cost | Base quantity | Amount |
| --- | --- | --- | --- |
| Original referenced PO | A / 2 CARTON / 12 EA per CARTON / EGP 120 | 24 EA | EGP 240.00 |
| `DIFFERENT_ITEM_UNIT` claim | B / 4 TRAY / 5 EA per TRAY / EGP 57.35 | 20 EA | EGP 229.40 |
| `DIFFERENT_CONVERSION` claim | A / 3 CARTON / 10 EA per CARTON / EGP 91.10 | 30 EA | EGP 273.30 |

Retain the explicitly supplied real reference and the original approved snapshot
identities/revisions separately from actual invoice terms, supplier reference and
supplier-item reference. B cannot become A; TRAY cannot become CARTON; the actual
ratio cannot become 12. Neither changing nor dropping the selected reference is
a successful capture of this variant. Each result is one actual, unmatched and
unapproved claim. The original remaining allowance stays 24 EA, consumed 0;
receipt/billing consumption, stock/value, cash, advances, credits and approvals
remain at `UNCHANGED_CUT`. A lower amount or similar units do not approve a
substitution; 30 billed EA do not authorize an extra 6 EA receipt.

## SIRD-02 — Invalid context/actual terms and lost authority fail closed

**Sources:** purchasing §§4/9; original blueprint §§2.1–2.3,5;
Q-SEC-06 and command boundary-input/scope variants (supporting only).
**Profiles:** S/I/D; N1/N2/N7 local policy activation.

**Action:** Independently submit `DIFFERENT_ITEM_UNIT` with (a) a correctly formed
but nonexistent supplied context identity, (b) a real foreign-company PO context,
(c) an actual conversion denominator of zero, or (d) capture permission revoked
and activated before commit after the form was opened. Resolve real test identities
and current policy revisions explicitly; cached form access is not authority.

**Expected:** (a) invalid/missing referenced target; (b) scope denial without
foreign details; (c) invalid exact conversion; (d) current permission denial.
No authoritative invoice or other business effect is added. Do not silently drop
the invalid reference, replace it with REF-A, use the original conversion, or report
that an unallocated claim was saved instead. Correcting input or explicitly
choosing the separate unallocated flow is a new, deliberate action, not permission
to alter this submission. An earlier committed claim remains intact; revocation
neither erases it nor grants a new submit. Authorized recovery is separate.

## SIRD-03 — Retry binds both the original reference and actual claim

**Sources:** purchasing §9; original blueprint §§2.1,5;
PUR-16/REL-04 and Q-RES-02 (supporting local lost-reply portion only).
**Profiles:** S/I/D; N2/N4. No full restore or central campaign claimed.

**Action:** Capture `DIFFERENT_ITEM_UNIT` with REF-A, lose the response after
durable commit, then recover/retry the same original operation. Retain submitted
reference identity/kind, any submitted revisions, actual terms and originating
actor. Independently retry that ID with (a) the other valid local context REF-B,
(b) actual quantity 5 instead of 4, or (c) actual conversion 6 instead of 5.
Attempt recovery only under currently authorized admission/session/read access.

**Expected:** The unchanged retry returns the one original invoice with the same
assigned identities, original result revisions, REF-A, B / 20 EA / EGP 229.40 and
original actor. It does not inherit current PO terms or replace submitted versions
on reconnect. Each changed semantic submission is a conflict, not an edit, new
claim or successful unchanged retry. The committed invoice remains 20 EA and
EGP 229.40, even though changed quantity 5 would mathematically claim 25 EA and
EGP 286.75. No duplicate journal/business effect, approval, receipt, allocation or
payment is created. Denied callers gain no lookup access; an authorized recovery
reader does not become the originating actor. All `UNCHANGED_CUT` facts remain.

**Non-substitution of coverage:** none of SIRD-01–03 exercises capture with no
selected allocation or no PO. SIDC-02 remains frozen and independently required.
