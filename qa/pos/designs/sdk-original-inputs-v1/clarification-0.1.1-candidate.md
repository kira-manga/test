# Original caller-role scope — clarification 0.1.1-candidate

Status **UNFROZEN**; execution **NOT_RUN**; original fixture **BLOCKED**.
This clarifies only SDK-ORIG-IN-002's platform profile in the retained
0.1.0-candidate [cases.json](cases.json), whose unchanged SHA-256 is:

    0995b1ce89e2f6a1e6963319a5834b521cb4cb783536a421d744dbac9dca4cc1

The Android wording identifies expressly required coverage but cannot establish
an exhaustive original caller-role inventory while PUB-ORIG-01/02 remain missing.
Read that profile as:

> Every originally required caller role and complete graph/artifact-byte
> obligation of the one designated original operation, including its required
> recognized Android compile/runtime roles. The original operation, complete
> role inventory and exact local target/toolchain/repository profile remain
> unbound pending PUB-ORIG-01/02. Any additional required original roles remain
> explicitly unbound and blocked until established; none is guessed or implicitly
> excluded. Exception-free complete positive; no live business service.

The basis is [SDK observation v1](../../freezes/sdk-observation-v1/cases.json):
ASSIGNED-02 specifically protects Android compile/runtime artifacts, while
ASSIGNED-01, F-ORIGINAL's oracle/limits and SDK-OBS-001's actual-layer assertion
require every required original occurrence and the complete actual original
inventory. F-ORIGINAL explicitly leaves unidentified original operations/required
roles blocked. The [original technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md),
section 2.2, line 50, likewise distinguishes target variants from a final selected
graph; section 3, line 62, requires selected target-variant evidence.

The same one-original-operation boundary, four existing cases, exact synthetic
control, acceptance/rejection outcomes and original-inventory count relations
remain. Additional role existence and inputs must come from the original public
recipe/inventory. Broader platform, native, RPC, application and business
qualification remains separate under v1 SDK-OBS-018 and the technology guide,
section 11, line 214. The 0.1.0 README/cases bytes and v1 remain unchanged.
