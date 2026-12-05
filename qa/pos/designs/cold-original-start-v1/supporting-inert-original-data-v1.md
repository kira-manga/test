# Inert original DATA — additive frozen supporting cases v1

This additive v1 preserves the existing COS-001 through COS-012 cases and fixtures
unchanged. All supporting cases are UNRUN. The scope is comparison of complete
immutable original descriptors as **inert DATA**. No production type, constructor,
wire schema, proof API or algorithm is specified. These fixture field labels
describe observable bound content, not new application interfaces.

Complete identical original descriptors match, including a separately constructed
identical copy. Changing an originally bound descriptor does not match. MATCH
means only that the compared original DATA agree. It establishes no authenticity,
complete native lineage, custody, current permission, current closure, admission,
dispatch capability, accepted physical observation or executed business effect.
Copied/scalar fixture DATA may agree without being usable native proof.

The separate [fixture JSON](supporting-inert-original-data-fixtures-v1.json) fixes
the reference descriptor, positive input and one-field changes. Its opaque
certificate/requirement/source labels are synthetic comparison DATA, not real
certificates, account bytes or valid credentials. If a concrete production binding
uses another representation, preserve every original bound field and exact
equality/mismatch assertion; do not omit a field to obtain a passing result.

## Requirements and test layer

Sources are [physical behavior v1](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md)
§Public local interaction and recovery semantics (exact original instruction,
captured outcome, same operation/no materially changed content, no current grant);
[Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md) (historical authority
is not a current grant); [domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§§2.2–3 and 5.1–5.3 (original actors/content and exact stored result);
[original device admission](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md)
§Entry and authority (a certificate is DATA, not a dispatch permit).
The last source supplies only this DATA/authority distinction; it does not define
a tender certificate or authorize a new tender-native mechanism.

These are narrowly labeled **non-device supporting DATA checks**, through an
existing comparison boundary where available. They may provide unit/supporting
evidence for exact-original matching under REL-04 and Q-SEC-09. They do not pass
those scenarios/gates, the main COS cases, monetary acceptance, SQLite durability,
native cold reopen, credential verification, LAN, UI or device qualification.
The real COS workflow and its production integration remain separate and UNRUN.
An unavailable comparison binding is BLOCKED; no accepting native producer or
fake authenticated principal may be installed to manufacture stronger evidence.

## COS-DATA-001 — complete identical descriptors match

**Input:** Reference D-A; compare it with itself and the separately constructed
complete identical candidate D-A-COPY. Include the original actor, operation,
command, source, captured Start/instruction, captured certificate, captured
requirement and captured outcome descriptors, with their nested bound fields.

**Actions:** Compare each complete candidate with the captured reference through
the existing inert comparison boundary.

**Expected:** MATCH for both inputs. Object identity, callback ownership or current
session permission is not inferred from equal DATA. There is zero new authority,
new instruction, native consumption or business execution from either comparison.

## COS-DATA-002 — each changed bound top-level descriptor does not match

**Input:** Start from D-A-COPY for each independent variant. Change exactly one of
the eight top-level bound fields in `top_level_one_field_changes`, retaining every
other field and the original operation identity.

**Actions:** Compare each changed complete candidate against unchanged D-A.

**Expected:** DOES_NOT_MATCH for all eight variants. No materially changed actor,
operation, command, source, captured Start, certificate, requirement or outcome
descriptor may masquerade as the original. The unchanged reference remains
unchanged. Mismatch creates no new authority, instruction or execution either.

## COS-DATA-003 — nested original content remains bound

**Input:** Start from D-A-COPY for each `nested_one_field_changes` variant. Change
exactly the named originally bound source-cut, Start/instruction or physical-outcome
field. The operation ID and all unrelated descriptors remain identical.

**Actions:** Compare every complete variant against D-A, then compare a fresh
complete D-A-COPY again.

**Expected:** DOES_NOT_MATCH for each nested one-field change; the unchanged copy
still MATCHES. Another actor/device/presentation, different source cut, amount,
currency, tender, document or physical outcome cannot be ignored because the
operation ID agrees. The successful original received 15,000/change 3,000/net
12,000 fixture DATA do not change. No comparison runs money movement or creates
authority. This checks descriptor matching only, not canonical proof validity.

## COS-DATA-004 — matching, mismatch and disposal remain inert

**Input:** The MATCH and DOES_NOT_MATCH inputs from COS-DATA-001/002/003; no genuine
native proof, current principal, dispatch permission or business-execution binding
is supplied by these inert fixtures.

**Actions:** Repeat a match and mismatch. Where the supported comparison boundary
owns a close/dispose operation, dispose that comparison context. Inspect only its
comparison result and any directly exposed authority/execution effects.

**Expected:** Comparing identical complete DATA remains MATCH and each changed
candidate remains DOES_NOT_MATCH while comparison is supported. None of match,
mismatch, repetition or disposal issues a current session/approval/admission,
consumes an original native action, publishes a new physical instruction or
executes any business operation. A comparison/disposal success is never native
settlement/current-closure proof. Behavior of comparison after disposal is not
specified here. Zero supporting effects cannot be reported as a verified cash,
stock, receipt, protected-history, native or COS workflow outcome.

Version rule: retain this additive supporting v1 and the original COS v1. Any
later correction needs a separately derived version/rationale; executable bindings
must not weaken the frozen fields, assertions or no-authority limit.
