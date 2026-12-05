# Employee-policy authoring cases — candidate v2

Every case is NOT RUN. This is the specification; controlled responses establish presentation/dispatch observations only. Production cases require the genuine boundary, durable storage and current authority. Read fixtures.json and bindings.md before wiring.

## Common observations

For every rejection, inspect the unchanged complete active policy and protected business/security baseline. Legitimate rejection audit, retained original history and persistent authentication throttle updates may occur; do not incorrectly require zero database writes. Preparation/approval may retain native history, but never activate policy. Record zero unintended prepare/sign/activate calls on inspection/navigation paths. All originals retain their exact identity, target, definition and attribution; every secret path applies C20/P11.

## EPA-C01 — Exact complete English/Arabic review

Layer: controlled. Profiles: N2. Fixture: replacement_policy.

Vectors: english, arabic.

Actions: Enter exact branch, employee, expected 7 and replacement 8, all three grants and their complete values; prepare once; inspect the bound review.

Expected: Review identifies the exact target, predecessor 7, successor 8, all three grants, OWN_ONLY, named subject, both target IDs, ALLOW, null delegation ceilings, EGP 50.00, 10.00%, cap 2, throttle 2/2000/8000/10000 and approval 120000/{DISCOUNT}. No CASH_OPEN or former ANY_OWNER grant is inherited. No signing, activation or head employee login follows.

Sources: PC User journey; PC Existing public policy fields; PC Scope and grant value representation; CFG-01/03; UX-05; Q-UX-01/02.

## EPA-C02 — Incomplete input never becomes a complete review

Layer: controlled. Profiles: N2. Fixture: replacement_policy with exactly one listed member omitted.

Vectors: scope, actorId, expectedPredecessor, revision, grants, sessionPolicy, throttlePolicy.

Actions: For each named member, attempt prepare. approvalPolicy null/absence is covered separately and is not treated as a mandatory non-null member.

Expected: No eligible complete review, approval or activation is produced; identify unresolved input safely. No hidden/default grant or limitless policy fills the gap. If a dispatched native rejection occurs, retain its original rather than claiming it never existed; this oracle does not prescribe which layer first rejects malformed input.

Sources: PC User journey; PC Existing public policy fields; CFG-08; Q-SEC-07.

## EPA-C03 — Numeric public boundaries

Layer: controlled. Profiles: N2. Fixture: profiles and numeric_invalid.

Vectors: minimum_values, maximum_values, cap_zero, cap_seventeen, free_minus_one, free_six, initial_999, initial_60001, maximum_below_initial, maximum_86400001, timeout_999, timeout_300001, approval_zero, approval_600001.

Actions: Use each exact profile or one-field patch. Prepare and inspect valid profiles; submit each invalid value.

Expected: Both complete valid profiles are transmitted/reviewed without numeric conversion or clamping when the controlled owner confirms them. Each invalid profile is ineligible for success/approval/activation; no accepting bound, clamp, omitted field or wrap is substituted. A controlled confirmation proves controller behavior only.

Sources: PC Existing public policy fields; Q-SEC-07.

## EPA-C04 — Replacement is exactly the next representable revision

Layer: controlled. Profiles: N2. Fixture: initial_policy and numerical_derivations.

Vectors: same_revision, skipped_revision, zero_revision, exhausted_wrap, exhausted_plus_one.

Actions: With predecessor 7 request respectively 7, 9 and 0. With actual exhausted predecessor 9223372036854775807 attempt wrapped -9223372036854775808 or text 9223372036854775808.

Expected: Every request is rejected/ineligible without a replacement review or activation. Exhaustion remains exhaustion; neither negative nor zero is a successor. No native request is fabricated from an unrepresentable number.

Sources: PC Existing public policy fields; CFG-02; Q-RES-12.

## EPA-C05 — Grant and set inputs retain public constraints

Layer: controlled. Profiles: N2. Fixture: grant_invalid one patch at a time.

Vectors: unknown_permission, wrong_tenant, wrong_subject, negative_amount, percentage_minus_one, percentage_10001, finite_and_no_ceiling, empty_target_set, target_set_257, grants_1025, unknown_self_action.

Actions: Patch the discount grant, target set, complete grant list or self-action set as named; all other data stays exact.

Expected: Reject the invalid input safely; no cross-tenant/subject grant, negative amount, out-of-range percentage, simultaneous finite/unlimited amount, empty non-null target, 257-target set, 1025-grant list or unknown action is accepted. No hidden grants or unlimited defaults. Invalid generated action names are rejection fixtures only.

Sources: PC Scope and grant value representation; PC Existing public policy fields; OWN-01; CFG-03/08; Q-SEC-05/07.

## EPA-C06 — Empty, absent and explicit limit semantics

Layer: controlled. Profiles: N2. Fixture: profiles.

Vectors: empty_complete, null_approval, zero_ceilings, explicit_no_ceiling, missing_monetary_limit.

