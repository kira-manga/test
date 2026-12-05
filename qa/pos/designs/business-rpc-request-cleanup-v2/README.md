# Business RPC request cleanup — frozen behavior specification

Version **2.0**, 4 November 2026. The 15 templates in [cases.md](cases.md)
expand to **99 supporting cases** in [results.csv](results.csv). Every case is
**NOT RUN**. No application, RPC, native-storage or installed-device execution
is represented by this freeze.

The scope is ownership and completed cleanup for the existing Read, Execute and
Lookup request types. Existing `pos.business.*` procedures remain version 1;
fields, limits, original identities and `NeverReinvoke` remain unchanged. The
fixture labels are supporting-test notation, not new wire fields or commands.

Version 2.0 corrects only the synthetic carrier length under the public
[carrier supplement](../../contracts/local-business-rpc-request-carrier.md).
Every caller, retained copy and borrowed-copy assertion covers all **52 bytes**.
[Version 1.0](../business-rpc-request-cleanup/README.md) remains unchanged and
NOT RUN; its 32-byte fixtures cannot bind the supported typed carrier. See
[CORRECTION.md](CORRECTION.md) for the independently derived rationale. The
same 99 case IDs are qualified by this separate freeze version.

## Sources and citations

| Citation | Requirement source and section |
| --- | --- |
| C-52 | [Carrier supplement](../../contracts/local-business-rpc-request-carrier.md), exact supported length and full copy/wipe assertions |
| C-B | [Cleanup contract](../../contracts/local-business-rpc-request-cleanup.md), “Bearer ownership”, both paragraphs |
| C-C | Same contract, “Exact callback ownership” |
| C-D | Same contract, “Retained decoder and shutdown”, both paragraphs |
| C-V | Same contract, “Verification boundaries” |
| O-I | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), “Test-design separation (mandatory)” |
| O-R | [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), completion/deferred-runtime bullets |
| Q-3 | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §3, harness contracts and observable barriers |
| Q-S | Same quality plan, §9, Q-SEC-03/06/07/08/09 |
| Q-R | Same quality plan, §10, Q-RES-02/04/09/10/11 |
| T-R | [Original task requirements](../../requirements/original/POS_AGENT_TASKS.md), T09 and T32 |
| B-R | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), REL-03/04/07/08/09/10, CFG-05/06, UX-06/07 |

Input hashes and frozen artifact hashes are recorded in
[source-manifest.json](source-manifest.json). A later correction must preserve
this version and state its independently derived requirement rationale. Wiring
the harness does not authorize changing inputs, barriers or expected results.

## Execution prerequisites and evidence limits

Bind the existing three typed request constructors/serializers and public
ownership/lifecycle operations using the independently specified full 52-byte
fixtures. Unsupported lengths are rejected; no padding, truncation, slicing,
reinterpretation or production bypass is authorized. These synthetic bytes do
not establish authenticated credentials. Preserve every frozen fixture relation.
Record the exact binding and tested revision before execution. Exact existing
wire compatibility remains separate regression coverage; this specification
does not invent unavailable wire fields.

Provide observable borrow-return, claim-result, waiter-cancellation, decoder
retirement and drain-result events. Retained identity/count observations must be
read-only. A decoder admission/capacity observation and exact request references
may also demonstrate retention. An unavailable observation or failure-injection
binding is an execution gap, never a reason to weaken an assertion.

Supporting cases use controlled synthetic credentials, callback decisions and
fault schedules at the public ownership/custody boundary. They belong to L1
contract behavior with L5 race/fault variants. They do not establish real L2
durability, L3 admission/security or L4/L6 installed-platform behavior.

Run applicable supporting bindings on the shared JVM and Kotlin/Native targets.
Record actual OS/CPU, approved minimum OS, prerequisites, revision and evidence
for each run. Windows, macOS, Android, iPhone and iPad remain required platform
roles. The final minimum-OS matrix is not supplied by this cleanup contract;
original quality-plan §14 and technology-guide §4 require it to be established,
not guessed. Unexecuted target variants remain NOT RUN. Runtime-tool failures
retain their actual outcome under O-R.

Use a controlled monotonic clock and explicit events, never elapsed sleeps as
race evidence. Decoder capacity is exactly **256** retained requests across the
three types. Ordinary expiry is eligible at **30,000 ms**, not 29,999 ms.
Completed-input reuse is checked through an explicit maintenance/admission
recheck; no background-pruning deadline is assumed.

## Required qualification groups outside the supporting-case count

| Group | Genuine boundary and unchanged required outcome | Mapping | Result |
| --- | --- | --- | --- |
| BRC-G01 | Real admitted RPC for Read/Execute/Lookup; current Master employee/session/device/activated-policy checks and protected disclosure/commit fences; refusal exposes no private data or business mutation | #49/#50/#59; Q-S, T-R; CFG-05/06, REL-03 | NOT RUN |
| BRC-G02 | Real protected same-device/native authority and exact SDK scope revocation/confirmed release; no availability or authority success before the actual native boundary permits it | #49/#50/#59; Q-S, T-R; REL-07, UX-07 | NOT RUN |
| BRC-G03 | Genuine persistence and restart: cleanup/cancellation is not rollback or write retry permission; committed original result, actor, effects, audit and outbox survive a lost reply/restart and recovery without duplicate effects | #49/#50/#59; Q-R; REL-04/08/09/10, UX-06 | NOT RUN |
| BRC-G04 | Installed Windows/macOS/Android/iPhone/iPad runtime, local network and lifecycle variants, including actual permission loss/stop/reopen behavior | #63; O-R; original quality-plan §14 | NOT RUN |
| BRC-G05 | Actual owner hands-on acceptance of the integrated local workflows | #61; O-I, O-R | NOT RUN |

Supporting passes cannot mark any original business scenario or qualification
group PASS. Central implementation and verification remain held. No real
credentials, central services, financial transactions or peripheral operations
are required for the supporting freeze.
