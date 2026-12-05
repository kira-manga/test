# Return-rights presentation cases — version 1

Every case and variant below is `NOT_RUN`. Sources resolve through [README.md](README.md).
Use [fixtures.json](fixtures.json) unchanged. Freeze inputs and expected outcomes
before a separate executor binds a harness. Coordinate races with explicit
barriers at the named read/release boundaries, not elapsed-time sleeps.

## Common assertions

For a refusal, absent/unavailable state or ended/cancelled lease: no policy terms,
notices, rule rows or activation attribution are released, including a transient
protected frame or retained previous page. For every case: documentary selection
creates zero signing, activation, sale, return/refund, stock, entitlement,
customer-balance, positive qualification or customer-delivery-evidence effects.
L1 checks observable page output and mutation dispatch only; genuine committed
business-state checks belong to RRP-INT-06.

Shared L1 profiles: controlled replies only; Catalog and Setup; deterministic
schedule; English/Arabic for presented states. Exact protocol outcomes specified
below are `INVALID_INPUT`, `UNAVAILABLE`, `SESSION_ENDED`, `NOT_IMPLEMENTED`, or
propagated cancellation. Documentary `ABSENT` and `SOURCE_UNAVAILABLE` are distinct
valid read statuses, not malformed-response outcomes.

## Controlled-reply L1 slices

### RRP-001 — current navigation availability and permission hint

Sources: PRESENTATION navigation; CP §§7–8; AS CFG-05/06; Q-NAV-01, Q-SEC-06.
Fixtures/inputs: `navigationAvailability`, both workflows, all four support/hint
combinations. Action: open the parent workflow and inspect current-policy link.
Expected: link offered iff installed read exists AND hint permits
`CATALOG_ACTIVATE`/`ADMINISTER` for the actual branch-ID target. Offering/opening no link does not produce a policy
or mutation; a visible link alone never establishes Master authority.

### RRP-002 — current selector maps to protected current read

Sources: PRESENTATION navigation/result binding; ACTIVATION Public commands and reads,
Version-one result fields; BP §2.2; AS CFG-06; Q-NAV-01.
Fixtures: `currentSelection`, `F-RRP-A`, `currentQuery`. Action: select current
with the actual session company, no parent/revision/search/page/price preview.
Expected: selected page obtains the protected `CURRENT`/null read; canonical query
is exactly `{"kind":"CURRENT","id":null}`. Response must match the complete
session organization/company/branch scope. The A page is documentary only and
uses A's complete required metadata; no UUID alone or client hint supplies it.

### RRP-003 — retained history differs from today's activation

Sources: PRESENTATION historical attribution; ACTIVATION Atomic persistence and recovery;
CP §5; AS RET-09/13; Q-DB-02, Q-SEC-04.
Fixtures: A retained, B declared current; `historicalSelection`, `historicalAQuery`.
Action: select A directly, then current, then A again in each workflow.
Expected: A queries exact `PUBLICATION`/A UUID and accepts an A response even though
B is current. A retains company/local revisions `"0"`/`"1"`, original A operation,
actor, permission revision `"7"`, time, notices and 14/30/7 periods. Current B shows
`"1"`/`"2"`, B operation/actor/permission revision `"8"`, time and 21/45/5 periods.
History explicitly labels attribution/local revision as original activation;
there is no relabeling of A as today's local revision or current actor/time.

### RRP-004 — complete literal documentary values and language switching

Sources: PRESENTATION literal/locale/supplemental attribution; PUBLICATION Published
definition and Version-one public wire boundary; CP §§5/9; OP §8.1;
AS RET-11/12/13; Q-UX-01/02.
Fixtures: A and B, every `requiredVisibleValues` field and every rule row.
Action: view each fixture as current and historical; English→Arabic→English.
Expected: all eleven category/reason rows retain exact codes and typed meanings,
treatments, nulls, periods and specific exception bases. Show jurisdiction `EG`,
retained Unicode source URI and access date, policy/publication IDs, company
revision, original active revision, operation/actor/time and original permission
revision. Selected locale displays its exact retained notice, including punctuation
and Unicode; both literal notices stay in shared page data across switches.
Localizing labels does not normalize/retranslate notices, source or IDs. Validate
key/digest bindings without requiring signature-approval controls or digest display.