Actions: Prepare each exact complete profile and inspect the controlled owner's exact outcome. For missing_monetary_limit exercise a conclusive rejection and, separately, an exact review that leaves the CASH_OPEN bound visibly unresolved.

Expected: Empty grants stay empty. Null/absent approval means none, without inherited or wildcard self-approval. Zero amount/percentage ceilings are visible zero. Explicit no-ceiling is EGP-specific, with no simultaneous finite amount. Missing amount/no-ceiling never displays or grants infinity: rejection stays rejection; a retained exact unresolved review identifies the missing bound. No policy change creates additional admission, credential or token-lifetime changes.

Sources: PC User journey; PC Existing public policy fields; PC Scope and grant value representation; CFG-04/08.

## EPA-C07 — One preparation original

Layer: controlled. Profiles: N2. Fixture: replacement_policy and journey.

Vectors: duplicate_prepare.

Actions: Hold the accepted preparation pending; invoke prepare again for the same view/original; deliver its exact matching response.

Expected: Only one original preparation/action is owned; duplicate input cannot allocate a replacement or auto-sign/activate. The exact retained original opens the review.

Sources: PC User journey; PC Failure and recovery; Q-RES-02; Q-NAV-03.

## EPA-C08 — Conclusive preparation failures

Layer: controlled. Profiles: N2. Fixture: replacement_policy.

Vectors: denied, stale, wrong_owner, unavailable_before_submission.

Actions: Return a conclusive native denied/stale/wrong-owner outcome; separately make the original owner unavailable before any submission.

Expected: No success or eligible different review. Denied/stale/wrong-owner responses preserve any original already owned. Known unavailability before submission creates no claimed native work. No implicit reprepare, approval or activation.

Sources: PC Failure and recovery; CFG-02/03; Q-SEC-04/05.

## EPA-C09 — Review identity must match the whole original

Layer: controlled. Profiles: N2. Fixture: replacement_policy and journey.

Vectors: wrong_scope, wrong_employee, wrong_predecessor, wrong_successor, wrong_definition, wrong_request_action.

Actions: Deliver a review with one mismatching item: branch B, employee_other, predecessor 6, successor 9, amount 4000 instead of 5000, or the alternate original request/action.

Expected: Do not open or confirm it as the selected original. No matching-looking partial tuple, refreshed definition or newer action silently replaces the exact original. No secret, signing or activation is requested against it.

Sources: PC User journey; PC Failure and recovery; CFG-02; Q-SEC-05/09.

## EPA-C10 — Unknown preparation retains what is actually known

Layer: controlled. Profiles: N2. Fixture: replacement_policy and journey.

Vectors: response_lost, exception_after_possible_dispatch.

Actions: Accept possible preparation dispatch, then lose its response or receive an inconclusive error. Inspect/reenter/recover explicitly.

Expected: Keep the original request and outcome uncertainty. An action not yet learned from native history is not invented. Lookup selects that original; no new preparation, signature or activation is automatically issued.

Sources: PC Failure and recovery; REL-03/04; UX-06; Q-RES-02.

## EPA-C11 — Approval requires the separate explicit decision

Layer: controlled. Profiles: N2. Fixture: prepared exact original.

Vectors: inspect_cancel, explicit_approve.

Actions: First inspect/cancel the approval presentation without approving. Separately explicitly approve the exact prepared original with caller buffer.

Expected: Inspection/cancel makes zero signing calls. Explicit approval uses the exact original purpose/action/definition and named head; it does not activate or sign the head in as an employee. Caller buffer is cleared in both paths.

Sources: PC User journey; PC Failure and recovery; CFG-02/04; UX-07; Q-SEC-05.

## EPA-C12 — Wrong proof identity cannot authorize this policy

Layer: controlled. Profiles: N2. Fixture: prepared exact original.

Vectors: wrong_head, wrong_purpose, wrong_action, wrong_definition, wrong_subject.

Actions: Offer an approval result/proof for other_head, another existing purpose, alternate action, amount 4000 or employee_other, respectively.

Expected: No valid approval/activation state for the selected original; retained matching original is unchanged. No local head employee session or authority is inferred from a supplied head ID/proof. Native cryptographic verification remains a production obligation.

Sources: PC User journey; PC Failure and recovery; OWN-01; CFG-02/03/04; Q-SEC-05/09.

## EPA-C13 — Approved is separate from activated; known failures stay failures

Layer: controlled. Profiles: N2. Fixture: prepared exact original.

Vectors: approved, denied, expired, stale.

Actions: Return the exact approved original, or conclusive denied/expired/stale approval. Observe subsequent presentation and calls.

Expected: Approved displays only exact approved state and requires a later explicit activation. Failures never display approved or activated success. No automatic signing retry. Buffers are zero and protected caller identity/custody is unchanged.

Sources: PC User journey; PC Failure and recovery; CFG-02/04; UX-07; Q-SEC-05.

## EPA-C14 — Unknown approval never re-signs itself

