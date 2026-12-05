# Cases — catalog-original-publication-membership-v1

Ten groups, all `NOT_RUN`; semantic specification is `READY_FOR_FREEZE`.
Production data/codec/binding routes and genuine native custody are `UNBOUND`.
No existing design, freeze or protected path changes.

Every group traces to #62/#35/#51 and original LF-CAT-03/LF-RES-05 as assigned by
[LOCAL-CATALOG-ORIGINAL-PUBLICATION-MEMBERSHIP.md](../../contracts/LOCAL-CATALOG-ORIGINAL-PUBLICATION-MEMBERSHIP.md).
Numbered references below use that contract's “Observable requirements.”
[OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md) supplies independent
verification, genuine persistence/communication, duplicate/lost reply/restart
and authority-change obligations. The business context preserves units and
records under original
[POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md),
§6; this design adds no catalog-unit arithmetic cases.

## Shared semantic inputs and boundaries

[fixtures.json](fixtures.json) supplies one exact synthetic original context:
company/root, generation, frame/original anchor, operation, actor, payload,
native parent, signed child, intent and opaque dependency test bytes. OUT-A and
OUT-B are completed at the original cut; OUT-A has never been branch-activated.
OUT-P is prepared, OUT-S is signing intent and OUT-L completes later.

Expected original membership is exactly OUT-A + OUT-B, retaining their exact
identities/content. Membership is compared as a set; no wire ordering is guessed.
The source is complete **native-local** membership, not company-global history.

Field names, root/frame/payload tokens and opaque hex test blobs are fixture
notation. They are not claimed canonical native records or public API fields.
Bind real existing bounded data/codec and binding validation without changing
these semantic expectations. Actual canonical request/result bytes, refusal
code, commitment algorithm/value, native keys/signatures, authorization/resource
schema and legacy golden bytes are `UNBOUND`, rather than invented.

For each group, vary one listed dimension at a time and compare the entire
expected observation/binding/outcome conservation, not a supplied completeness
flag or digest. A positive portable equality check proves only that portable
property. It establishes no historical custody, employee authorization, current
protected-result permission, restored session or writer admission.

## Portable data, codec and binding groups — #59

Use real public bounded data/codec/binding validation when wired. No native
custody is claimed. Network is local only, central services held;
host platform/minimum OS and concrete API binding remain `UNBOUND`.

| Group | Finite inputs/actions | Exact semantic expectation | Requirements |
| --- | --- | --- | --- |
| CPM-P01 | Complete source with A/B/P/S; complete empty; complete prepared/signing-only; unavailable with no rows; unavailable with partial A. | Complete nonempty contains exactly A/B, including unactivated A, count 2. Complete empty and prepared/signing-only are known-empty, count 0. Unavailable/uncertain stays unavailable: no coercion to known-empty, accepting partial rows or durable unit-history refusal; no activation business effects/claims/jobs. | 1, 2, 4 |
| CPM-P02 | Deterministic completed sets of 0, 1, 256 and 257 identities/content; round-trip the real existing bounded codec. | 0/1/256 are valid complete bounded data; preserve every identity/content and context. 257 is not accepted as complete bounded membership, never truncated or fabricated empty. Preserve complete-versus-unavailable distinction. Codec bytes remain unbound. | 2, 6 |
| CPM-P03 | Original A/B; later P completion, L completion/activation/generation change; original A missing; same original A identity with changed content. | Original set/content remains exactly A/B. Later entries cannot enter it. Missing/mutated original output fails closed; current outputs cannot repair the original. No business effects/claims/jobs. | 2, 5 |
| CPM-P04 | Exact context-equality control; independently wrong company/root/generation/frame/anchor/operation/actor/payload/parent/child/intent/dependency bytes/commitment; flag-only, digest-only or current-snapshot evidence. | Each mismatch fails original binding and cannot authorize protected release. Check context against observation and every referenced output. Correct portable equality does not prove native owner custody or employee authority. Flags/digests/current data alone never establish historical membership or permission. | 3, 5, 7 |
| CPM-P05 | Same original observation on Apply and genuine durable unit-history refusal; source-unavailable control. | Both retain the exact original observation and original request/result identities. Refusal conserves exact original canonical result, authorization/resources and five literal nonbusiness changes; zero business mutations/claims/jobs. Apply conserves legitimate original effects, with no reapplication during recovery. Unavailable never becomes a durable unit-history refusal or fabricated five-change refusal bundle. | 4 |
| CPM-P06 | New observation absent from legacy V1 representation; legacy original needing membership it never captured, with current known-empty/nonempty membership or retained refusal code. | Preserve existing V1 schema, request/result identities and legacy anchor/intent bytes exactly; do not insert an empty observation. Missing historical evidence stays held; neither current membership nor retained code repairs it or releases a protected result. | 6 |

