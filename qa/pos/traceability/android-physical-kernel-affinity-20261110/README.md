# Exact Android physical kernel ownership — 10 November 2026

Production source `b02cea7a` corrects the Android native gate's association with
its actual kernel. The outer `AndroidSelfOwnedMasterService` and
`AtomicMasterStore` independently generate their service-incarnation IDs.
The original gate compared those different IDs for both acquisition and
instruction preparation, so an otherwise valid kernel binding was refused.

The original client now asks its genuinely owned active endpoint whether the
binding belongs to that endpoint's exact store and installed gate. The store
checks its own store/service incarnation IDs, scope, authority and issuing handler
by reference. Instruction preparation additionally checks the original core
origin, exact ingress endpoint/store/registration and native gate. The outer
Android service still requires its actual original client, peer and operational
owner; no caller ID or Boolean can install an owner. No native IO or employee
grant is supplied by this affinity observation. These overloads run only at the
native acquisition/recheck/instruction boundary outside Room; the separate
`current(view, participants)` path keeps its existing reference-only checks and
receives no lifecycle callback, monitor or native IO inside the transaction.

Current employee/policy/session authorization, original native catalogue/key/
journal ownership, employee custody capture/recheck, both journal acquisitions,
writer admission, final currentness, one-use physical publication and confirmed
cleanup remain required. There is no new constructor/default, signing/schema/
wire-format change, test-oracle change or native-budget change.

The predecessor `8998b875` Android run42902567642 returned a deferred Start after
native acquisition entered/returned, then confirmed native owner cleanup. That
unchanged executor does not project the deferred reason, so the precise runtime
refusal is not asserted from timing; the independent-ID source defect is directly
established by the two constructors and old equality comparison. Its failure is
preserved in [the predecessor record](../stock-resource-alias-batch-20261110/android-native-results.json).
Apple's same-source562 native common regressions passed, within their stated scope.

At exact clean source `b02cea7a`, **2,358 existing JVM methods passed**:1,067
Database plus1,291 gateway, with two explicit Database namespace skips and no
failures/errors. Android gateway and both iOS core/database klib targets compiled.
[Exact commands, source and XML hashes](check-results.json). These are existing
regressions and target compilation; exact-source packaging/native execution are
recorded separately. Existing tests exercise their existing assertions only; no dedicated
independent negative-affinity design or review is claimed by this implementation.
Every earlier unknown original remains unresolved. The original unsplit shared
30,000-ms native work budget and all frozen executor inputs/assertions/pass gates
remain unchanged. No whole COS-001, platform/Epic completion or owner acceptance.

Signed app/executor packaging and fatal lint passed at the same clean revision.
[App provenance](package-metadata.json), [executor provenance](executor-metadata.json),
[exact signed pair](apk-pair.json) and [package checks](package-check-results.json)
record the actual inputs. The unchanged executor SHA-256 is
`3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`;
the new app SHA-256 is
`55453b0b99ccce12dd318967fc85337f8cf66b3dec6be1fb887d2ffa38453e34`.

The first packaging attempt failed during app DEX merging with a Java heap
exhaustion. Without source changes, that task passed with a bounded larger build
heap. The ordinary pair packaging then completed, including fatal lint. The
initial failure and isolated remedy logs remain retained locally. This changed
build resource admission only; the application's original unsplit shared
30,000-ms native work budget is unchanged.

One changed-source API35/x86_64/AOT run is now dispatched:
[42909365613](https://github.com/kira-manga/test/actions/runs/42909365613),
auxiliary snapshot `f395b75b94e6d7f8a8083dccfdef4b28a2fcc812`.
[Dispatch provenance](native-dispatch.json) records the exact condition;
its actual failure is now recorded below. The auxiliary repository remains public
under the owner's latest instruction.

The actual run completed **zero methods**, with one started. All setup/business
steps through Begin Collection returned recorded replies; full Start preparation
returned during both preflight and the writer phase. Native acquisition returned,
then Start commit entered. The production loan reported `SalesRuleViolation` in
`RetailStockRequirements.allocations`, called by `sameCollectionCore` in the
V3 physical-outcome verifier. That helper unconditionally reads legacy
allocations, although this collection has normalized demand. The process then
ended with signal9. No commit return, durable Start reply or final native cleanup
was observed. This original remains unresolved; signal9 proves neither a timeout
nor rollback. [Verified pair, bounded phases, exception path and exact outcome](android-native-results.json).

A separate diagnostic projection now retains only closed public deferred-reason
names for future runs. It consumes the executor's existing retained reply; no
executor, fixture, assertion, pass gate or budget changed. Python syntax and
synthetic projection checks passed (allowed reason, withheld unknown/private
value, recorded reply without deferred reason, empty evidence). This is utility
sanity checking, not frozen/native qualification. This run used the predecessor
projection and therefore contains no new deferred-reason field.