Layer: controlled. Profiles: N2. Fixture: prepared exact original.

Vectors: lost_reply, inconclusive_after_start.

Actions: Approval may have started; lose the reply or return an inconclusive error; invoke original inspection and navigation recovery.

Expected: Retain original action and any existing approval-attempt identity; label uncertainty. Inspection cannot sign again, allocate another original, activate, renew approval expiry or fabricate completion. Caller buffer is zero.

Sources: PC Failure and recovery; REL-04; UX-06; Q-RES-02.

## EPA-C15 — Explicit activation uses the approved original

Layer: controlled. Profiles: N2. Fixture: approved exact original.

Vectors: no_confirmation, explicit_confirmation, edited_newer_definition.

Actions: Observe approved state without confirmation; explicitly confirm once; separately edit amount to 4000 or present successor 9 before confirming the old approval.

Expected: No confirmation produces zero activation calls. Confirmation submits the original approved complete definition with expected 7/replacement 8. Edited/newer definition cannot inherit the old approval or be silently substituted; no success for it.

Sources: PC User journey; CFG-02; Q-SEC-05; Q-RES-01.

## EPA-C16 — Activation failures cannot become success

Layer: controlled. Profiles: N2. Fixture: approved exact original.

Vectors: denied, stale, wrong_owner, unavailable.

Actions: Invoke explicit activation and supply each conclusive native failure.

Expected: No activated success or substituted review. Original identity/history stays available for its permitted recovery. No replacement request, renewed signature or hidden retry. Rejected activation changes no employee policy, grant, session authority, credential, admission or business state.

Sources: PC Failure and recovery; OWNER-MASTER; CFG-02/03/05; Q-SEC-06/09.

## EPA-C17 — Unknown activation keeps its original

Layer: controlled. Profiles: N2. Fixture: approved exact original.

Vectors: response_lost, still_owned_in_progress.

Actions: Explicitly activate; lose the reply or retain actual in-progress native work; inspect/reenter.

Expected: Unknown/pending remains unknown/pending until exact native lookup resolves it. No success from local approved UI, no cancellation fiction, no fresh activation, no signature renewal and no alternative original.

Sources: PC Failure and recovery; REL-03/04; UX-06; Q-RES-02.

## EPA-C18 — Exact lookup reports native history without executing

Layer: controlled. Profiles: N2. Fixture: same bound original.

Vectors: prepared, approved, activated, rejected, in_progress, not_recorded, unavailable.

Actions: Issue explicit original lookup and return the named exact-history state, keeping all known identities and definition bound.

Expected: Prepared/approved may expose their exact review and only separately explicit currently authorized next decisions. Activated exposes the exact stored original result, not a new activation. Rejected remains the original rejection. In-progress stays pending. Not-recorded and unavailable cannot prove a possibly owned attempt canceled or completed. Every variant makes zero prepare/sign/activate calls and zero authority renewal.

Sources: PC Failure and recovery; DOMAIN 5.2/5.3; REL-04; CFG-05; Q-RES-02; Q-SEC-09.

## EPA-C19 — Wrong lookup cannot take over the selected original

Layer: controlled. Profiles: N2. Fixture: same bound original.

Vectors: wrong_identity, wrong_target, wrong_definition, wrong_owner.

Actions: Return alternate original, branch-B/other employee target, amount 4000 definition or owner-B reply.

Expected: No success/eligible review for the selected original, no payload/identity replacement and no target disclosure in owner B's view. Original outcome uncertainty remains when no matching authoritative result exists.

Sources: PC Failure and recovery; OWN-01/02; Q-SEC-04/09.

## EPA-C20 — Clear caller secret on every accepted/rejected category

Layer: controlled. Profiles: N2. Fixture: secret_fixture and tail_variant.

Vectors: accepted, invalid_input, busy, wrong_owner, credential_denied, locked_retired, unknown_error, presentation_cancel.

Actions: Supply the exact nonzero caller buffer to each named admission/terminal path, including pending native work and the 24-byte tail variant.

Expected: All caller-owned bytes are zero after acceptance/rejection and on every terminal path, including unused tail bytes. No raw marker is retained in presentation, saved state, definition, pending metadata or logs. Cleanup does not imply native-owned work cancellation. Native protected credential facilities may own their required secure work.

Sources: PC Failure and recovery; Q-SEC-03/08; Q-NAV-07.

## EPA-C21 — Lock clears presentation without closing native writer

Layer: controlled. Profiles: N2. Fixture: original owner A.

Vectors: idle, approval_owned, activation_owned.

Actions: Lock while idle, approval is natively owned or activation is natively owned; observe cleared view and subsequent callbacks.

Expected: No policy/head secret is visible and no action is admitted from the locked view. Do not call lock a native cancellation or silently close the authoritative writer. Already owned native original stays recoverable outside presentation; late result cannot reopen protected content.