### RRP-005 — genuine absence is documentary absence

Sources: PRESENTATION ABSENT; ACTIVATION result fields; CP §5; AS RET-10/13.
Fixtures: `F-RRP-ABSENT`; current and a genuinely unretained historical UUID.
Action: deliver exact canonical `{"status":"ABSENT","activation":null}`,
including after a prior published page.
Expected: show no retained policy found. Do not show universal return denial,
expired rights, zero-day eligibility, prior terms or activation attribution.
Missing actual sale/receipt/qualification facts remain pending elsewhere.

### RRP-006 — unavailable source is distinct from absence

Sources: PRESENTATION SOURCE_UNAVAILABLE; ACTIVATION Atomic persistence and recovery,
result fields; OP §8.1; AS RET-10/13; Q-DB-06.
Fixtures: `F-RRP-SOURCE-UNAVAILABLE`; both selectors; previous A page present.
Action: deliver exact canonical `{"status":"SOURCE_UNAVAILABLE","activation":null}`.
Expected: show unavailable documentary evidence, distinct from no retained policy;
release no prior/new terms or attribution. Do not offer recreation, overwrite,
signing, activation or an actual return decision.

### RRP-007 — exact branch scope rejects foreign replies

Sources: PRESENTATION exact current branch scope; ACTIVATION result fields;
BP §2.2; AS CFG-06; Q-SEC-01/09.
Fixtures: `scopeMismatchVariants`, A historical and B current.
Action: substitute each wrong organization, company or branch scope separately.
Expected for every variant: `UNAVAILABLE`, zero policy page/content and zero
business actions, even with a permissive hint, valid-looking UUIDs or prior grant.

### RRP-008 — requested publication and retained source bindings

Sources: PRESENTATION historical identity; ACTIVATION Version-one result fields;
PUBLICATION Version-one public wire boundary; BP §§2.1/2.2; AS CFG-06;
Q-SEC-07/09.
Fixtures: `referenceMismatchVariants`, `historicalPublicationMismatch`.
Action: vary reference organization/company, publication, policy, company revision,
key or body digest; also request A but return internally consistent B.
Expected: every mismatch yields `UNAVAILABLE` with no page. Reference identities,
revision/key and domain-prefixed definition digest must bind to the exact envelope;
bare-definition/envelope hashes are refused. Historical B cannot satisfy requested
A. Current reads need exact scope/source binding, not a caller-supplied current UUID.

### RRP-009 — malformed reply cannot become a published/absent page

Sources: PRESENTATION malformed responses; ACTIVATION Version-one result fields;
PUBLICATION Version-one public wire boundary; BP §2.1; Q-SEC-07.
Fixtures: every `malformedResponseVariants` entry, for both selectors.
Action: inject each named raw/semantic malformed response without repairing it.
Expected: `UNAVAILABLE`, no page/content/attribution. Unknown/inconsistent status,
missing/extra/duplicate/reordered fields, wrong scalar types, invalid revisions,
identity/time, non-string/noncanonical envelope or malformed rule are never
silently normalized, guessed, trusted or treated as valid absence.

### RRP-010 — mixed/unsupported selectors fail before a read

Sources: PRESENTATION selector restrictions; ACTIVATION query contract;
BP §2.2; AS CFG-06; Q-NAV-01, Q-SEC-07.
Fixtures: every `invalidSelectorVariants` entry applied to its stated bases/workflows.
Action: request a wrong current company, invalid/missing historical UUID, parent,
revision, search, pagination, price-preview or a non-Catalog/Setup workflow.
Expected: `INVALID_INPUT`; zero protected read invocation, policy page and mutations.
An unsupported workflow must not reinterpret the documentary selector as catalog,
price-preview or another entity lookup.

### RRP-011 — permissive/cached hint cannot override Master refusal

