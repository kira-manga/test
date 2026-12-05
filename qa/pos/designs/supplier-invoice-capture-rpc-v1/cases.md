# Supplier-invoice capture RPC cases — version 1

All cases and variants: **NOT RUN**. Fixture and oracle terms are defined in README.md.
Expected results below are requirements, never observed outcomes.

## ICR-01 — Explicit profile and truthful availability

Sources: SCOPE-1/4/7; AA Application identity and availability; SW Scope and availability; SC REL-03; Q-SEC-01/02.
Layer: production L3/L4; all platform compositions.
Input/actions: Admit/authenticate A on original Client O0 and physical P0; select the capture profile. Separately withhold the profile, authentication publication, native custody, original attachment or genuine business integration while transport remains READY.
Expected: Only the fully available explicitly selected profile permits its bounded actions. Authentication-only state may show its authorized account/branch/current/logout view; capture/read/recovery capabilities are unavailable in the other variants. No accepting stand-in, fabricated healthy Master or complete empty invoice page. N0.

## ICR-02 — Earlier and capture-only invoice page/detail

Sources: SCOPE-2; PUR §§3/5/8; DC §§6/10; READ; SC PUR-02/07, CFG-06.
Layer: production L2/L3/L4.
Input/actions: With A's current invoice-read and cost-view grants, read all three F0 invoices through a bounded registered page and then each direct ID.
Expected: Exact invoice set {I-legacy, I-capture-1, I-capture-2}; supplier, literal references, quantities, snapshots and authorized amounts equal F0. I-legacy remains its earlier matched/approved fact; the other two remain unmatched/unapproved captures with no payable. Current SKU-A carton size 12 never rewrites I-legacy's size 10. Page/detail ownership and revision are scoped to branch A. N0.

## ICR-03 — Existing PO and actual supplier/SKU reference selection

Sources: SCOPE-2/3; PUR §§3/8; POL §6; DC §§2.2/6; READ; SC CFG-06, PUR-06/10.
Layer: production L2/L3/L4.
Input/actions: Read PO-A context and necessary supplier A/SKU-A/SKU-B references; select them for C1. Try arbitrary configuration/table/SQL/projection, scan, export, foreign supplier/SKU and other-branch allocation lookups.
Expected: Authorized reference results identify the actual company goods; PO-A is its exact original 20-each/EGP200.00 context, not the invoice claim. Extra read paths and foreign private records are refused without partial data. Reads do not create suppliers/SKUs, amend PO-A or post anything. N0.

## ICR-04 — Read, cost, capture and recovery grants are separate

Sources: SCOPE-2/5; MA; POL §§1/2; ARCH §7; READ; SW Identity and current authority; SC CFG-03/05/06.
Layer: production L2/L3/L4.
Input/actions: Independently remove each current grant from A: invoice/PO read, cost-view, capture, original-recovery. Keep other grants and stale Client policy snapshot unchanged. Exercise page, direct ID, capture and original lookup.
Expected: Missing read authority denies the protected read. Missing cost authority discloses zero line/header cost, tax, total, margin or payable fields; only a registered permitted redacted projection may remain. Read/cost grants never permit capture; capture never grants recovery or cost disclosure. Missing recovery grant denies private original release/controls. Client presentation clears known-unauthorized sensitive data. N0 for newly denied actions; committed originals remain durable.

## ICR-05 — Bounded pages, coherent revision and outer encoding

Sources: SCOPE-2; READ; DC §6; SW Compatibility and verification; Q-DB-07, Q-SEC-07; D1.
Layer: supporting codec plus required production L2/L3.
Input/actions: Request pages of two and one over the three F0 invoice records through the advertised registered query. Repeat unchanged pages; change branch revision 77 to 78 between continuations. Test declared row/line/string/byte limits at limit−1, limit and limit+1, including full outer encoding; also malformed ID not-a-uuid, version 999, unregistered query and unsupported cursor.
Expected: At an unchanged cut, union is exactly the three records with no duplicates/omissions, stable supported order, explicit continuation/completion and revision 77. Revision change is explicit, never silently one immutable report. Limits are finite and enforced before unsafe work; oversize/unsupported/corrupt input is refused or bounded truthful unavailability, never truncation or complete empty success. N0. Numeric capture-profile limits await D1; supplier-only limits are not an oracle.

## ICR-06 — Read failure, cancellation, revocation and stale display