Sources: PC Failure and recovery; OWN-02; CASH-06; REL-07; UX-07; Q-NAV-07.

## EPA-C22 — Navigation preserves exact critical-operation recovery

Layer: controlled. Profiles: N2. Fixture: original owner A.

Vectors: unsubmitted, prepared_approved, unknown.

Actions: Use Back/close/reentry at each named stage; observe any applicable leave guard.

Expected: No navigation auto-prepares/signs/activates or retags an original. Known unsubmitted input has no native success. Prepared/approved native originals remain their own history. Unknown work retains original and explicit recovery status. Required leave guards are honored; the contract does not prescribe one universal route outcome.

Sources: PC Failure and recovery; UX-06; Q-NAV-04/05/07.

## EPA-C23 — Account and native-owner retirement isolate views

Layer: controlled. Profiles: N2. Fixture: owner A, owner B and branch-B account.

Vectors: employee_switch, setup_owner_replaced, native_owner_retired.

Actions: Retire the presentation session/connection or switch to the other employee/owner while an original is retained.

Expected: Clear old target policy, head input and private state. New view cannot adopt old pending metadata, approval or success. Original history retains its original attribution and may only be recovered through a permitted exact-original path. No prior grant restores current authority.

Sources: PC Failure and recovery; OWNER-MASTER; OWN-01/02; Q-SEC-04/09; Q-NAV-07.

## EPA-C24 — Late replies never cross the view boundary

Layer: controlled. Profiles: N2. Fixture: owner A original.

Vectors: prepare_late, approve_late, activate_late.

Actions: After the named stage starts, lock/retire owner A and open owner B; deliver A's successful late reply; later restore A and explicitly look up the original.

Expected: B sees no A policy/head secret or A success, and receives no next-stage call. A's explicit currently authorized lookup may expose the matching retained original. Old callbacks cannot dispose a new owner's guard or resurrect A's presentation.

Sources: PC Failure and recovery; OWN-02; UX-06; Q-NAV-03/07/09.

## EPA-C25 — Saved state is safe and cold recovery is explicit

Layer: controlled. Profiles: N2. Fixture: original pending policy.

Vectors: saved_state, cold_recreation.

Actions: Inspect serialized presentation/route/pending state; recreate controller/application entry state.

Expected: No raw head secret or complete protected policy is exposed through another owner's saved/restored view. Cold recreation requires current authentication/owner validation before protected presentation; route identifiers alone are not authority. No auto-sign/activate or false original result. Genuine process/history recovery is specified in P05/P13.

Sources: PC Failure and recovery; OWN-02; REL-04; Q-NAV-01/06/07.

## EPA-C26 — Duplicate submission remains bounded

Layer: controlled. Profiles: N2. Fixture: one pending original.

Vectors: one_hundred_thousand.

Actions: While the same preparation is pending, submit 100000 duplicate UI intents, restart collectors/reenter the same selected original, then dispose the old presentation.

Expected: One owned preparation/action and no extra signing/activation or replay. Pending presentation work remains bounded rather than retaining one task per duplicate. Old disposal cannot remove the new guard. This establishes controller bounds only.

Sources: PC Failure and recovery; Q-NAV-03/09.

## EPA-P01 — Complete installed native/Master workflow

Layer: production. Profiles: N2. Fixture: initial_policy → replacement_policy.

Vectors: one_device, master_with_client.

Actions: Through the installed local app and original native setup owner, enter/review, explicitly approve with the named head, then separately activate. Run employee work through the protected same-device adapter or real admitted P2pKit client respectively. Read current policy/history through a fresh production connection.

Expected: Preparation and approval retain exact originals without changing active revision 7. Activation durably changes only the complete approved policy to revision 8: all three exact grants, all bounds/targets, cap/throttle/approval fields. Review works in English and Arabic. No head employee login, credential change, extra admission or token-lifetime change. Client current behavior matches revision 8 without a central service.

Sources: PC User journey/Verification; COMPANY 1/7/8; CFG-01/02/03/04/05/08; UX-04/05/07; Q-DB-03; Q-SEC-02/04/06; Q-UX-01/02/03.

## EPA-P02 — Native validates actual target, predecessor and complete values

Layer: production. Profiles: N2/N4. Fixture: initial_policy, replacement_policy, numeric_invalid and grant_invalid.

Vectors: stale_predecessor, wrong_branch, unknown_employee, wrong_grant_subject, same_original_changed_data, cap_seventeen, maximum_below_initial, approval_zero, negative_amount, target_set_257, grants_1025, unknown_permission, exhausted_revision.

Actions: Invoke the genuine existing authoring boundary with expected 7 while actual predecessor is 8, with branch B, a nonexistent employee ID, wrong named subject, or an already retained original with amount changed to 4000. Independently invoke the eight named exact invalid-value fixtures: cap 17; maximum delay 1999 below initial 2000; approval lifetime 0; amount -1; 257 targets; 1025 grants; unknown permission; or exhausted actual predecessor 9223372036854775807 with attempted overflow/wrap. Use genuine supported input boundaries; do not fabricate a new remote procedure or accepting parser.