CPM-P02's exact synthetic set is specified by indices 1…count, a fixed UUID
prefix plus a 12-character padded lowercase hexadecimal index, and content token
`portable-completed-output-` plus the ordinary decimal index. This generates
distinct identities, including all 256 boundary members and the 257th overflow
member. It specifies test data, not a native encoding.

CPM-P05's actual canonical refusal code/bytes, resource schema and legitimate
Apply effects bind to existing public activation rules and authentic originals.
No unit-history outcome is reverse-engineered from implementation code. Five
counted rows alone do not satisfy the native preservation obligation.

## Genuine native custody and restart obligations — #63

These are `UNBOUND/NOT_RUN`. They need actual native keys/storage, the actual
native owner/transaction exclusion and public command/recovery/release paths.
Synthetic local business data are allowed; synthetic proof is not genuine
custody. Do not claim these obligations from portable objects, in-memory data,
fake signing/locking flags or substituted current snapshots.

| Group | Finite native actions/variants | Exact requirement | Requirements |
| --- | --- | --- | --- |
| CPM-N07 | Genuine Apply and durable-refusal originals. Establish completed A/B before the actual native cut; P prepared then completed after cut; S signing intent; L completed after cut. Separately make completion order/state uncertain. | The owner validates the same exclusion-scoped observation and actual dependency bytes/commitment, bound to all original dimensions. Include complete A/B; exclude P/S/L at the original cut. Uncertain source is unavailable, not empty or durable refusal. Apply/refusal retain the observation equally. Refusal has exact original result/authorization/resources/five literal nonbusiness changes and no business effects/claims/jobs. | 1–4 |
| CPM-N08 | Recover those genuine originals after P/L completion, branch activation and today's generation changes. | Select exact retained original membership and authenticate every original immutable output identity/content/company/root. Return the byte-identical original outcome, preserving original authorization/resources. Later membership cannot reinterpret or repair it; no second business application/claims/jobs. | 5 |
| CPM-N09 | Independently mismatch original bindings, actual dependency bytes/commitment, referenced output company/root/content, or native custody; remove an output/dependency; substitute flags/digest/current data; count five changes without valid literal custody; legacy original lacks required evidence. | Invalid evidence fails closed. Missing/uncertain/uncaptured original proof stays held; do not fabricate membership or disclose protected results from invalid proof. Keep genuine originals immutable and test disposable derived candidates. No business mutations/claims/jobs. | 3, 5, 6 |
| CPM-N10 | Identical duplicate, lost reply after durable commit, process termination and installed restart with actual native keys/storage. Separately deny current release permission, revoke session, withhold writer admission, then satisfy current authorization and recovery admission through legitimate paths. | Authorized admitted recovery returns the byte-identical original outcome/membership without a second decision/business effect. Original proof restores no session, grants no permission and authorizes no restarted writer. Current Master release authorization, original outcome conservation and recovery admission remain independent. Preserve uncertain originals. | 7; owner directive Test-design separation |

For CPM-N07, native timing evidence must place completion definitively before
or after the operation's actual observation. Uncertain ordering is an
unavailable variant; the executor cannot choose whichever cut fits the result.
Prepared/signing entries must not be promoted to completed membership by a
later lookup.

Retain exact original observation, actual dependencies/commitment, company/root,
generation, frame/anchor, operation/payload/actor, native parent, signed child,
intent, completed outputs and original outcome custody. A durable refusal needs
the exact five nonbusiness changes and their genuine original relationships,
not merely a mutation count. Current permission or writer admission remains
separate even when every historical field is correct.

## Execution record

Freeze before wiring. Any altered input/assertion/outcome requires a separately
versioned independent requirements rationale preserving the old expectation.
Record tested revision, real binding, platform/minimum OS, synthetic prerequisites,
local-network/failure variant, unchanged expectation and actual evidence. Keep
NOT_RUN/BLOCKED/FAIL/PASS distinct.

Required non-device integration belongs #59. Actual native keys/storage,
installed restart and direct/emulator/simulator/physical runs belong #63 and are
pending until genuinely run. Missing implementation and failed required
non-device tests remain development work. Central services stay held. No
unresolved owner policy choice blocks this semantic freeze; representation,
custody and runtime bindings remain explicit verification gaps.
