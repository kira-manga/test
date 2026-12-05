# Original FOOD payment value mismatch — 10 November 2026

Production source `b99299fd` adds a distinct ordinary `ApplyOriginal` historical
proof and retained-result DATA source for `Pending(VALUE_OR_TENDER_MISMATCH)`.
It addresses the source-backed Pending disclosure obligation in the independent
[FFRC-014](../../designs/food-financial-rpc-v1/cases.md) contract. This is an
implementation record, not a new independent test freeze or acceptance result.

The actual native BEFORE application must be the initial storage-generation1 /
domain-revision0 row, paired with its actual preceding native raw original. The
installed business producer proves the complete Start, native raw, master/client
source pair, fences and lineage claims. It derives the mismatch from the immutable
instructed and captured value/tender using the same predicate as live Apply, then
compares the exact retained result, authorization requirement and resource set.
No current collection/cash/accounting projection supplies historical proof.

The requirement reason remains `food.payment.pending`; the retained rejection code
remains `food.payment.pending_reconciliation`. The closed native capture selector
uses the actual requirement subtype/revision rather than the shared command name.
Historical command-only selection and the original `AlreadyApplied` API remain
AlreadyApplied-only; its domain1/storage2 checks are unchanged. The two public
historical effect-check methods require their respective exact profile.

Native original ownership, original enrolled/founding employee provenance, full
captured dependencies and exactly five nonbusiness mutations remain core-owned.
The rejection has no aggregate writes, claims, jobs, stock/money effects, approval,
physical action or final business deadline. DATA supplies no current CASH_READ,
original-recovery, employee, device or Master permission. Current authorization
remains separately enforced. Missing/incompatible sources and every other Pending
reason or resolution/supervised form remain unavailable through this new source API.

No wire format, schema, command identity, accepting default, test input/assertion
or frozen expectation changed. No dedicated independent mismatch-history harness
has been designed or executed by this implementer. Existing regressions and
platform compilation are tracked separately; they cannot qualify the new positive
historical lane or establish native/owner acceptance. Required independent review
and focused semantic qualification remain open development verification.

At `b99299fd`, the unchanged existing sales/database suites passed **1,652 methods**
(585 sales,1,067 database), with two explicit database namespace skips and zero
failures/errors. Android and both iOS device/simulator klib targets compiled.
[Exact commands, counts and XML hashes](check-results.json). This regression result
does not establish a positive native mismatch-history execution or focused independent
qualification of the new lane.