Expected: Current native/Master data independently rejects stale/wrong target/subject, payload mismatch or invalid complete values. No alternative review, clamp, wrap, accepting default or policy activation; current complete policy and affected business/session authority unchanged. Preserve original matching history and permitted audit/throttle changes. Supplied identity is never authority.

Sources: PC User journey/Failure and recovery; DOMAIN 5.2/5.4; OWN-01; CFG-02/03; Q-SEC-05/09; Q-RES-02.

## EPA-P03 — Real named-head approval stays purpose-bound

Layer: production. Profiles: N2/N4. Fixture: prepared exact original.

Vectors: correct_head, wrong_named_head, other_purpose_action, changed_definition, expired_revoked_authority.

Actions: Use actual protected head authentication/approval verification. For mismatches supply another retained purpose/action or changed definition; for current denial expire/revoke actual authorizing authority before the authoritative approval/activation cut.

Expected: Only the exact currently permitted named head/purpose/action/definition approves this original. No head employee session or cashier substitution occurs. Wrong, expired or revoked authority cannot approve/activate; no replay renews its validity. Stored approval alone never grants current authority.

Sources: PC User journey; OWNER-MASTER; COMPANY 1; CFG-02/03/04; UX-07; Q-SEC-03/05/09.

## EPA-P04 — Complete replacement and activation are atomic

Layer: production. Profiles: N2. Fixture: initial_policy → replacement_policy.

Vectors: committed_complete.

Actions: Approve and explicitly activate; inspect authoritative policy, original result, audit/history and required durable state from a fresh connection, plus unrelated business/security baseline.

Expected: Exactly one revision advancement to 8 and the complete approved definition; no mixture of revision-7 grants/cap/throttle/approval with revision 8. Removed CASH_OPEN and ANY_OWNER authority are absent. Original result/attribution and activation are durably coherent; no unrelated money, stock, credentials, admission or token-lifetime edits.

Sources: PC User journey/Verification; DOMAIN 5.2; CFG-03/05; REL-04; Q-DB-03; Q-SEC-06.

## EPA-P05 — Real storage/response fault and restart recovery

Layer: production. Profiles: N2/N4/N5. Fixture: same original per stage.

Vectors: prepare_committed_reply_lost, approval_committed_reply_lost, activation_committed_reply_lost, activation_precommit_failure.

Actions: Inject genuine response loss after each named durable native stage. Terminate/restart before recovery. For activation precommit failure, enumerate each meaningful actual write/fault cut, including supported storage-full/I/O failure, and recover from a fresh process/connection.

Expected: Postcommit lookup returns the same prepared action, exact approval or committed revision-8 result respectively, without reprepare/resign/reactivate or repeated effects. Before committed activation, revision 7 remains complete and no success is claimed; retained prepare/approval history and uncertainty remain honest. All durable activation effects/result/history are all-or-none. Native cut enumeration is mandatory and reported separately from named-vector counts.

Sources: PC Failure and recovery/Verification; DOMAIN 5.2/5.3; REL-04/10; UX-06; Q-DB-03/04/06; Q-RES-02.

## EPA-P06 — Duplicate and competing activation preserve expected versions

Layer: production. Profiles: N2/N4. Fixture: replacement_policy and competing_replacement.

Vectors: same_original_same_data, same_original_changed_data, two_distinct_originals.

Actions: Deliver one approved original concurrently twice; retry its ID with amount 4000; separately race two distinct approved replacements of predecessor 7, one amount 5000 and one 4000.

Expected: Exact duplicate yields one stored result and policy revision 8. Same original/different definition is rejected without altering original. Two distinct replacements permit exactly one complete revision-8 winner; the loser conflicts with actual predecessor and cannot create revision 9. Capture both valid schedules, not a chosen winner.

Sources: PC User journey; DOMAIN 5.2; CFG-02; Q-RES-01/02; Q-DB-03.

## EPA-P07 — Activation uses current authorizing state at commit

Layer: production. Profiles: N2/N3/N4. Fixture: approved exact original.

Vectors: permission_revoked, session_revoked, device_retired, policy_revision_changed, activation_before_revocation.

Actions: Use deterministic barriers around the actual authoritative cut. Revoke current authorizing permission/session/device or advance actual predecessor before activation commits; separately commit activation before revocation. Maintain the established connection and drop notifications.

Expected: Changes ordered before the cut deny fresh activation without policy effect. Changed predecessor conflicts. Activation ordered before revocation may commit exactly once and its compatible original result remains recoverable through a permitted route after revocation; recovery does not grant fresh work. Input head/employee IDs or old Client ACKs cannot override the actual cut.

Sources: PC User journey/Verification; OWNER-MASTER; CFG-02/05; REL-04; Q-SEC-06/09; Q-RES-01.

