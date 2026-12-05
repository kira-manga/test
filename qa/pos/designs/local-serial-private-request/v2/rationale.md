# V2 reconciliation rationale — preparation and original-result recovery

**Version:** `local-serial-private-request-v2`  
**Predecessor:** [V1 freeze manifest](../source-manifest.json), preserved unchanged  
**Execution:** NOT RUN; no application execution or result reinterpretation

## Requirement basis

The newly explicit [private-request contract](../../../contracts/local-serial-private-request.md)
paragraph beginning “Preparing a new original…” states:

> Preparing a new original or retrying preparation requires current catalog
> administration permission for its exact target. Private review and result recovery
> instead follow original-account result recovery: current employee, session and
> device eligibility are mandatory, and a matching explicit result-recovery deny
> refuses access. Removing catalog activation permission alone denies preparation,
> but does not deny recovery of that employee's unchanged original.

This distinguishes action authorization from original-result recovery. Original
Master authority/current policy requirements still apply at each operation and
disclosure boundary; they do not imply one catalog grant governs every route.
Original-account access, authentic requester evidence and exact retained native
original remain mandatory. No result-recovery rule authorizes preparation,
replacement, signing, activation, a supervisor private view or a different actor.

Original citations: [architecture](../../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md)
§5/§7/§8; [blueprint](../../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§4.2/§5.1/§5.3; OWN-02/03, CFG-05, REL-04 and Q-SEC-04/06/09, Q-RES-02.
V2 is derived from the explicit behavior paragraph and those behavioral authority,
ownership and recovery clauses.

## Exact reconciliation before execution

| V1 location | V1 ambiguity/expectation | V2 fixed input and exact expectation |
| --- | --- | --- |
| Fixtures `private_prepare_review_recover_grant` | One Boolean couples distinct preparation and recovery permissions | Separate exact-target catalog permission, current employee/session/device eligibility and matching explicit recovery deny. Review/recovery requires original account/authentic exact original; no catalog allow is required |
| LSPR-006-POLICY-REVOKED | “Needed private/preparation grant” removal followed by denial of every private action can treat catalog removal as recovery denial | Remove only catalog permission; keep `A` eligible and no matching recovery deny. Preparation retry DENIED. Private review/result recovery AUTHORIZED for unchanged `P0`/`content-A`; one native original/one exact `A` binding, zero new approval/activation/replacement/business effects |
| LSPR-006-COMMIT-FIRST | Generic post-commit catalog/preparation revocation risks requiring zero private result disclosure to still-eligible original `A` | Commit exact original first, remove only catalog permission, then explicitly recover/review original result as current eligible `A` without matching recovery deny. Recovery AUTHORIZED, preparation retry DENIED; same retained counts/zero new effects |
| LSPR-007-REQUESTER-REVOKED | “Private retry denied” can be misread as all private recovery denied | Specify preparation retry denied after catalog-only removal; eligible `A` unchanged-original review/recovery stays authorized. Actual named `H` signing remains authorized independently, preserves `A`/original and leaves registration unactivated |
| LSPR-008 final “revoked A” check | Revocation type unspecified for a blanket recovery refusal | Recovery is denied for current session/employee/device ineligibility or matching recovery deny. Catalog-only removal permits eligible `A` original-result recovery and denies preparation |

## Added fixed variants

| Variant ID | Exact additional observation |
| --- | --- |
| LSPR-006-RECOVERY-DENIED | Current eligible `A`, catalog permission still valid, matching explicit deny for `P0`: review/recovery PRIVATE_DENIED, zero disclosure/effect deltas, original retained |
| LSPR-006-UNMATCHED-DENY | Current eligible `A`, explicit deny for distinct `E2`/`P1`: unchanged `P0` review/recovery authorized, no new effects |
| LSPR-006-COMMIT-FIRST-RECOVERY-DENY | Native original commits before matching recovery deny, which commits before private result release/recovery: deny disclosure, preserve original/binding, no rollback or replay |
| LSPR-008-CATALOG-REMOVED-RECOVERY | Lost reply/restart followed by catalog-only removal: eligible original `A` recovers unchanged `P0`; preparation retry denied; counts/effects unchanged |

## Retained expectations

LSPR-001 exact authenticated binding before preparation and its six denial/control
variants remain. LSPR-002's five missing/changed/untrusted/no-adoption refusals,
LSPR-003's six request substitutions, LSPR-004's five native-history substitutions,
and LSPR-005's six owner/supervisor/new-session/device outcomes remain unchanged.
LSPR-005 fixture terminology now separates catalog permission from recovery
eligibility without adding access for another account.

LSPR-006 session revoked/expired, employee disabled and device retired continue to
deny all affected private actions. REVOKE-FIRST continues to deny preparation
when catalog removal wins before a new original. COMMIT-FIRST's retained one
original/one binding and zero replay/approval/activation effects remain unchanged;
only the incorrectly broad disclosure-denial implication is corrected.

Native named-head signing, false/copied/wrong-company head refusal and altered
original refusal remain. The four original LSPR-008 uncertainty/cancel/restart/
concurrent-retry effect and identity oracles remain. Every denied operation still
has zero private disclosure and zero new effects; every result-recovery success
is limited to current eligible original `A` and authentic unchanged original.
No expectation permits silent deletion, replacement, signing or business replay.

## Freeze and limits

V1 bytes and its recorded source hash/results are retained. V2 has eight root cases
and 48 stable variants, with current contract input hash and artifact hashes in
its own [manifest](source-manifest.json). IDs are interpreted with frozen version;
the V1 POLICY-REVOKED/COMMIT-FIRST results cannot be silently relabeled V2.

The unit-versus-production/native/Room/RPC/platform evidence limits remain. No
application source, implementation test, log, build or execution result was used
to derive this correction. Genuine native fixture mapping and required production
execution remain pending. A future correction needs another separately justified
version retaining both V1 and V2.
