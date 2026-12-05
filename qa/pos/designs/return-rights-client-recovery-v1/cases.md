# Return-rights client recovery cases — v1 draft

All rows: **NOT_RUN**. Freeze is pending review. Fixture IDs refer to
[fixtures.json](fixtures.json), and requirement abbreviations refer to
[README.md](README.md#requirements-and-coverage).

## Common observations

- Rejecting bytes or a journal pairing cannot repair, resign, refresh CAS, create
  another operation identity, stage a new entry or submit an activation.
- Hint, parsing and rendering checks are observational. They cannot grant Master
  authority or prove native trust. Their controlled-call assertions are separate
  from the unrun genuine ledger/persistence obligations RRC-G-01–06.
- An accepted minimal outcome displays documentary activation only, with no legal
  eligibility, signed terms, notices, rule rows, claim posting, stock or money
  effect. Existing generic original-operation information may remain when a
  policy-specific result is unvalidated.
- `validated_not_applied` displays the particular ordinary refusal and explicitly
  says the activation was not applied. `generic_unvalidated_receipt` offers no
  specific validated activation/refusal assertion. Both have **zero policy
  navigation records** and disclose no policy content.
- Newly tested combinations run with English/Arabic and applicable shared JVM/native
  targets. Real UI, OS and storage variants remain RRC-G-01–06, never inferred from
  a controlled run. BASE-OFFLINE means N0/N1/N2 as in the original quality plan;
  genuine central execution remains held.

## RRC-001 — exact existing activation request survives normalization

**References:** CR-COMMAND, A-COMMAND, P-WIRE, O-ID; CFG-05, RET-11/13;
Q-SEC-07. **Layer:** L1 public codec. **Fixtures:** F-REQUEST-0, F-DEF-0.
**Variants:** BASE-OFFLINE; shared platform codecs. **State:** NOT_RUN.

Decode and normalize the exact request, then encode the accepted public value.
The accepted bytes must equal `F-REQUEST-0.canonicalJson` byte-for-byte, with
ordered `expectedActiveRevision`, `signedPublication`, expected revision `"0"`
and the complete signed envelope retained as a JSON string. The exact inner
envelope and independently specified definition digest remain unchanged. There
is no journal or submit side effect, native trust claim or legal conclusion.

## RRC-002 — the new public boundary refuses rather than repairs

**References:** CR-COMMAND, A-COMMAND, P-WIRE; Q-SEC-07. **Layer:** L1 public
codec. **Fixtures:** F-REQUEST-BAD-* request matrix. **Variants:** bounded
malformed/noncanonical bytes on shared codecs. **State:** NOT_RUN.

Independently submit each exact negative string to both decoder and normalizer:
numeric revision, leading-zero revision, reordered outer fields, whitespace,
embedded envelope object, noncanonical inner field order, added approval field and
truncation. Each refuses the representation; there is no repaired request,
accepted value, journal entry, signing proposal or submit call. This focused
matrix does not replace the publication contract's exhaustive grammar/size suite.

## RRC-003 — additive action, exact old SKU action and no approval selector

**References:** CR-COMMAND, CR-HINT, O-ID; CFG-05/06, TAX-07;
Q-SEC-05, Q-NAV-01. **Layer:** L1 action/journal boundary; legacy positive
integration remains RRC-G-04. **Fixtures:** actionPairingMatrix, oldSkuBaseline,
F-REQUEST-0. **State:** NOT_RUN.

The exact return command `local.return-rights.activate` v1 matches only
`RETURN_RIGHTS_ACTIVATE`, owned by Catalog and mapped to `CATALOG_ACTIVATE` /
`ADMINISTER`. It has no action-approval selector. Pairing it with the old
`CATALOG_ACTIVATE`, or pairing the new action with `local.configuration.write`
v1, is rejected. Changing a label cannot produce a valid entry or continuation.

The old action keeps `local.configuration.write` v1 and the exact fixture SKU ID,
not the branch, policy or publication ID. Its full existing positive grammar and
legacy serialized journal remain unbound compatibility inputs; no positive
legacy runtime result is claimed here.

## RRC-004 — a generic branch form cannot stage the return action

**References:** CR-COMMAND, P-WIRE; CFG-05/06; Q-SEC-05/07.
**Layer:** L1 preparation boundary, with genuine staging gap RRC-G-01.
**Fixtures:** F-REQUEST-0, journalOriginalValues. **State:** NOT_RUN.

Attempt generic branch preparation for `RETURN_RIGHTS_ACTIVATE`, including raw
complete request/envelope bytes and an otherwise affirmative branch permission
hint. Exact result: `NOT_IMPLEMENTED`, with zero new journal entries, signing
proposals, activation calls or business mutations. A caller-provided signature,
key, approval field or asserted authority cannot change this result. Genuine
native completed-output staging is a separate required path.

## RRC-005 — canonical journal round-trip preserves original values

**References:** CR-COMMAND, O-ID; OWN-02, REL-04/08;
Q-SEC-04/09, Q-RES-02/13. **Layer:** L1 journal construction/round-trip;
durable load is RRC-G-04. **Fixtures:** journalOriginalValues, F-REQUEST-0.
**State:** NOT_RUN.

Construct an entry from the original fixture context through the typed boundary
without using the generic form. Serialize and validate/load it through the
existing journal representation. Compare original operation, actor, device,
organization/company/branch, command/version, new action, exact canonical payload,
expected revision `"0"` and exact signed envelope. Every value is retained exactly.
Capture the original versioned semantic digest and require exact equality after
the round-trip; it is neither recomputed from a current pointer nor replaced by
the definition digest. Permitted mutable delivery state cannot retag these values.

## RRC-006 — invalid saved command/action/company cannot be continued

**References:** CR-COMMAND, CR-HINT, O-ID; OWN-01, TAX-07;
Q-SEC-04/07/09. **Layer:** L1 journal validation and continuation.
**Fixtures:** invalidJournalMatrix, F-REQUEST-BAD-*, F-REQUEST-0.
**State:** NOT_RUN.

Validate each saved entry with an incompatible action/command, unsupported
version, malformed payload, or saved definition company different from the
original journal/session company. No entry is admitted as this action and no
continuation hint, refreshed/resigned request or submit is produced. An existing
protected original entry remains available only to its separately authorized
recovery path. Changed semantic content under its operation ID must not be treated
as the original; actual kernel conflict enforcement remains RRC-G-02/03.

## RRC-007 — lookup/retry retains original CAS after unknown response

**References:** CR-COMMAND, CR-HINT, A-RECOVERY, O-ID; REL-03/04/08;
Q-RES-02/04/13, Q-SEC-09. **Layer:** L1 controlled gateway/workflow;
durability/admitted RPC is RRC-G-02/04. **Fixtures:** recoveryWorkflow,
journalOriginalValues, F-REQUEST-0, F-RESULT-APPLIED-0. **Variants:** N3/N4.
**State:** NOT_RUN.

After outcome unknown, reconnect with changed transport request/incarnation and
routing epoch; the current pointer is now revision `"5"`. Look up the same branch
operation first. `IN_PROGRESS` or unknown transport keeps that entry unresolved
without a new submit identity. `NOT_RECORDED`, when the existing workflow permits
resubmission, submits only the exact original F-REQUEST-0 under the original
operation/actor. It still expects `"0"`, not `"5"`; the envelope is not resigned.

A recorded identical result is displayed/acknowledged as the original and creates
zero new activation submissions. Its revision is `"1"`, never `"6"`. Changed
operation content does not silently fork or overwrite the original journal. Real
lookup/submit concurrency and lost ACK persistence remain unverified gaps.

## RRC-008 — user/device transition does not adopt the original operation

**References:** CR-COMMAND, CR-HINT, A-RECOVERY, O-ID; OWN-01/02, REL-04/09;
Q-SEC-04/09, Q-NAV-07, Q-RES-09/10. **Layer:** L1 controlled identity/recovery;
real session/UI/storage integration is RRC-G-03/04/05.
**Fixtures:** identityTransitionMatrix, journalOriginalValues. **State:** NOT_RUN.

Switch to the other actor or admitted device in the fixture. Original journal
actor/device/branch/operation/digest/CAS stay exact. An unrelated user without
current original-ownership/delegated recovery authorization receives no original
receipt or private pending entry. An explicitly authorized recovery caller may
obtain the original minimal receipt with its original attribution, even if new
activation permission has been removed; this produces no new activation grant.
An explicit recovery denial wins. Nothing is relabelled to the current user.

## RRC-009 — an affirmative hint checks the actual branch

**References:** CR-HINT, CR-COMMAND, O-ID; CFG-05/06, OWN-01;
Q-SEC-06/09. **Layer:** L1 permission hint. **Fixtures:** F-HINT-ALLOW-BRANCH,
journalOriginalValues, F-REQUEST-0. **State:** NOT_RUN.

With supported command, correctly paired canonical saved input, same company and
a current `CATALOG_ACTIVATE` / `ADMINISTER` grant for the actual B1 branch, the
requested permission target is exactly B1. The hint permits continuation only in
its advisory sense. It does not select the policy/publication/SKU, verify the
synthetic signature, authorize disclosure or bypass Master checks. Evaluating the
hint itself produces zero preparation or submission calls.

## RRC-010 — missing support or mismatched saved scope keeps hint negative

**References:** CR-HINT, CR-COMMAND, O-ID; CFG-05/06, TAX-07;
Q-SEC-06/07/09. **Layer:** L1 hint/journal boundary.
**Fixtures:** F-HINT-NO-SUPPORT, invalidJournalMatrix, hintScopeMatrix.
**State:** NOT_RUN.

For each input, provide the B1 grant but remove installed command support, use a
malformed saved request, cross-label action/command, or use the saved definition
with another company or organization. Continuation is not permitted. Same
organization membership, a signature string or an otherwise permissive grant
cannot repair the scope. No journal mutation or activation is produced.

## RRC-011 — explicit branch deny and unrelated target allow cannot help

**References:** CR-HINT, O-ID; CFG-05/06, OWN-01, TAX-07;
Q-SEC-06/09. **Layer:** L1 permission hint.
**Fixtures:** permissionTargetMatrix, F-REQUEST-0. **State:** NOT_RUN.

Observe the requested target for each case: it remains exactly actual B1. An
explicit B1 denial cannot be overridden by a signature or an allow for the
publication, policy, SKU, B2 branch, or another company. When only an unrelated
target has an allow and B1 has none, the hint cannot permit continuation. These
checks are current local hints, not evidence that Master revocation races pass.

## RRC-012 — a fully joined applied reply offers only historical navigation

**References:** CR-RESULT, A-RESULT, A-COMMAND, O-RIGHTS, O-ID;
RET-11/13, CFG-05/06; Q-NAV-01, Q-SEC-06. **Layer:** L1 result presentation.
**Fixtures:** F-REQUEST-0, F-RESULT-APPLIED-0, F-QUERY-PUBLICATION-0.
**State:** NOT_RUN.

Render the controlled recorded result. It validates the exact company,
publication, policy, company revision `"0"`, signing key and domain-prefixed
definition digest against the saved request, with matching outer/inner applied
code, committed flag true and active revision `"1"`. Present documentary activation
and its original result information, plus one historical publication selector
using the exact original publication ID. The selector's eventual query is exactly
F-QUERY-PUBLICATION-0 for `local.return-rights.read` v1.

There are no signed terms, notices or rules in the summary, no eligibility or
remedy claim, and no implication of stock/money changes. This is a result-join
oracle using synthetic syntax, not a claimed authentic activation.

## RRC-013 — every saved-definition/reference join must match

**References:** CR-RESULT, A-RESULT, P-WIRE, O-ID; TAX-07, RET-11/13;
Q-SEC-07/09, Q-NAV-01. **Layer:** L1 result presentation.
**Fixtures:** F-RESULT-JOIN-* against F-REQUEST-0. **State:** NOT_RUN.

Alter organization, company, publication, policy, company revision, key or digest
one at a time as specified. Also disagree between minimal top-level identity and
its reference. All result classifications are `generic_unvalidated_receipt`,
with zero policy navigation records and no specific validated activation. Neither
the bare-definition SHA-256 nor signed-envelope SHA-256 matches the required
domain-prefixed digest. A valid-looking UUID, signature or result code is
insufficient. No policy content is disclosed from the saved envelope.

## RRC-014 — actual ordinary refusals, reserved syntax and flag conflicts

**References:** CR-RESULT, A-RECOVERY, A-RESULT; RET-11/13, CFG-05/06;
Q-SEC-07, Q-NAV-01. **Layer:** L1 result presentation.
**Fixtures:** F-RESULT-REFUSAL-*, F-RESULT-RESERVED-SIGNATURE,
F-RESULT-FLAG-*. **State:** NOT_RUN.

Only exact matching `return.rights.revision_conflict`,
`return.rights.publication_already_used` and
`return.rights.policy_sequence_required`, with committed false and null active
revision, receive `validated_not_applied`. Each displays the specific ordinary
refusal and explicitly not-applied status, with zero policy navigation.

Exact `return.rights.signature_required` syntax remains
`generic_unvalidated_receipt` with no navigation or specific validated signature
refusal. It is not evidence of a durable negative-trust producer. An applied code
with committed false/null/wrong active revision, a refusal with committed true or
nonnull active revision, or unequal outer/inner codes is generic/unvalidated.
All variants create zero result-navigation records.

## RRC-015 — malformed or unknown minimal results do not create a policy route

**References:** CR-RESULT, A-RESULT, O-ID; RET-11/13;
Q-SEC-07, Q-NAV-01/06. **Layer:** L1 result presentation.
**Fixtures:** F-RESULT-BAD-*. **State:** NOT_RUN.

Render exact reordered, numeric-revision, duplicate-field and truncated minimal
JSON, plus a structurally canonical unknown result code. Each retains at most
generic unvalidated original-operation information. None claims a validated
activation/refusal, creates a policy navigation record, returns rules/notices or
uses malformed IDs as a protected route. No repairing or inferred success occurs.

## RRC-016 — saved CAS arithmetic is exact and overflow never renders success

**References:** CR-RESULT, A-COMMAND, A-RESULT, O-ID; REL-10;
Q-SEC-07, Q-RES-12. **Layer:** L1 codec/result presentation.
**Fixtures:** F-REQUEST-LARGE, F-RESULT-APPLIED-LARGE,
F-REQUEST-MAX, F-RESULT-OVERFLOW-*. **State:** NOT_RUN.

The large fixture retains canonical string `"9007199254740993"` and accepts only
the correctly joined applied active revision `"9007199254740994"`; it must not
round through a floating point/JavaScript number. The current pointer is irrelevant
to that arithmetic. For original maximum `"9223372036854775807"`, the increment is
unrepresentable. Wrapped `"0"`, unchanged maximum or out-of-range
`"9223372036854775808"` cannot be applied, and produce generic unvalidated receipt
with zero policy navigation. No new request/CAS is generated to avoid overflow.

## RRC-017 — selecting history performs a fresh protected read

**References:** CR-RESULT, CR-HINT, A-COMMAND, A-RECOVERY, O-ID;
CFG-05/06, RET-13; Q-SEC-06/09, Q-NAV-01/06.
**Layer:** L1 controlled dispatch; genuine protected historical disclosure is
RRC-G-02/03/05. **Fixtures:** F-RESULT-APPLIED-0,
F-QUERY-PUBLICATION-0, historicalReadMatrix. **Variants:** N4/N7.
**State:** NOT_RUN.

After accepting the original receipt, advance the current pointer to another
publication and select the historical link. Dispatch a fresh protected
`local.return-rights.read` v1 with exactly F-QUERY-PUBLICATION-0; do not dispatch
CURRENT, policy ID, SKU ID or the replacement publication. The selection carries
only bounded identifiers and uses the current authenticated disclosure context.

Remove current disclosure authority before selection. The genuine boundary must
deny and return no policy content even if narrow original-result recovery remains
allowed. A cached receipt, old grant, signature or acknowledged result cannot
provide content. An authorized historical read must retain original publication
identity instead of requiring equality with the current pointer; authentic content
verification remains RRC-G-02/03/05, not a controlled positive native result.

## RRC-018 — close/ACK never becomes disclosure or another activation

**References:** CR-COMMAND, CR-RESULT, A-RECOVERY, O-ID; CFG-05/06/07,
OWN-02, REL-04; Q-NAV-03/07, Q-SEC-06, Q-RES-02.
**Layer:** L1 controlled workflow; durable UI/ACK is RRC-G-02/04/05.
**Fixtures:** F-RESULT-APPLIED-0, F-RESULT-REFUSAL-REVISION,
F-RESULT-RESERVED-SIGNATURE, receiptCompletionMatrix. **Variants:** N4/N5.
**State:** NOT_RUN.

Close and acknowledge each accepted, refused and generic receipt, including
duplicate callbacks. Only the existing original-operation ACK/receipt lifecycle
may progress. Original journal identity/CAS/bytes remain exact; no policy-content
read, signing/authoring preparation or activation submission is caused by close
or ACK. New activation/disclosure permissions do not appear. A later explicit
historical selection still requires RRC-017's fresh protected read.

## Required genuine integration and owner execution

RRC-G-01–06 and RRC-G-CENTRAL in the README are separate **NOT_RUN**
obligations. They retain their named production/native/storage/RPC/OS dependencies
and the original business/quality expectations. This focused case list supplies
no durable/native/platform or central pass and no owner-acceptance result.