Sources: READ; MA; ARCH §16; SC CFG-05/06, REL-03/10; Q-DB-06, Q-SEC-06/08.
Layer: production L2/L3/L4/L5.
Input/actions: Stop a page/detail read after it has provisional private data but before qualified output. Independently cancel, fail storage, retire response ownership, or activate read/cost revocation. Disconnect Client or retire the authoritative service while retaining an older cached view.
Expected: No provisional/partial private data is disclosed. A lost read may be repeated only with fresh current authorization and causes N0. Cached/offline data, if permitted at all, is explicitly stale/scoped and loses revoked sensitive fields; no healthy current Master or complete empty result is invented.

## ICR-07 — Exact actual claim, with optional internal PO association

Sources: SCOPE-3/4/6; PUR §§1/3/4/5; SC PUR-02/07; DC §5; Q-DB-03.
Layer: production L2/L3/L4.
Input/actions: Separately stage/capture C0 without internal association and C1 with current PO-A/allocation A, on A/O0/P0. No receipt, inspection, physical payment or approval evidence is supplied. PO-A ordered 2 older 10-each cartons; the claim bills 3 current 12-each cartons plus SKU-B absent from PO-A.
Expected: One COMMITTED R-original preserves the exact active claim: supplier A, both actual SKUs, 36 each and 2.500000 kg, 12-each conversion, amounts 37500/10030 minor and total 47530. Literal supplier references retain spaces/Arabic/leading zeros and remain distinct from C1's optional internal IDs. State remains unmatched/unapproved. PO-A stays 20 each/20000 minor, NotReceived/Unbilled/Unsettled, with zero consumption; no substituted PO data, arrival, allocation, approval or financial effect is invented. N1.

## ICR-08 — Current reference authority and branch association

Sources: SCOPE-2/3/5; MA; DC §§2.2/5.2/5.4; PUR §2; POL §6; SC OWN-01, CFG-05, PUR-10; Q-SEC-01/06.
Layer: supporting input validation plus required production L2/L3.
Input/actions: Replace one C1 reference per reset with a missing/foreign/unqualified supplier or SKU, wrong supplier/company PO, or other-branch allocation. Separately withdraw SKU-A's current purchasing/source qualification after selection but before commit, retaining the cached picker/PO.
Expected: Refuse wrong/currently unqualified/cross-scope references with N0 and no private foreign detail, fallback SKU or reference/configuration mutation. Caller IDs, cached picker and PO snapshot never grant current source authority. A literal external PO reference cannot bypass internal validation. Commit-first preserves the previously valid exact captured claim after later catalog changes; it is not rewritten.

## ICR-09 — Excluded actions stay outside the capture profile

Sources: SCOPE-1/4; PUR §§1/9; DC §6; AA Application identity and availability; SC CFG-03, PUR-01/08/11/12.
Layer: production L3/L4.
Input/actions: Through the capture attachment, directly invoke PO approval/amendment, supplier/configuration mutation, legacy invoice record/match, settlement/credit, receiving/release/stock, report export and physical procedures. Repeat with broader grants in the employee's Master account.
Expected: Every excluded action remains unavailable/refused on this profile. Neither a shared procedure family nor an administrative grant enables it. N0; no receipt, money, payable, credit, PO progress, stock, new reference or approval is produced.

## ICR-10 — Genuine durable original staging precedes dispatch

Sources: SCOPE-6; SW Data and persistence; AA Authentication and custody / Explicit native credential disposition; DC §2.1; SC REL-03/10; Q-DB-06.
Layer: production L2/L3/L4 with actual native custody.
Input/actions: Hold the Client's C0 staging commit, then fail it or provide wrong actor/device/branch, missing/corrupt/uncertain custody. In a valid reset complete staging before opening the dispatch barrier.
Expected: No state-changing dispatch before durable O0/A/device/branch staging succeeds. Failed/unknown custody neither initializes empty history nor borrows a cohost owner/credential file/in-memory journal. Valid staging contains the immutable operation ID and C0 facts, without password/bearer. Staging alone causes N0 and survives reopen with exact ownership.

## ICR-11 — Atomic capture commit and storage-failure boundaries

Sources: SCOPE-4/6; DC §§5.2/5.3; PUR §9; SC REL-04/10, PUR-16; Q-DB-03/04/06.
Layer: production L2/L3/L5.
Input/actions: Fail before each meaningful capture/result/audit/journal/outbox write and before durable commit, then observe through a fresh connection after owned work settles. Separately commit C0 durably and terminate/fail reply before Client receives it.
Expected: Precommit abort has N0, no partial capture and no false success; uncertainty remains until qualified lookup. Commit-first has N1 with the complete original result/actor and obligations recoverable from fresh persistence, even without the reply. No middle state with a capture but missing original result or obligation. Neither schedule creates any forbidden capture-alone effect.

