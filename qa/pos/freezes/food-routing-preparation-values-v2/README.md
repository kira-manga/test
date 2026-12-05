# FOOD routing preparation lawful values — v2

Frozen specification; every case is **NOT_RUN**. Scope: pure
`FoodRecipeRouting.fromQuotation` projection and immutable
`PreparedFoodRecipeRouting` value retention. [cases.md](cases.md) contains seven
fixed cases and their complete value fixtures.

Correction from [v1](../food-routing-preparation-values-v1/README.md): v1 assigned
`authorizedBy: null` to every source reference. The public reference type requires
a mandatory non-null UUID `DomainId`; only `signingKeyId` and `operationId` are
nullable. v2 supplies `U(34)` for original publication references and `U(35)` for
configuration-version references. These synthetic IDs prove no native authority.
All other fixtures and the seven case assertions are retained unchanged. Signed
bytes, payload digests and derived identities are unaffected because their input
bytes do not include this reference metadata. v1 remains preserved and its
incompatible reference fixture remains UNBOUND; v2 does not claim to execute v1.

The fixture satisfies the public identity, description, quantity and reference
construction constraints. Its canonical signed wrapper uses a dummy signature;
its references describe dummy payloads. These are **value-only** inputs and carry
no native authenticity, producing-operation custody, installed source authority
or execution grant. Successful value construction would establish only this
narrow boundary.

Requirement mapping: [routing preparation contract](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md)
(public value types; Pure original-fact projection),
[quotation wire contract](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md)
(Immutable quotation; Existing public construction constraints; Recipe publication
signature boundary), [owner directive](../../requirements/OWNER-DIRECTIVE.md)
(Test-design separation), and [original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
§§3, 5, 6.1–6.3, 10 and 12. This supplement checks preservation and immutability
supporting those rules, without executing their full business scenarios or gates.

Platform/network/failure variants are limited to shared value behavior: every
lawful activity/channel pair, collection mutation and malformed route/reference
inputs. No platform adapter or network is involved. Current applicability,
unavailable-versus-failure distinctions, recovery-union discovery, installed
catalog adapters, native acquisition, stock/authority atomicity, persistence/RPC,
restart, concurrency, whole-order Send/BeginCollection and owner/platform
acceptance remain **UNBOUND** here and require separate integration evidence.

No earlier freeze is executed or revised by this supplement. Future corrections
require a separately versioned rationale; preserve these inputs and expectations.
Tested revision and recorded execution: none. Owner decisions unresolved within this pure
value boundary: none. No result is a local-readiness or whole-case acceptance claim.
