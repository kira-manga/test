# Android API 24 compatibility — independent specification, version 1

31 October 2026. Status: **version 1 design complete; NOT RUN**. The freeze manifest
records the exact files that must remain unchanged during wiring and execution.

This focused specification exercises the owner's API 24 compatibility update.
It does not establish complete POS readiness, all 141 scenarios, every supported
Android version, physical hardware qualification, or the complete recovery gate.
Central implementation and verification remain deferred.

The frozen inputs are `fixtures-v1.json`, `cases-v1.md` and `binding-gaps-v1.md`.
Their exact hashes are recorded together before an executor inspects production
paths or runs cases.
Append execution results separately with the tested revision,
artifact, OS/API/CPU, device or emulator, observed protection, exact case variant,
network/fault profile and outcome. Preserve version 1 if a correction is needed;
a correction needs a separately derived version and rationale.

## Authority and references

Relative links below resolve from this directory. Citation labels used in cases:

| Label | Requirement source and section |
| --- | --- |
| A | [OWNER-ANDROID-COMPATIBILITY.md](../../requirements/OWNER-ANDROID-COMPATIBILITY.md), bullets 1–10: API 24 operation, genuine provider, exact guarantees, preserved state, runtime evidence and common/native ownership |
| D | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory test-design separation |
| O | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§1–2 identity, §4 cash, §§8–10 stock/returns/payment/arithmetic, §12 atomic command boundary |
| B | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1–3 identity/scope/persistence, §4.2 local authentication, §§5, 7–8 operation/result/recovery, §10 compatibility |
| Q | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5 invariants/layers/variants, §7 Q-DB-02/03/04/06/10, §9 Q-SEC-01/02/03/04/06/08/09/10, §10 Q-RES-01/02/09/10/12/13, §§11 and 14 navigation/lifecycle/platform gates |
| S | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), specific scenario IDs cited in each case |
| T | [POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §4 Android host/platform qualification and §7.2 durable protected storage/lifecycle |
| M | [POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §4.1 mobile master operating contract |
| H | [LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md), credential-attempt boundary, throttle policy/clocks and protected record compatibility |
| P | [LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md), local interaction/recovery semantics and financial/inventory invariants |

The Android directive is the explicit update to earlier Android minimum/profile
assumptions. Other original expectations remain intact. The public contracts add
observable detail without replacing original business scenarios.

## Coverage and execution boundaries

`AC24-C01`–`AC24-C12` are bounded common-policy/domain cases. Their controlled
observations, faults, clocks and arithmetic establish policy behavior only.

`AC24-N01`–`AC24-N08` and `AC24-N18`–`AC24-N21` cover ordinary genuine Android
native key/storage and protected-I/O boundaries. `AC24-N09`–`AC24-N17` separately
require production local POS services, workflows and durable production SQLite;
N15 includes supported OS-upgrade evidence. The core journey is N02 → N09 → N10 → N11 → N12 → N14 on
API 24 and API 31+ working runtimes. API 28–30 supplies the intermediate capability
boundary. The hardware, unavailable-provider, upgrade and physical lifecycle
variants supplement the core journey; an absent environment is an explicit gap.

One-device integration uses the protected in-process master adapter. Peer variants
use genuinely admitted clients and real local communication. A pure domain model,
test-only login, in-memory repository or simulated native provider cannot satisfy
these native cases.

An emulator may establish observed behavior of its actual OS-protected provider.
It cannot establish secure physical hardware, peripherals, OEM lifecycle behavior
or physical power-loss durability. Record boot/stability/ADB/install/launch
separately from application and business acceptance. No bank call, production
account, central service or live business data is part of this specification.

Required bindings and unresolved qualification facts are listed in
[binding-gaps-v1.md](binding-gaps-v1.md). Until a required binding/environment is
available, the corresponding variant is **NOT RUN** or **BLOCKED**, never PASS.