Sources: PRESENTATION hint is not authority/direct historical reads;
ACTIVATION current protected disclosure; BP §§2.2/5.4/6; AS CFG-05/06;
Q-SEC-06/09.
Fixtures: installed support, permissive/cached hint, A UUID known, controlled current
Master permission refusal; both selectors, including a previously published page.
Action: reselect current and direct A history; deliver the permission refusal.
Expected: each selection uses protected authority rather than cached documentary
content. Preserve the safe permission-refusal meaning; release no page/terms or
attribution. A recoverable minimal operation receipt supplies no policy-read grant.
This controlled slice does not prove the Master actually enforces the permission.

### RRP-012 — missing support stays unimplemented

Sources: PRESENTATION installed support/NOT_IMPLEMENTED; AS CFG-06; Q-NAV-01.
Fixtures: installed read absent, live lease; current and direct historical selector.
Action: attempt each documentary selection without installed support.
Expected: `NOT_IMPLEMENTED`, not `ABSENT`/`SOURCE_UNAVAILABLE` or a fabricated
publication. No current link, protected read dispatch, policy content or mutation.

### RRP-013 — lease ended/replaced before read

Sources: PRESENTATION credential-lease checks; AS CFG-05/06;
Q-SEC-04/06, Q-NAV-07, Q-DI-02.
Fixtures: `leaseVariants`, installed read, permitted hint; both selectors.
Action: end, revoke or replace the captured lease before protected read entry.
Expected: `SESSION_ENDED`, zero protected read invocation and no released page,
including same-user replacement. Prior content never passes into the next session.

### RRP-014 — lease change during read or before release

Sources: PRESENTATION checks before/after Master read; ACTIVATION current release
authority; AS CFG-05/06; Q-SEC-04/06, Q-NAV-03/07.
Fixtures: `leaseVariants`, A/B delayed reply; both selectors.
Action: barrier at read waiting, then at reply received but before page release;
end/revoke/replace the lease separately at each boundary, then deliver the reply.
Expected: `SESSION_ENDED`, no protected page/frame or retained response, no effects.
An old callback cannot publish into the same user's new lease or another user's
session. Real permission changes while a lease remains live require RRP-INT-01.

### RRP-015 — cancellation remains cancellation

Sources: PRESENTATION cancellation propagation; Q-NAV-03/09, Q-DI-02.
Fixtures: `cancellationBoundaries`; installed read, live lease; both selectors.
Action: cancel before read, while read waits and after reply before release.
Expected: propagate cancellation; no successful page or conversion to absence,
unavailability or eligibility. Before-read cancellation dispatches no read; an
already initiated read never releases its late result or causes a mutation.

### RRP-016 — replacement session reentry never reuses private page

Sources: PRESENTATION fresh scope/lease; BP §6; AS CFG-05/06;
Q-SEC-04/06, Q-NAV-06/07/09, Q-DI-02.
Fixtures: A shown under original lease, `replacementSession`, fresh matching reply
or authority refusal; both workflows, Back/tab/reentry variants.
Action: switch employee/session or organization/company/branch, then reenter.
Expected: zero A protected frames after replacement. Fresh current selection uses
the new actual company and fresh protected read with exact new branch scope;
history is reauthorized too. Refusal leaves no content. Old callbacks and Back/tab
state cannot restore A into the new session; normal restored-route acceptance
still requires authentication and protected validation.

### RRP-017 — documentary page exposes no action forms or effects

Sources: PRESENTATION no action forms/unrelated authoring cards; PUBLICATION
documentary boundary; ACTIVATION no business effects; CP §5; OP §8.1;
AS RET-01/09/10/11/12/13; Q-NAV-03, Q-UX-04.
Fixtures: all accepted/status/refusal replies, `F-RRP-EFFECTS`, no qualification facts.
Action: open current/history, switch locale, revisit and use available navigation.
Expected: no signing/editing/activation/return/refund/stock/evidence action form,
including unrelated catalog authoring cards while the selector is open. All named
mutation/signing dispatch counters equal zero. No actual receipt/delivery date,
positive entitlement/eligibility or customer proof is invented. Food change-of-mind
exceptions leave distinct defect/merchant-fault review; expiry/null/review is no
blanket denial. Original promised-sale policy remains literal and untouched.