## ICR-12 — Business duplicate of the same saved original

Sources: SCOPE-6; DC §§2.1/5.1/5.2; SW Data and persistence; SC REL-04, PUR-04/16; Q-RES-02.
Layer: production L2/L3/L5.
Input/actions: Retain committed C0; deliver the same business operation concurrently and after Master restart, using independent transport request identities but the same semantic claim and original actor.
Expected: Exactly R-original's stored original result and immutable claim; one logical N1 commit total, never a second capture/audit obligation or stock/financial effect. Changed transport request identity does not defeat durable business deduplication. Public transport never-reinvoke policy is preserved; a supporting replay fixture does not authorize automatic Client retries.

## ICR-13 — Same operation ID with altered semantic content or owner

Sources: SCOPE-5/6; DC §§2.1/5.1/5.4; SC OWN-02, REL-04; Q-RES-02, Q-SEC-09.
Layer: production L2/L3.
Input/actions: After C0 commits, reuse its operation ID with one changed actual SKU, quantity, price, conversion, literal supplier reference or internal association; separately change originating actor or trusted branch.
Expected: Conflict/ownership refusal, no original private disclosure to the wrong owner and no second business effect. The original content/result/digest/actor remain unchanged. Neither a new session label nor request-body actor/branch rewrites the operation. A retry must not be silently converted into a new operation.

## ICR-14 — Lost delivery, decoding failure and cancellation stay unknown

Sources: SCOPE-6; SW Data and persistence; DC §5.3; PHYS; SC REL-03/04, PUR-16; Q-RES-02/04.
Layer: production L3/L4/L5.
Input/actions: Stage/dispatch C0; lose its reply, reject its response decoding, cancel the caller or disconnect Client storage/transport before conclusive durable result retention. Include commit-first and still-running Master schedules.
Expected: Exact C0 original remains discoverable as unresolved/OUTCOME_UNKNOWN; no authoritative absence/rejection, automatic resend, new operation ID or repeated financial action is inferred. Host-owned work may resolve independently. Subsequent qualified lookup of the same original distinguishes COMMITTED/REJECTED/IN_PROGRESS; the actual resolved business state is N0 or one N1, never a partial/double effect.

## ICR-15 — Qualified lookup and non-terminal absence

Sources: SCOPE-5/6; DC §§5.2/5.3; SW Data and persistence; READ; SC REL-03/04; Q-RES-02/04.
Layer: production L2/L3/L4/L5.
Input/actions: Use recoveryStateFixtures for saved committed C0, durable rejected J0, known in-progress K0 and staged-but-never-dispatched A0 after all owned work settles. Race lookup while an earlier handler can still commit; supply caller bytes claiming “not recorded.”
Expected: Qualified responses exactly reflect authorized durable originals and their statuses. A known unresolved handler is not permanently cached as terminal absence. Only genuine current Master lookup may establish current NOT_RECORDED; caller DTOs, transport loss or a missing local file cannot. Read/query identity never becomes execute identity. No lookup triggers capture or automatic initial/continuation dispatch; unresolved originals remain retained.

## ICR-16 — Result retention before presentation and ACK

Sources: SCOPE-6; SW Data and persistence / Compatibility and verification; DC §5.3; SC REL-10; Q-DB-06.
Layer: production L2/L3/L4 with native intent/result owner.
Input/actions: Receive qualified C0 R-original, hold Client durable result retention, then fail/lose/retire it before retention completes. Inject an unqualified decoded DTO with correct-looking IDs. In a valid reset retain the result before releasing presentation and ACK barriers.
Expected: No authoritative result presentation or ACK before exact qualified original ownership and durable retention. Failure leaves the same original unresolved/discoverable for lookup, never substituted by fake absence. Plain DTO shape is not authority. Success presents exact retained claim/result once and preserves its recovery state until eligible ACK. Master N1 is unaffected by local failure.

## ICR-17 — ACK and cancellation controls own only the exact original

Sources: SCOPE-5/6; SW Identity and current authority / Data and persistence; MA; PHYS; SC CFG-07, OWN-02.
Layer: production L2/L3/L4/L5.
Input/actions: With C0 result durably retained/displayed and separate U0 durably staged but unresolved, ACK C0's exact eligible original. Repeat ACK; ACK before display, U0, another actor/session/device/profile, or after control/recovery permission revocation. Cancel after Master commit.
Expected: Eligible ACK clears only that Client's displayed C0 recovery item; U0 stays unresolved and the Master original/all N1 business facts remain unchanged. Invalid controls neither disclose nor clear another/uncertain item. Repeated eligible ACK cannot repeat effects. Cancellation/ACK never roll back capture, manufacture no-delivery evidence, approve invoice, resolve payment or discard uncertain work.