## EPA-P08 — Activated grants and both discount ceilings govern real work

Layer: production. Profiles: N2/N3/N4/N7. Fixture: numerical_derivations, replacement_policy, explicit_deny and missing_monetary_limit.

Vectors: discount_at_both_bounds, discount_above_amount, discount_above_percentage, removed_cash_open, wrong_owner_target, explicit_deny, missing_monetary_limit.

Actions: After real activation issue direct authoritative operations using the exact order/discount fixtures; attempt removed CASH_OPEN using an old Client grant, read other_owner_order by direct ID, and read an own targeted order under explicit_deny. Exercise established RPC, reconnect and stale Client restart with notification loss. Separately submit missing_monetary_limit through the genuine owner: if it is rejected retain the current policy; if retained as an unresolved complete definition, attempt monetary authority only through its genuine permitted activation path.

Expected: 5000/50000 = 1000 bp passes and yields exactly 45000 minor. 5001/60000 = 833.5 bp fails the 5000-minor ceiling, leaving 60000. 2100/20000 = 1050 bp fails percentage, leaving 20000. Removed/denied/other-owner access is rejected without cash custody, order or money mutation. Missing monetary bounds cannot yield unlimited CASH_OPEN authority; rejection leaves the prior active policy, while an activated unresolved bound still cannot authorize the monetary operation. Unrelated permitted ORDER_CREATE remains available. Current grant checks apply to affected queries/subscriptions/cache views; no missing ACK preserves old authority.

Sources: PC User journey; OWNER-MASTER; COMPANY 1/2; OWN-03; CFG-01/03/05/06/08; Q-SEC-05/06; Q-RES-01.

## EPA-P09 — Session caps change without identity or custody fiction

Layer: production. Profiles: N2/N4/N5. Fixture: initial cap 3 → replacement cap 2 → cap_one_after_eight.

Vectors: cap_two, cap_one, move_device.

Actions: Keep two actual sessions, activate cap 2 and try a third; separately activate successor 9 with cap 1 while two sessions exist. Move an authorized session between admitted same-branch devices while an original result is pending.

Expected: No third concurrent interactive authority under cap 2 and no two concurrent interactive authorities under cap 1. All protected requests use current authority. The contract does not select which session survives. Movement preserves employee/branch and pending original attribution; no new head employee login or cash custody transition is invented.

Sources: PC Existing public policy fields/Verification; OPERATIONAL 2; OWN-01/02; CASH-06; Q-SEC-03/04/06.

## EPA-P10 — Exact throttle/approval persistence and existing throttle history

Layer: production. Profiles: N2/N5. Fixture: replacement_policy.

Vectors: policy_values_restart, existing_throttled_state_restart.

Actions: Read all policy values after activation through a fresh production connection and process restart. Separately reach an actual native throttled state under its existing documented behavior, record the redacted authoritative state/cut, restart and retry before that state's permitted release.

Expected: Exact values 2/2000/8000/10000 and 120000/{DISCOUNT} survive unchanged, without widening self-approval to policies. Existing protected throttling state survives restart and does not become an accepting unthrottled default. No new backoff formula, attempt reset on policy change or session-survivor choice is assumed.

Sources: PC Existing public policy fields; DOMAIN 4.2; COMPANY 1; CFG-04; Q-SEC-03; Q-DB-02.

## EPA-P11 — Real caller buffers and protected surfaces are clean

Layer: production. Profiles: N2/N4/N5. Fixture: secret_fixture native binding.

Vectors: accepted, credential_denied, unknown_then_lock, early_owner_rejection.

Actions: Supply ephemeral synthetic head credentials through the actual caller path for each named outcome. Check caller buffer, presentation/saved state, policy/pending records, redacted diagnostics and supported local backup surfaces.

Expected: Every caller byte is zero on acceptance/rejection and terminal exit. Raw synthetic credential marker is absent from forbidden surfaces and the next owner's view. Protected native verifier/key facilities remain genuine; hashing or redaction does not excuse a raw copy in presentation/metadata/logs.

Sources: PC Failure and recovery; Q-SEC-03/08; Q-DB-10; Q-NAV-07.

## EPA-P12 — Owned native work survives presentation retirement safely

Layer: production. Profiles: N2/N4/N5. Fixture: original A and new view B.

Vectors: approval_late, activation_late.

Actions: Hold actual owned native approval/activation at a controlled fault boundary, lock/switch/retire A's presentation, permit native completion, then deliver its late result. Restore permitted A and explicitly inspect the original.

Expected: Native history contains the exact completed original according to its genuine durable cut; no presentation lock falsely cancels it or shuts the writer. B sees no A policy, secret or success. A's matching currently authorized original lookup recovers without re-signing/reactivating.

Sources: PC Failure and recovery/Verification; OWN-02; REL-07; UX-06/07; Q-NAV-03/07; Q-SEC-04.

## EPA-P13 — Compatible native history survives local restore/migration

