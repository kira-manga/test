# Application authentication attachment — design v1

Scope: the local application boundary in #49/#50. Version 1 is **FROZEN**;
all cases are **NOT RUN**. The specification supplies no implementation, harness,
runtime, device or acceptance evidence. [Freeze manifest](freeze.json) records the
unchanged 30 cases and fixtures. Retain this version when an expectation changes.

[Cases](cases.md) use [synthetic fixtures](fixtures.json). They extend original
authentication, ownership and recovery requirements without claiming that this
subset completes an original business scenario or engineering gate. The complete
local business, platform and owner campaigns remain separate.

## Requirement citations

Every case names its contract section, original fixture/scenario IDs and gates.
The following source keys resolve those citations:

| Key | Requirement source |
| --- | --- |
| A | [Application authentication attachment v1](../../contracts/local-application-authentication-attachment-v1.md): Application identity and availability; Authentication and custody; Lifetime and retirement; Explicit native credential disposition |
| X | [RPC authentication exchange v1](../../contracts/local-rpc-authentication-exchange-v1.md): Exchange; Ownership, renewal and uncertainty; Disclosure and acceptance |
| L | [Application LAN attachment](../../contracts/local-application-lan-attachment.md), numbered clauses 1–7 |
| P | [Original production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §§4.1, 5–8, 10 |
| O | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§1–2, 4 |
| S | [Original scenario register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), exact case IDs |
| Q | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–4, 7, 9–11, 14, 16; original F-* fixture IDs are from §4.1 |
| T | [Original task specification](../../requirements/original/POS_AGENT_TASKS.md), T08, T09, T10, T32 |
| MA | [Master authority clarification](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets |
| AC | [Android compatibility directive](../../requirements/OWNER-ANDROID-COMPATIBILITY.md), protected storage, evidence, API24 and lifecycle bullets |
| OD | [Local independent verification directive](../../requirements/OWNER-DIRECTIVE.md), local scope and test-design separation |
| DV | [Deferred runtime testing directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), all bullets |

## Layers and evidence limits

| Label | Scope and required evidence |
| --- | --- |
| S | Supporting L1 shared application/session/ownership schedules and mutable-buffer checks. Controlled custody, transport or journal observations remain supporting. |
| D | Required L2 genuine production branch/device encrypted credential owner, protected key/storage adapter and persistent intents. Reopen through a fresh genuine owner/read boundary; inspect committed identity/disposition without exporting secrets. |
| R | Required L3 actual Master authentication service over the production RPC boundary on the exact admitted original physical connection. An accepting fake, codec-only test or cohost substitute cannot qualify it. |
| U | L4 application workflow with R/D, including visible lock, branch/account/status, unavailable capabilities and cleanup. Installed emulator/simulator/device execution is recorded in the runtime campaign. |
| F | L5 reproducible response, revocation, storage and process-failure schedules. A controlled schedule alone does not establish genuine R/D or native closure. |
| A | Installed Android native custody/application execution on API24 and API31+ where working runtimes exist. Emulator facts and physical-device facts are separate. |
| P | Named physical-device evidence for actual hardware protection, OS upgrades, power loss and lifecycle guarantees that an emulator cannot establish. |

The shared cases require D/R non-device integration as well as supporting S checks.
Record missing genuine boundaries or failed required automation as #49/#50/#59
work, not successful testing or deferred device execution. Runtime runs remain
#63 and owner acceptance #61 under DV. No case in this design has an outcome.

Use N1/N2 for local baselines: WAN/central unavailable, healthy admitted LAN,
optional standby absent. N3/N4/N5/N7 variants are local partition, delivery,
storage/restart and activated-policy changes. N0's central reachability and all
central implementation/verification remain held. Already-provisioned synthetic
qualification data is not proof of real central registration.

Apply shared expectations to Windows, macOS, Android, iPhone and iPad Client and
Master roles, with the original Q §4.3 ordered-platform campaign supplying wider
coverage. Record the actual OS minimum, role, storage/driver and native original
for each execution; no unspecified OS minimum or hardware kind is assumed.
One-device counterparts use the genuine protected local adapter. They do not
replace the additional-Client attachment or justify a loopback workaround.

## Common oracles

Fixture aliases denote captured identities and oracle concepts, not required
field names, state enums or UI text. `INTERACTIVE` means a private employee
application session that can be used now; `AUTH_ONLY` explicitly lacks business
capabilities; `LOCKED`, `RELOGIN_REQUIRED`, `REVOCATION_PENDING` and
`UNKNOWN_CLEANUP` describe distinguishable observable conditions.

Every ordinary authentication case explicitly uses REOPEN on valid existing D1
native custody, chosen before raw target transfer. This is a case precondition,
not a product default. APP-AUTH-028–030 independently cover no choice, pristine
ENROLL, existing-only REOPEN and original native-fenced RECOVER. Choosing custody
does not waive approval, original-owner, policy, Current or transport requirements.

For every refusal, retirement, uncertainty and authentication-only action:

- New interactive publication is zero unless fresh exact Current and current
  original-owner checks both succeed after durable credential retention.
- The business cut is unchanged: cash 110,000 minor units (100,000 + 10,000),
  stock on hand 5, reserved 1, available 4 (5 − 1), original order/operation,
  actors, entitlement, outbox identity and unresolved attestation. No command is
  resubmitted, drawer transferred, order relabelled or evidence discarded.
- Passwords and bearer values do not appear in durable intents, drafts,
  diagnostics, notification content or ordinary exports. Protected credential
  ciphertext may legitimately change; inspect identity and authorized secret use
  through its owner without publishing plaintext or raw custody records.
- A failure after Master authentication may leave an issued/rotated/revoked
  Master result. Local failure or transport loss does not prove rollback. Require
  zero duplicate authentication work under the original exchange ID and preserve
  any unresolved custody/revocation disposition.

Take independent before/after reads rather than treating a return value, UI flag
or mocked call count as a business oracle. Controlled count assertions in S are
supplemental; R/D records must establish actual service and persistent behavior.

## Observable questions and blocked variants

The freeze preserves the written v1 expectations and symbolic fixture inputs.
All six gaps remain open. Required behavior or parameter clarifications need a
separately versioned, frozen amendment before their blocked variants execute;
execution cannot select an invented default or change this version's expectations.

| ID | Missing observable contract/input | Consequence before executing that variant |
| --- | --- | --- |
| AA-GAP-01 | No prescribed read surface or minimum identity fields for durable login/refresh/logout intents and uncertain credential custody. | Identify a secret-safe, genuine observation/recovery surface that distinguishes original intent, owner and unresolved successor. Missing observability cannot be replaced by an empty-history assertion. |
| AA-GAP-02 | No exact configured login throttle threshold/window, access/work lifetime or enabled multi-session policy is supplied here. | Record the explicitly activated policy before freezing parameterized throttle/expiry or multi-session variants. The illustrative 15-minute lifetime is not an acceptance default. |
| AA-GAP-03 | No exact UI control labels, private-input ownership end events or unavailable-state message grammar is specified. | Verify semantic states and owned-buffer release. Obtain a behavior clarification for timing-specific input/UI assertions; do not claim erasure of immutable runtime strings. |
| AA-GAP-04 | Unknown refresh-successor resolution and unknown exact native-close resolution have no complete owner-facing procedure here. | Preserve discoverable uncertainty and deny replacement/publication. Do not invent an automatic retry, history reset or replacement authorization. |
| AA-GAP-05 | Non-Android minimum OS versions and actual protected-store/hardware/upgrade environments are unspecified. | Record named environments and genuine observations. Android API level or emulator startup never supplies missing hardware evidence. |
| AA-GAP-06 | The behavior names approved pristine native allocation and original native-fenced pending writes without prescribing their secret-safe observation surface. | Establish genuine original-allocation/fence/current-owner evidence for ENROLL/RECOVER. Directory absence, a UI flag or a controlled test port alone cannot supply that native evidence. |

These questions concern observable behavior and evidence. They do not prescribe
an implementation. Keep execution records for each variant distinct as NOT RUN,
BLOCKED, FAIL, PASS or INVALIDATED; a document/JSON check is only specification
validation and cannot change a case's NOT RUN status.