### RRP-018 — exact revision and nullable-period presentation

Sources: PRESENTATION metadata/rules; PUBLICATION nullable fields/periods;
BP §2.1; CP §5; AS RET-11/12/13; Q-UX-02, Q-SEC-07.
Fixtures: `F-RRP-SCALAR`, A, B; English/Arabic current and historical.
Action: present the maximum canonical revision strings, baseline and longer periods,
then every exception/evidence-review row with nulls.
Expected: company, original active and permission revisions retain exact
`"9223372036854775807"` value without rounding or truncation. A=14/30/7 and B=21/45/5
remain their original documentary days. Null stays unspecified, never 0, unlimited,
expired or a customer-specific deadline. Source access date/original recorded time
never becomes customer receipt time; timezone or today's date creates no eligibility.

### RRP-019 — proper target-scoped hints and denials

Sources: PRESENTATION current/historical permission targets; CP §1; BP §4.1;
AS CFG-03/05/06; Q-SEC-06/09.
Fixtures: TARGET-01–04 and TARGET-06–10 for L1, installed support, live lease,
current and A/B historical selection in both workflows. TARGET-05 is a retained
unbound downstream authority obligation, not an immediately executable L1 fixture.
Action: evaluate the hinted current link/direct historical selection, then perform
the separately protected read or receive its permission refusal.
Expected: current hint is evaluated for actual branch ID, although UI selector
ID is company ID; historical hint uses the exact requested publication UUID.
Target-only grants are respected without requiring an untargeted grant. Granting
another branch, company-ID target or another publication does not broaden access.
Exact target deny wins over broader allows. Insufficient
access does not become ADMINISTER. Every bound matrix decision is exact; an allowed
hint still cannot supply policy content without the matching protected Master read.
TARGET-05 preserves symbolic `delegationCeiling: "DENY"` and its three false
expectations as the required refusal if an applicable genuine delegation
restriction is established. CP §1/BP §4.1 state the general restriction, but the
nonmonetary read contract supplies no amount/percentage or concrete additional
policy fact. This variant requires a separate observable authority contract or
activated restriction fact before execution. It invents no numeric ceiling,
synthetic amount or owner-only permission condition; its binding remains unverified.

## Genuine runtime acceptance obligations

### RRP-INT-01 — real protected read authority and revocation races

Status/layer: `NOT_RUN`, L2/L5 real production Master and authority/session storage.
Sources: ACTIVATION protected disclosure/release; PRESENTATION hint/lease boundary;
BP §§2.2/6; AS CFG-05/06; Q-SEC-01/04/06/09, Q-RES-01.
Inputs/actions: current/history with authenticated permitted employee, unauthenticated,
admitted-only, disabled/revoked employee, wrong branch/company and removed permission;
exact branch/publication-only grants, other-target grants, target denies over broad
allows; TARGET-05's general delegation restriction remains unbound pending its
separate observable authority contract/fact. Barrier permission/session revocation before read
and before protected release.
Profiles: N0/N1/N2; exact revision and actual independent authority activation recorded.
Expected: authorized reads alone disclose matching content; all unauthorized/race
losers disclose none. Pending central intent is not falsely reported activated.
Current/history remain denied after removal even if a separately authorized minimal
original operation receipt can be recovered; that receipt contains no signed terms.

### RRP-INT-02 — retained producer/history survives replacement and restart

Status/layer: `NOT_RUN`, L2/L5 production SQLite/Master, fresh process/connection.
Sources: ACTIVATION Atomic persistence and recovery; PUBLICATION retained sources;
AS RET-01/09/13; Q-DB-02/04, Q-RES-02/09.
Inputs/actions: use separately authorized genuine A then B activation producers;
read current and A history, repeat reads after lost response, restart and reauthenticate.
Profiles: N0/N1/N2/N4/N5, each executed platform/driver recorded.
Expected: current B and historical A preserve exact signed bytes, source/reference
and original operation/actor/revisions/time. A is not forced equal to current pointer.
Publication generation stays `"1"`; history read does not change pointer/producer,
sign again or create an activation. Current disclosure permission is rechecked.