Layer: production. Profiles: N2/N5/N6. Fixture: durable prepared/approved/activated originals and policy.

Vectors: supported_local_restore, compatible_migration_restart.

Actions: Use only the supported local synthetic backup/restore or compatible migration path, preserving known original identities and complete policy. Restart/re-authenticate and perform exact history lookup through real native persistence.

Expected: Recover exact available original definition, purpose, actors and stored outcomes without re-executing activation. Restore discloses any missing tail rather than inventing completion; restored historical proof/session data is not fresh current authority. No old bearer-token resurrection or private-key cloning. Unsupported/missing restore capability remains a required unrun/blocked obligation.

Sources: PC Failure and recovery/Verification; DOMAIN 4.2/5.3/8; REL-08/09; Q-DB-01/02/08/09/10; Q-RES-08/09/10/13; Q-SEC-09.

## EPA-P14 — Business commit cuts and host independence

Layer: production. Profiles: N2/N3/N4. Fixture: old permitted work and replacement_policy.

Vectors: business_before_activation, activation_before_business, host_logout_ui_close.

Actions: Race actual old-grant protected business work against activation using barriers at business/authority commit. Separately log out/close only the host UI while another admitted Client performs still-permitted work.

Expected: Business committed before activation retains its original outcome/actor and is not repeated or relabelled. Activation committed first denies work whose current grant has been removed. One authoritative writer continues independently of cashier presentation; no UI lock/logout/close becomes branch shutdown or replacement promotion.

Sources: PC User journey/Failure and recovery; OWNER-MASTER; CASH-06; REL-03/04/07; UX-07; Q-RES-01/04; Q-NAV-07; Q-DB-05.

## EPA-M01 — Windows installed owner acceptance

Layer: owner_manual. Profiles: N2/N3/N5. Fixture: P01 journey and P12 lifecycle originals.

Vectors: windows.

Actions: On the named physical/installed platform exercise complete English/LTR and Arabic/RTL input/review, keyboard/touch and available assistive technology. Inspect target/revisions/bounds and explicit prepare/approve/activate/lookup decisions. Test native host lock/background/termination/reopen and owner-switch/late response; record the platform operating contract.

Expected: Full content remains readable and accessible without developer tools, secrets/sensitive targets never leak, decisions remain distinct, actual service availability is truthful and original recovery is explicit. Windows/macOS UI close leaves the authorized service operating where its contract permits; Android foreground/lifecycle and iPhone/iPad active-app hosting limits are honored. iPad rotation/compact/expanded/multitasking and iPhone/iPad actual gestures need their own observations. No physical pass is inferred from simulator, build or another platform.

Sources: PC Verification; COMPANY 7/8; REL-07; UX-05/06/07; Q-UX-01/02/03; Q-NAV-04/10; QUALITY 14.

## EPA-M02 — macOS installed owner acceptance

Layer: owner_manual. Profiles: N2/N3/N5. Fixture: P01 journey and P12 lifecycle originals.

Vectors: macos.

Actions: On the named physical/installed platform exercise complete English/LTR and Arabic/RTL input/review, keyboard/touch and available assistive technology. Inspect target/revisions/bounds and explicit prepare/approve/activate/lookup decisions. Test native host lock/background/termination/reopen and owner-switch/late response; record the platform operating contract.

Expected: Full content remains readable and accessible without developer tools, secrets/sensitive targets never leak, decisions remain distinct, actual service availability is truthful and original recovery is explicit. Windows/macOS UI close leaves the authorized service operating where its contract permits; Android foreground/lifecycle and iPhone/iPad active-app hosting limits are honored. iPad rotation/compact/expanded/multitasking and iPhone/iPad actual gestures need their own observations. No physical pass is inferred from simulator, build or another platform.

Sources: PC Verification; COMPANY 7/8; REL-07; UX-05/06/07; Q-UX-01/02/03; Q-NAV-04/10; QUALITY 14.

## EPA-M03 — Android installed owner acceptance

Layer: owner_manual. Profiles: N2/N3/N5. Fixture: P01 journey and P12 lifecycle originals.

Vectors: android.

Actions: On the named physical/installed platform exercise complete English/LTR and Arabic/RTL input/review, keyboard/touch and available assistive technology. Inspect target/revisions/bounds and explicit prepare/approve/activate/lookup decisions. Test native host lock/background/termination/reopen and owner-switch/late response; record the platform operating contract.

Expected: Full content remains readable and accessible without developer tools, secrets/sensitive targets never leak, decisions remain distinct, actual service availability is truthful and original recovery is explicit. Windows/macOS UI close leaves the authorized service operating where its contract permits; Android foreground/lifecycle and iPhone/iPad active-app hosting limits are honored. iPad rotation/compact/expanded/multitasking and iPhone/iPad actual gestures need their own observations. No physical pass is inferred from simulator, build or another platform.

Sources: PC Verification; COMPANY 7/8; REL-07; UX-05/06/07; Q-UX-01/02/03; Q-NAV-04/10; QUALITY 14.

