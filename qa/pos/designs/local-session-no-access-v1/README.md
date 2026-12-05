# Local session with no operational access — v1.0.0

Focused requirements and observable cases for #50. An enabled local employee
starts with a current valid session; the current master then actually activates a
policy that removes **every operational grant and protected projection**. Loss of
permission must be distinguishable from logout, expiry, disabled account or another
actual authentication failure.

The design contains six frozen cases. No application tests have been executed;
all execution states are `NOT RUN`, and no tested revision is claimed.

| Case | Observable requirement |
| --- | --- |
| LSNA-01 | Current valid employee loses all operational access; private presentation retires without invented logout or fallback grants. |
| LSNA-02 | Old Back history, dirty-workflow confirmation and late responses/errors cannot reveal private data or alter the safe replacement. |
| LSNA-03 | The current master denies actual stale/disconnected client requests independently of an old UI permission snapshot. |
| LSNA-04 | Safe authentication controls distinguish no-access, deliberate logout and actual invalid access; logout leaves cash custody/master intact. |
| LSNA-05 | An actual later narrow regrant permits fresh work without restoring retired private drafts, history or confirmation. |
| LSNA-06 | Lost-request/reply evidence and any original committed result survive permission loss, account switch and restart without replay, refund, acknowledgement or relabelling. |

## Minimal public behavior

Policy P11 keeps employee A enabled and its existing session valid, unexpired and
unrevoked. Empty operational permissions are authoritative. The former cashier
role, cached permission list, device admission, company-head proof, default role or
service identity supplies no fallback. Protected denial is a permission outcome;
it cannot by itself justify an expired/disabled/logged-out presentation.

When the UI learns the actual current denial, it retires private operational
views, input, subscriptions, confirmation and protected navigation history. A safe
session-control surface remains reachable. Its authentication-only status and
explicit refresh/logout intents cannot expose protected records, initiate work,
recreate rights or dispatch monetary recovery. No new request-access, developer,
admin or recovery action is introduced by this specification.

The master checks current policy even if the UI misses a notification or is
partitioned. An isolated client is not assumed to know an undelivered change;
it cannot independently finalize business work or treat old displays as current
authority. Late results/errors/completions from retired workflows cannot affect
their replacement. Reentry and a genuine later regrant do not restore retired
private transient drafts/history. Durable business records remain available only
through a new, explicit, currently authorized protected read.

Original unknown financial evidence is retained with its original operation,
request, actor and custody. Clearing presentation is neither reconciliation nor
permission to retry, charge, refund, acknowledge, adopt another actor's work or
replace master. A valid self-session does not create a recovery grant.

## Unresolved public mappings

- **OM-01 — zero-grant authentication admission/projection.** Original architecture
  §§6–7 and blueprint §6 propose `auth.login/refresh/me/logout`; they do not explicitly
  settle successful first login when every operational grant is absent, or the
  complete remaining authentication-only status/renewal admission and projection.
  The already-valid session boundary and deliberate logout are fixed. Positive
  first-login/status/renewal branches need a behavior-only public mapping and must
  remain `UNRESOLVED` when it is absent. A protected `PERMISSION_DENIED` alone is
  never evidence of authentication failure.
- **OM-02 — original-obligation recovery after removal.** Blueprint §§4.2 and 5.3
  require protected original-account or scoped-supervisor access and a permitted
  route for earlier monetary obligations. Their exact projection and current
  grant after total operational removal are unspecified. These cases freeze
  persistence, original attribution and no replay, but do not invent full cashier
  rights, a supervisor grant or unrestricted `operation.get`. Positive product
  recovery/reread stays `UNRESOLVED` until its narrow public authority/schema is
  supplied. Qualification storage inspection is evidence, not a product grant.

A mapping gap does not waive fixed security/persistence assertions or count as a
pass. Keep fixed branches, unresolved positive branches and unrun integrations
separate in execution records. No whole-case or original-scenario closure is
claimed while required mappings/variants remain unresolved or unrun.

## Sources and fixture contract

`cases.json` contains source paths, original scenario/gate IDs, section/line
citations, exact steps, assertions, variants and required evidence layers.
`fixtures.json` fixes synthetic identities, clock, authoritative policy revisions
10/11/12, private input and two independent original-payment failure cuts. Source
citations concern requirements and assigned public behavior only.

The original authorities are architecture §§5–10, 11–12, 16 and 18.1; company
policies §§1–2; blueprint §§2.1, 4.2, 5 and 6; the cited acceptance rows and quality
gates; assigned presentation PB-02/04/05/06/07; and the local protected-read v1.1
contract. A current valid session does not imply a permitted protected read.

Fixture behavior selectors and original proposed procedure names are not native
UI APIs, wire fields, permission identifiers or registered query names. Execution
must bind complete production public schemas, registered named/versioned queries,
actual UI surfaces and the exact original payment body/digest without changing
these expected outcomes. Missing native/public bindings remain recorded gaps;
no source-based schema guess or fixture-only service substitutes for production.

The partial synthetic external payment is 5700 minor EGP against 11400 payable:
11400 − 5700 = 5700 remaining. In the committed/lost-reply cut there is exactly
one such collection. In the undelivered-request cut there is no local collection
record, while the original 5700-minor external attestation stays protected and
must not be inferred failed/reversed. Both cuts keep drawer cash 100000 minor
and stock 10 units. Inventory valuation is 10 × 6100 = 61000 minor EGP. No real
payment/refund, production customer data or credentials are present.

## Verification layers and limits

Meaningful common UI tests must exercise the actual presentation/navigation/input
path and inspect semantics and protected rendered frames under deterministic late
reply/confirmation schedules. They support lifecycle assertions, but cannot prove
RPC, session registry, durable journals, process restart or installed native input.

L2 must inspect real production master/client persistence through fresh protected
connections and execute assigned restart branches. L3 must exercise the protected
same-device adapter and admitted encrypted P2pKit RPC; stale policy denial is tested
through actual existing direct typed requests, not just menus. L4 must connect an
installed local app to that real local master. Central verification remains held;
no fake central dependency is authorized.

Each required platform/driver and English-LTR/Arabic-RTL compact/expanded surface
needs its own evidence. Android system/predictive Back, Desktop Escape/Back and
physical iPhone/iPad swipe variants remain unverified until actually exercised.
Unrun, failed, blocked and unresolved results do not become passes from build
success, a common UI run, static checks or this design freeze.

Security/export audits, deliberate auth changes, policy activation and appropriate
deterministic rejection records can differ from the pre-action cut. Rejected or
stale work produces **zero** new sales, collections, stock/cash movements, refunds,
obligation acknowledgements, custody changes or master replacements. Preserve
original unresolved evidence, actors and committed journal/outbox identities.

## Frozen artifacts

Version: `1.0.0`. Expectations and fixtures freeze before execution. Preserve
this version if an independently derived requirements correction produces a new
version; an executor cannot adjust an outcome to fit application behavior.

| Artifact | SHA-256 of exact UTF-8 bytes |
| --- | --- |
| cases.json | `2793bbde0a4c8821ff1da58e49779a5ed398a26db5f0eef21e519e32463cc2ba` |
| fixtures.json | `cbab5b991a6fef70a71ca5fd820b97f9cdf9111cd783885d86a26c9ac28e2615` |

The freeze is a specification milestone, not test execution or local readiness.
