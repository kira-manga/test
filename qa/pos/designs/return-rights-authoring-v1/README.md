# Native local return-rights authoring — acceptance design v1

This design checks the connection between the original company-publication ceremony and a separately staged employee activation. Company signing, employee staging and Master activation remain separate authorities. Every result is documentary; none establishes return eligibility or refund authority.

| Field | Value |
| --- | --- |
| Version | `return-rights-authoring-v1` |
| Freeze | Pending |
| Cases | RA-A01–RA-A18 |
| Execution outcomes | All `NOT_RUN` |
| Tested revision / environment | Not recorded; no application execution |

[Cases](cases.md) contain the actions and expected observable results. [Fixtures](fixtures.json) contain new synthetic definitions, canonical byte/digest expectations, stable branch-operation IDs and precise boundary constructions. The public contracts supplied no fixed signed fixture. `N0/N1/N2` identify authentic original native records; `S0/S1/S2` are their exact completed envelopes, obtained through protected native access. Their original root, key, action and signature must be genuinely joined. A fabricated signature, accepting verifier or caller-appointed trust root cannot satisfy a case.

Fixture category/reason mappings are preprovisioned protected synthetic configuration. They do not classify actual sale items, introduce a default category or make the listed periods universal. Head credentials are generated only for isolated execution and never retained in these files or evidence.

## Sources and coverage

Source aliases in the cases mean these exact sections:

- **A:** [Authoring contract](../../contracts/LOCAL-RETURN-RIGHTS-AUTHORING.md), Authoring and review; Staging the completed output; Shared UI and lifetime; Required verification.
- **P:** [Publication contract](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md), Published definition; Version-one public wire boundary; Authority, activation and retained sources.
- **T:** [Activation contract](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md), Public commands and reads; Atomic persistence and recovery; Version-one result fields.
- **C:** [Client recovery contract](../../contracts/LOCAL-RETURN-RIGHTS-CLIENT-RECOVERY.md), Compatible command and client action; Conservative continuation hint; Minimal original-result rendering.
- **O:** [Original company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1, 5 and 8.
- **OS:** [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§8.1 and 8.3.
- **B:** [Original blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2 and 5.2–5.3.
- **Q:** [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–5, 7, 9–12 and 14, with individual gate IDs specified per case.
- **S:** [Original scenario register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), the listed RET, CFG, OWN and REL IDs.
- **D:** [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory independent verification.

The workflow follows the public contracts' #23/#35/#40/#53 connections. Cases map to RET-01/02/09/10/11/12/13, CFG-05/06, OWN-01/02, REL-01/03/04/07/09/10 and applicable engineering gates. This is a focused supplemental design; it does not establish complete coverage or completion of all 141 original scenarios.

## Common execution rules

Start each variant from an independently reset synthetic fixture. Preserve the defined case inputs and expected results before execution. `D0`, `D1` and `D2` have company revisions `0`, `1` and `2`; after their separate successful activations the active local revisions are `1`, `2` and `3`. Every immutable publication stays at storage generation `1`. `J0` retains expected CAS `0` even after a pointer advances to `2`. The D0 domain-prefixed content is exactly 2,318 UTF-8 bytes and has SHA-256 `e0d79ea28bf4a00ff1fe30d0a774c26a85350ae35e784a8836e0cc5f178c5976`.

The `businessCut` in fixtures is an independent baseline. Prepare, approval, recovery, staging and activation all have zero deltas to its stock, sales, money, return entitlement, refund obligation, unresolved claim count, customer balance and original promised-sale policy. Rejections also preserve the previous activation and existing native/journal records, except an explicitly required original durable refusal/receipt. An uncertain outcome never authorizes a new native action, signature, branch operation or refreshed CAS.

Layer labels follow Q §3: **L1** contract/controlled-boundary checks, **L2** real durable local storage, **L3** real native trust and protected same-device/admitted RPC, **L4** installed shared application, **L5** scheduled faults/races, and **L6** named physical devices/OS lifecycle. A controlled callback or port trace proves only its own boundary. It cannot qualify native authentication/signing, Room/SQLite transactions, actual admission, RPC, restart/restore or installed UI.

Apply N1/N2 with WAN/central unavailable and LAN healthy; N3 client-Master partition; N4 duplicate/lost/reordered responses and ACKs; N5 I/O/process/lifecycle failure; and N7 current configuration/revocation changes where specified. Execute applicable production SQLite drivers and protected same-device access, plus real admitted cross-device RPC. Application/native company administration needs Windows, macOS, Android, physical iPhone and physical iPad variants under CMP-ADMIN/ALL-CLIENT; integrated Master qualification needs the applicable ALL-MASTER roles. Simulator or desktop evidence cannot count as physical iPhone/iPad acceptance.

## Verification gaps and unresolved inputs

All execution remains `NOT_RUN`. Genuine native fixture provisioning must supply the original owner, root, key, action and output bindings. A supported durable journal, actual native signing/trust, real Master/SQLite/admission, full local restart/restore and installed-device evidence remain separate required gates. No owner policy/category determination is added here.

The authoring contract does not prescribe exact UI error code strings for every unavailable or uncertain preparation/staging outcome. These cases therefore require the specified observable uncertainty, denied disclosure and absence of new effects; they do not invent error codes. Current negative/unknown native signature trust remains the documented non-durable `SOURCE_UNAVAILABLE` hold; genuine negative-trust producer completion is not assumed. Narrow original-receipt recovery requires the existing independently authorized recovery policy, including explicit denial; this design grants no replacement policy.

A coherent protected counter-exhaustion fixture is required for the real-storage variant of RA-A10. The controlled-boundary overflow oracle is fixed; if a supported coherent fixture is unavailable, the real-storage variant remains unexecuted. Freeze metadata and later execution evidence must record actual revisions, environments, results and gaps separately. Owner/device acceptance under #61 and central implementation/verification remain separate and held; neither is inferred from this design or future local compilation.