## EPA-M04 — iPhone installed owner acceptance

Layer: owner_manual. Profiles: N2/N3/N5. Fixture: P01 journey and P12 lifecycle originals.

Vectors: iphone.

Actions: On the named physical/installed platform exercise complete English/LTR and Arabic/RTL input/review, keyboard/touch and available assistive technology. Inspect target/revisions/bounds and explicit prepare/approve/activate/lookup decisions. Test native host lock/background/termination/reopen and owner-switch/late response; record the platform operating contract.

Expected: Full content remains readable and accessible without developer tools, secrets/sensitive targets never leak, decisions remain distinct, actual service availability is truthful and original recovery is explicit. Windows/macOS UI close leaves the authorized service operating where its contract permits; Android foreground/lifecycle and iPhone/iPad active-app hosting limits are honored. iPad rotation/compact/expanded/multitasking and iPhone/iPad actual gestures need their own observations. No physical pass is inferred from simulator, build or another platform.

Sources: PC Verification; COMPANY 7/8; REL-07; UX-05/06/07; Q-UX-01/02/03; Q-NAV-04/10; QUALITY 14.

## EPA-M05 — iPad installed owner acceptance

Layer: owner_manual. Profiles: N2/N3/N5. Fixture: P01 journey and P12 lifecycle originals.

Vectors: ipad.

Actions: On the named physical/installed platform exercise complete English/LTR and Arabic/RTL input/review, keyboard/touch and available assistive technology. Inspect target/revisions/bounds and explicit prepare/approve/activate/lookup decisions. Test native host lock/background/termination/reopen and owner-switch/late response; record the platform operating contract.

Expected: Full content remains readable and accessible without developer tools, secrets/sensitive targets never leak, decisions remain distinct, actual service availability is truthful and original recovery is explicit. Windows/macOS UI close leaves the authorized service operating where its contract permits; Android foreground/lifecycle and iPhone/iPad active-app hosting limits are honored. iPad rotation/compact/expanded/multitasking and iPhone/iPad actual gestures need their own observations. No physical pass is inferred from simulator, build or another platform.

Sources: PC Verification; COMPANY 7/8; REL-07; UX-05/06/07; Q-UX-01/02/03; Q-NAV-04/10; QUALITY 14.

## Vocabulary correction — required unknown-permission subruns

The [public vocabulary](../../contracts/LOCAL-EMPLOYEE-POLICY-VOCABULARY.md)
contains `PERFORM`, `REQUEST`, `APPROVE`, `ADMINISTER`, `EXPORT`; performing
`ORDER_READ` uses `PERFORM`. The twelve affected fixture permission values are
corrected without changing scope, actor, allow/deny, ownership, named subject,
targets, bounds, revision or business expectations. The explicit ORDER_READ deny
therefore denies the same protected read as its corresponding allow.

EPA-C05/unknown_permission and EPA-P02/unknown_permission each require two
separately recorded subruns. Their original named vectors and original unknown
permission fixture remain present.

| Subrun | Exact input/action | Expected observation |
| --- | --- | --- |
| unknown_action | Original `grant_invalid.unknown_permission`: `UNKNOWN_SYNTHETIC_ACTION/PERFORM`; apply through each existing case's original action | Preserve every original rejection assertion unchanged. |
| unknown_verb_read | Start from corrected `replacement_policy`; replace only `/grants/2/permission` with `grant_invalid.unknown_verb_read`, exactly `ORDER_READ/READ`; all other fields stay exact | Reject safely; no accepted unknown verb, coercion to PERFORM, dropped grant, eligible policy review, approval or activation. Preserve the active complete policy, original grants, session authority and protected business baseline; only the original permitted audit/history/throttle effects may occur. |

Stable subrun IDs are `EPA-C05/unknown_permission/unknown_action`,
`EPA-C05/unknown_permission/unknown_verb_read`,
`EPA-P02/unknown_permission/unknown_action`, and
`EPA-P02/unknown_permission/unknown_verb_read`. All start NOT RUN.
The totals remain 45 groups / 174 named vectors (26 controlled/113,
14 production/56, five owner/5); the two vectors have explicit subrun coverage.

Use only the existing assigned supported input boundaries and layers. A literal
unknown verb that cannot be represented at a genuine boundary remains an
explicit NOT RUN/BLOCKED binding limitation. Do not fabricate a parser, new
remote procedure or accepting type adapter, or substitute a controlled rejection
for native integration. Record each subrun's layer, platform/driver, network,
input binding and actual result separately; a result for one cannot satisfy the
other. The genuine native, unknown-outcome, restart/recovery, ownership, deny,
current-authority and owner-platform obligations elsewhere remain unchanged.

Sources: public vocabulary (all bullets); original COMPANY §§1–2; DOMAIN §4.1;
OWN-03; CFG-03/06. See rationale.md for the public example contradiction.