## ICR-18 — Revocation races with capture commit

Sources: SCOPE-5; MA; ARCH §7; SW Identity and current authority; SC CFG-05, REL-10; Q-SEC-06, Q-RES-01.
Layer: production L2/L3/L5.
Input/actions: Hold C0 after preliminary authorization and before authoritative commit. Serialize activated capture-policy denial, employee disablement, session expiry/revocation or device withdrawal before commit. Separately commit C0 before the denial while holding private output.
Expected: Denial-first refuses capture with N0 despite stale Client grants and missed notifications. Commit-first preserves one exact N1 original and historical actor, while current disclosure/control checks prevent unauthorized output. Later revocation neither undoes the record nor grants permission to repeat or reassign it.

## ICR-19 — Current result-release authority and grants-only change

Sources: SCOPE-2/5/6; MA; READ; SW Identity and current authority; AX Disclosure and acceptance; SC CFG-05/06/07.
Layer: production L2/L3/L4/L5.
Input/actions: After durable C0 commit but before Read/Lookup/private result output commitment, remove cost/read/recovery permission while preserving A's exact current identity; drop its Client notification. Also retire response ownership or native currentness before release.
Expected: Fresh identity/status availability does not release the unauthorized invoice/PO/result fields or controls. A received prior grant or stored result is not current Master authority. Private output is fenced through its commit boundary; original N1 remains durable. If authorized output committed first, later revocation is not a remote receipt and cannot undo already committed business facts.

## ICR-20 — Exact actor/session/device/profile/original/physical lifetime

Sources: SCOPE-1/5; IDENT; PHYS; AA Application identity and availability; ARCH §§5/8; SC OWN-01/02; Q-SEC-01/04.
Layer: supporting identity fixtures plus required genuine native/RPC L3/L4.
Input/actions: Substitute one original coordinate at a time: employee B, successor session, device B/cohost, branch B, other profile, other retained Client/Master or physical successor P1 using the same key and repeated generation. Remove/conflict actual callback peer evidence, qualified native currentness or finite positive SDK lifetime; use matching discovery/body IDs alone. Exercise execute/read/lookup/control/release.
Expected: Refuse the mismatched/missing original without rebinding or private data. Same-key/generation successor is not P0; descriptor-only or unscoped handler cannot adopt it. Caller fields and device-only exchange authority never become employee/capture permission. Pending C0 and committed R-original stay attributed to A/O0/device A/branch A.

## ICR-21 — Retirement and incomplete native close preserve work

Sources: SCOPE-5/6; PHYS; IDENT; AA Lifetime and retirement; SC REL-03/04; Q-RES-04.
Layer: supporting lifetime checks plus required native/RPC L3/L4.
Input/actions: Retire O0/P0 during unresolved or committed C0; fail/hold exact physical close; cancel a cleanup waiter; repeat retirement while a same-key P1 exists.
Expected: Original local interactive identity becomes irreversibly unavailable immediately. Owned credentials are released under their cleanup rules; revocation/close targets P0 exactly, never P1. Failed/incomplete teardown stays incomplete, never healthy or confirmed closed; cancellation cannot cancel owned cleanup. No new interactive use, successor adoption, rollback, lost original or automatic re-execution.

## ICR-22 — Client restart preserves staged, uncertain and retained originals

Sources: SCOPE-6/7; SW Data and persistence; AA Authentication and custody / Explicit native credential disposition; ARCH §8; SC OWN-02, REL-03/08/10; Q-RES-09/10; D3.
Layer: production native L2/L4/L5.
Input/actions: Restart separately after durable staging before dispatch, uncertain dispatch, durable result before display and display before ACK. Reopen exact original native storage; try wrong owner, corrupt state, omitted disposition or ENROLL over existing/uncertain state. Explicitly reauthenticate only through a qualified current route.
Expected: Original ID/claim/actor/device/branch and unresolved/result state survive. No automatic login, capture dispatch/resend or replacement empty history; wrong custody refuses. New interactive identity cannot adopt the old immutable binding. Current qualified original lookup must recover exact R-original before permitted presentation/ACK; no cross-lifetime permission is inferred from restart. D3 must be resolved for that final integration leg.

## ICR-23 — Master restart and original committed/rejected recovery