### RRP-INT-03 — genuine native source trust, never fixture signatures

Status/layer: `NOT_RUN`, installed native company-publication trust and real Master read.
Sources: PUBLICATION Authority/native binding; ACTIVATION signature/source validation;
BP §2.2; AS CFG-06; Q-SEC-01/07/10.
Inputs/actions: genuine original owner-signed exact-domain source; wrong company,
unknown key/trust, wrong domain/kind, changed definition/signature and corrupt producer.
Profiles: supported native platforms separately; synthetic local identities only.
Expected: only authentic matching source can yield PUBLISHED. Invalid/unknown or
unverifiable retained sources yield unavailable, never absence, invented durable
signature proof or content. Employee activation/read authority is not company signing
authority. The zero-filled L1 envelopes are forbidden substitutes for this proof.

### RRP-INT-04 — admitted RPC and protected local adapter

Status/layer: `NOT_RUN`, L3/L5 real encrypted admitted P2pKit RPC and same-device adapter.
Sources: ACTIVATION query/result/protected authority; PRESENTATION selectors;
BP §§2.2/6; AS RET-01, CFG-05/06; Q-SEC-01/02/07/09, Q-RES-04.
Inputs/actions: both exact canonical queries, unknown historical UUID, malformed
selectors, wrong/retired device and changed session; partition, reconnect, lost,
duplicated, reordered and truncated replies. Record actual RPC/admission identity.
Profiles: N1/N2 startup without WAN, N3/N4 faults; every actually supported topology.
Expected: current authority/scope/source binding enforced through each real boundary;
no public relay/central prerequisite for provisioned local read, cached grant bypass,
alternative writer, false PUBLISHED/ABSENT or leak after late replies.

### RRP-INT-05 — installed shared workflows and physical localization/lifecycle

Status/layer: `NOT_RUN`, L4/L6 installed CMP with genuine local Master.
Sources: PRESENTATION workflows/literal/lease; CP §§7–8; AS CFG-05/06;
Q-NAV-06/07/09/10, Q-DI-02, Q-UX-01/02/03, Q §14.
Inputs/actions: repeat current/history/status/no-action/locale/session cases in real
Catalog and Setup, using keyboard/touch/assistive paths and route reentry; lock,
background, terminate/reopen and Back/tab/gesture cancellation where supported.
Profiles: Windows, macOS, Android phone/tablet, physical iPhone and iPad separately;
English LTR/Arabic RTL, compact/expanded profiles, N1/N2/N5. Record OS/device models.
Expected: required literal/source/identity/original attribution is legible and correct;
no action cards or protected frame after logout/revocation/recreation. iPhone evidence
does not establish iPad or desktop qualification. Only the documentary subset of
the broader navigation/accessibility/platform gates is covered here.

### RRP-INT-06 — corrupt/partial/recovered sources and real unchanged effects

Status/layer: `NOT_RUN`, L2/L5 production storage/Master and independent ledger reads.
Sources: ACTIVATION absence/unavailable/producer validation; PUBLICATION no business
effects/retained sources; CP §5; OP §8.1; BP §4.6; AS RET-01/09/10/11/12/13;
Q-DB-02/03/06/09/10, Q-RES-08/09.
Inputs/actions: exact `F-RRP-EFFECTS` business baseline plus authentic source; read
current/history, then isolated partial/missing/malformed/wrong-scope/producerless
pointer/reference/publication/result state and interrupted/corrupt restore variants.
Profiles: N1/N2/N5; preserve original evidence and use disposable synthetic copies.
Expected: only genuine missing pointer without contradictory claims yields ABSENT;
contradictory/corrupt/partial state is unavailable with no content/recreation/overwrite.
Fresh committed-state views equal the exact baseline stock/ingredient, sale/promise,
tender/cash, refund due, entitlement, claim and customer-balance values before/after
successful and refused reads. Original activation source/result/actor remains intact;
no new activation/signature/qualification/delivery evidence or business effect.
Restored reads reauthenticate; unavailable recovery is never fabricated as zero loss.
