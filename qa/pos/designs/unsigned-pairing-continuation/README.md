# Known-unsigned pairing retirement and continuation

Frozen specification: **UPRC-v1**, 3 November 2026. The ten cases, inputs and
expected outcomes in [cases.md](cases.md) and [fixtures.json](fixtures.json) are
frozen before execution. Every case and every verification layer is **NOT RUN**.
No tested revision or runtime evidence is recorded by this specification.

This is the #49 continuation of the first-transfer workflow on the same original
Master and native target. It covers explicit retirement of a genuinely retained,
known-unsigned pairing, transfer of its exact native retirement certificate R,
explicit same-target successor response allocation and the predecessor-linked
next challenge. It preserves the original target identity and all earlier work.

## Requirement authorities

| Key | Allowed requirement source and applicable sections |
| --- | --- |
| U | [Known-unsigned continuation](../../contracts/LOCAL-UNSIGNED-PAIRING-CONTINUATION.md), Observable requirements 1–8 and Verification boundary |
| F | [First-transfer workflow](../../contracts/LOCAL-FRESH-DEVICE-PAIRING-WORKFLOW.md), Selected concrete profile, Required observable choreography 1–9, Original binding and observations, Verification limits |
| N | [Native/SDK association](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md), Two distinct identities, Complete original context, Persistence and recovery, Current authority and exact physical lifetime, Additive V2 descriptor profile |
| O | [Original admission](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md), Entry and authority, Atomic protected effects, Retry/interruption/recovery, Follow-on scope and verification |
| W | [Retained admission workflow](../../contracts/LOCAL-RETAINED-DEVICE-ADMISSION-WORKFLOW.md), Observable behavior and Verification limits |
| B | Original [domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.1, 4.1–4.2, 5 |
| Q | Original [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–11 |
| A | Original [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02, REL-04/07/10, CFG-02, UX-06/07; original [traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv), corresponding rows |
| T | Original [T08](../../requirements/original/POS_AGENT_TASKS.md#t08--device-admission-and-local-human-authentication) |
| D | [Owner local-completion directive](../../requirements/OWNER-DIRECTIVE.md), independent design, original binding, real integration and truthful results; [device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), separate implementation and deferred device testing |

Original scenario references identify the applicable scope, authority, recovery
or UI invariant. This bounded design does not roll up any complete original
business scenario to PASS.

## Fixed profile

| Quantity | Frozen requirement |
| --- | --- |
| R full document | Inclusive maximum **2,187,264 bytes**; transport sizes **2,187,263 / 2,187,264 / 2,187,265** exercise below/at/above the bound |
| Existing I/C/P full documents | Inclusive independent maxima **16,384 / 2,113,536 / 2,048 bytes**, unchanged |
| Native retention | Existing **4,194,304-byte (4 MiB)** profile; a within-bound document is not a storage-capacity guarantee |
| Response allocation count | Maximum **256 total**, consisting of one original and at most **255 successors**; no reset or truncation |
| Master preparation deadline | Each separately prepared request has its own native **300,000-ms** deadline; the previous request/deadline is immutable |
| Operation watch | **30,000 ms**; watch completion proves neither retirement nor allocation, and renews no deadline |
| Identity | Same native target key/device/revision zero, preparation, actual official SDK acquisition, installed facts and exact public I; native P-256 and SDK X25519 identities remain distinct |
| Transfer | Existing canonical typed native bytes through bounded full-data document I/O; no replacement envelope or invented signature |

The numeric allocation boundary is independently calculated as
`1 original + 255 successors = 256 total`. The 256th successor would require
`257 total` and must not be created. Native retention and other eligibility
checks remain independent of that count.

## Cases and observation rules

| Case | Frozen behavior |
| --- | --- |
| UPRC-01 | Complete original review, explicit Master retirement and acknowledged intent ordering |
| UPRC-02 | Known-unsigned, original-source, custody, submitted-admission and current-authority refusals |
| UPRC-03 | Retirement retention failures, lost replies and exact original-only recovery |
| UPRC-04 | Exact bounded R export/import, DATA-only review and failed document transfer |
| UPRC-05 | Explicit same-target successor allocation with complete native predecessor validation |
| UPRC-06 | Allocation loss/restart recovery and preservation of the original SDK/native identity |
| UPRC-07 | Separate Master preparation, exact predecessor link and independent deadlines |
| UPRC-08 | Successor possession/proof and exact-original handoff without implicit admission |
| UPRC-09 | Native count/retention refusal and preservation of every predecessor |
| UPRC-10 | Concurrent clicks, Back, lock, account/owner changes and process restoration |

An effectful invocation counts as an **attempt** even if it throws, is cancelled
or loses its reply. A completed effect requires the actual retained native
original outcome. Keep attempted calls, completed native effects, document
transfer results and application labels separate in observations.

Fixture identifiers are fixed synthetic logical correlations. They are not
production fields, authenticated identities, real signatures, native wire
artifacts or a requirement to persist an additional UUID/envelope. Byte-size
specimens exercise document transport only. Real native integration must obtain
actual canonical retained originals for the same synthetic logical contexts.

Every case checks preservation of original source bindings and old bytes. Every
rejected operation checks zero new native effect, zero replacement and zero
unintended protected/business effect. Small retained intent metadata and a
failed attempted invocation are permitted only where the case explicitly says
so; they must preserve the same original and its uncertainty.

## Execution layers and remaining qualification

| Layer | What it may establish | Frozen status |
| --- | --- | --- |
| Controlled common workflow | Mapped review/binding, acknowledged intent before calls, explicit action separation, attempt suppression, exact document transport, refusal/unknown presentation and existing-only recovery routing | NOT RUN |
| Genuine non-device integration, #59 | Actual original native root/signature/lineage verification, official SDK correspondence and custody, real durable retention and production storage/communication, current Master authority, final settlement and fresh-process recovery | NOT RUN |
| Installed platform/device variants, #63 | Windows/macOS/Android/iPhone/iPad document adapters, native/SDK reconstruction, lifecycle and durable storage on each qualified platform profile | NOT RUN |
| Owner acceptance, #61 | Actual owner hands-on execution using the unchanged cases and original local requirements | NOT RUN |

Controlled common-layer outcomes cannot qualify native signatures, native
capacity, actual SDK identity, protected custody, real persistence or a complete
platform workflow. Missing native sources/adapters remain unavailable. They do
not become successful substitutes.

Use synthetic local data only. Run applicable healthy local N0 control and N1/N2
WAN/central-unavailable profiles, plus N4 duplicated/reordered/truncated transfer,
lost replies and concurrency, and N5 storage/process/lifecycle faults. N0 is an
original profile reference; this work does not contact or simulate a central
service. Central implementation and verification remain held.

Android API24 and API31+ are distinct required runtime profiles where compatible
official native/SDK/document adapters exist; their availability is not qualified
here. Windows/macOS and iPhone/iPad minimum OS/architecture/device prerequisites
must be recorded from the actual compatible adapters before their runs. Each
required Master and target role needs its own actual result; simulator evidence
does not qualify physical iPhone/iPad behavior.

No owner choice remains open for the R byte limit or allocation count. Native
final-boundary/reboot/counter policies are preserved rather than redesigned;
authority unavailable at any boundary stays unavailable. Native/platform adapter
availability, exact installed prerequisites and execution evidence remain
verification gaps. NOT RUN, BLOCKED and FAIL remain distinct from PASS.

## Freeze and result policy

Executors may wire these frozen observations to actual production paths. They
must retain UPRC-v1 and may not weaken its expectations to fit an observed
implementation. A requirement correction needs a separately versioned,
requirement-derived rationale and preserves this version and its prior outcomes.

For each run record the case/version, layer, source revision, synthetic data,
Master/target platform and minimum OS, compatible adapters, network/fault
schedule, actual result, evidence and verification gap. A passing common test
does not pass the native/platform case. Pending installed-device testing follows
the owner directive's separate issue policy; missing integration, known defects
and failed required non-device checks remain implementation gaps.