Sources: SCOPE-5/6; DC §§5.2/5.3; ARCH §§11/19; SC REL-04/08, PUR-16; Q-DB-04, Q-RES-02/09.
Layer: production L2/L3/L5.
Input/actions: Restart the real Master after C0 commit before response; separately retain an original deterministic rejected operation. Open fresh storage and use a currently qualified exact original-recovery route, without an SDK/actor/profile shortcut.
Expected: Saved COMMITTED result contains exact C0 and one N1; saved rejection has no effects and remains the same original refusal. Durable audit/journal/outbox obligations survive; no stock/financial re-execution or disputed-invoice approval. Unknown physical/session continuity is not silently qualified; absence of a qualified recovery route remains unavailable as D3.

## ICR-24 — Shared production user workflow and native custody

Sources: SCOPE-1–7; OD; DV; AA Verification; SW Compatibility and verification; SC PUR-02/07, REL-03/04; Q §§2/3/14, Q-SEC-02.
Layer: required production L2/L3/L4; separate installed-device campaign.
Input/actions: On each supported composition, explicitly choose correct native custody disposition and original Client, authenticate/Current, browse both invoice formats and PO context, select actual supplier/SKUs, stage/capture C1, lose delivery, explicitly look up the saved original, durably retain/display and ACK it. Use WAN-offline provisioned local operation.
Expected: The same exact ICR-02/07/10/14/16/17 business and authority facts through genuine application/official RPC/Master persistence/native custody, with one N1. No simulated custody, cohost owner, protocol-only DTO or isolated reducer counts as this integration. Missing production composition or D3 recovery is unavailable. Platform/device variants remain NOT RUN until their actual evidence exists; no central service is invoked.

## ICR-25 — Supported bearer ownership, callback claim and completed cleanup

Sources: BRC; BRO Bearer ownership / Exact callback ownership; Q-SEC-07/08.
Layer: supporting typed Read/Execute/Lookup owners only; observable barriers.
Input/actions: Capture the 52-byte fixture (byte i = i, 0–51) in two independent requests, modify caller byte 0 to 255, and hold a claimed owner's accepted synchronous borrow. Retire it; try a second claim/borrow and cancel a cleanup waiter, then release the borrow. Separately reject lengths 51/53 and have a successful claimant refuse/throw/be cancelled.
Expected: Both owners copied all original 52 bytes, without padding/truncation or mutable caller retention. Terminal invalidation denies new use; accepted borrow remains intact until return and is wiped before it finishes. Completed cleanup means all owned/borrowed bytes are zero; caller/other request stay unaffected. isDestroyed is not isCleanupComplete; waiter cancellation cannot cancel owned cleanup. Losing claimant never destroys the winning request, and every successful claimant completes its own cleanup before drain. Synthetic bytes do not authenticate or qualify production.

## ICR-26 — Retention capacity, age boundary and exact shutdown census

Sources: BRO Retained decoder and shutdown / Exact callback ownership; BRC; Q-SEC-07.
Layer: supporting decoder/shutdown tests only; observable barriers.
Input/actions: Retain 256 valid decoded inputs across Read/Execute/Lookup (86/85/85) and refuse input 257. Hold one terminal-but-borrowed input. Reap unclaimed inputs at 29.999 and 30.000 seconds; keep one claimed input older than 30 seconds. Race final input admission with retirement/shutdown; hold and then complete every exact owner's cleanup.
Expected: Total capacity is 256, not 256 per procedure; incomplete terminal/claimed/borrowed requests retain slots. 29.999 seconds never permits age reaping; at least 30.000 permits retirement only of unclaimed requests, not early retention release. Completed cleanup releases its exact slot. Shutdown denies new retained inputs, accounts for any racing admitted input and waits for the complete exact census; incomplete/failed cleanup never reports successfully drained or force-clears an active borrow.

## ICR-27 — Compatible historical/result readers and corrupt storage

Sources: SCOPE-2/6; DC §10; SW Compatibility and verification; SC REL-08/09/10, PUR-16; Q-DB-01/02/08/10, Q-RES-13; D5.
Layer: supporting golden/codec plus required production L2/L3/native reopen.
Input/actions: Preserve F0 earlier/capture formats and a saved C0 original across the supported versioned upgrade/reopen path. Separately use unsupported schema/protocol/result version, truncated/corrupt result, wrong branch/key/owner storage and unsupported downgrade.
Expected: Compatible readers return the exact original fields, IDs, amounts, conversion and actor without rewriting history or changing retry meaning; both invoice kinds remain correctly classified. Unsupported/corrupt/wrong-owner state is explicit truthful unavailability without private partial output, destructive reset, auto-enrollment, synthetic empty success or discarded pending history. N0, or unchanged previously committed N1. Only identified supported versions may execute this compatibility leg.
