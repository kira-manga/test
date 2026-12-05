# Frozen case prerequisites and unresolved public bindings — version 1

Status: **specified prerequisites; no execution result**. These entries name
observable boundaries required by [cases-v1.md](cases-v1.md), without asserting
that a production interface exists or describing its implementation. Wire each
case to the genuine boundary after freeze and retain its exact expected result.
An absent boundary/environment blocks its variant; it never permits a stand-in
to be reported as the production capability.

| ID | Required public binding or qualification fact | Affected cases and exact restriction |
| --- | --- | --- |
| B01 | Map requested OS-isolated, generic secure-hardware and exact StrongBox policies to the supported public policy boundary; preserve the request and current application/UID/unlocked-user/debug policy | C01–C06, N02/N06. Semantic policy names in this specification prescribe guarantees, not enum names or native signatures |
| B02 | Current genuine native-key evidence: bound identity/key/role, nonexportability, OS isolation, hardware proof, exact-kind proof when available, unavailable/invalid states and original versus current observations | C01–C06, N02–N05/N15. API number/model, caller flags and old observations are not current proof; unclassified hardware cannot become TEE/StrongBox |
| B03 | Genuine Android adapter entrypoints/runtime and application synthetic provisioning with actual protected in-process authority and real admitted-client local transport | All native cases. A native adapter harness and an installed POS app are separate evidence. No mock verifier, in-memory persistence, loopback workaround or fake central registration replaces the production boundary |
| B04 | Narrow public unavailable/refused/malformed native observation or generation fault binding, retaining AndroidKeyStore for actual accepted operations | C02–C05, N04–N07. If the real failure cannot be arranged, the fault variant remains blocked. Fabricated hardware values qualify only common policy |
| B05 | Production protected-record provisioning/valid codecs and durable SQLite reopen plus authorized independent ciphertext/record/result read views | C05–C07, N07–N17. Arbitrary bytes are not valid account payloads. Exact budget cases require the bounded payload contract; fresh connections and true durable storage are necessary |
| B06 | Original aliases/key coordinates/AAD/profile compatibility and current revision/high-water evidence observable without disclosing private material | C05–C07/C11, N07/N08/N15/N16. Preserve original stored bytes/evidence. Existing-state failure cannot be repaired by replacement/reset. Do not use protected historical artifacts for destructive fixtures |
| B07 | Real local credential-attempt reserve/installed-verifier/complete lifecycle, durable account/device throttles, current admission/policy/account/master versions, session/revocation issuance and synthetic account provisioning | C08/C09/C11, N09/N10/N16. No caller-claimed MATCH, transaction callback or borrowed mutable throttle view. Exact synthetic credential bytes and bearer secrets remain in isolated local execution fixtures |
| B08 | Common suspend-inclusive elapsed/boot clock fixture; genuine native elapsed/boot observations; current documented conservative boot-change reconciliation | C08/C11, N09/N15/N16. Common timing does not prove native clocks. Native deadlines are anchored to actual durable attempt events. Wall-clock passage never supplies new-boot delay credit |
| B09 | Working API 24 and API 31+ runtime, API 28–30 boundary runtime as needed, actual API/CPU/build; physical software/hardware/StrongBox devices and device-supported in-place OS upgrade where claimed | N01–N06/N09/N14/N15. Record emulator boot/ADB/install/launch separately. Physical/hardware/upgrade gaps cannot be marked passed from another environment |
| B10 | Actual installed POS login/permission/UI and business open/stock/collection/sale/return/close/result-recovery paths, stable original IDs and independent stock/cash/entitlement/actor/outbox views | C10 model and N10–N17 real journeys. Missing real workflow, authorization, provisioning or ledger view blocks the whole affected production journey. Small arithmetic/native suites do not qualify these paths |
| B11 | Approved local encrypted recovery copy/protocol, current anti-rollback/authority evidence, noncloning device enrollment and fresh-session recovery; disclosed scope/checkpoint | C11, N15/N16. No central execution, full-copy invention or every-anchor rollback claim. A local fixture does not prove complete disaster recovery or zero lost tail |
| B12 | Public protected native file/directory open/access/identity/UID/owner/lock/closure/enumeration boundary and independent actual OS flag/resource witness; atomic native creation and exec inheritance observations | C12, N06/N08/N18–N21. Current requested flags/path strings cannot replace actual evidence. Post-open flag inspection alone is insufficient atomic close-on-exec evidence |
| B13 | Published protected namespace validity/encoding rules, enumerable-name budget and provisionable bounded consumer/stream observation | C12, N20. Qualification budget 3 has exact frozen 0/3/4 outcomes only if that fixture can be provisioned. Otherwise mark the variant blocked and obtain an independently specified public budget/grammar before a separately versioned correction; do not derive a weaker expected result from code |
| B14 | Deterministic production receive/precommit/postcommit/response/cancellation/restart and race boundaries; native lock/close faults, consumed-close timing and independent handle reuse witness | N12–N14/N16–N21. Preserve accepted operation identity and real services. Distinguish precommit rollback, indeterminate commit and committed lost response. Failed close is never assumed retriable against reused scalar handles |

## Public facts still unresolved by the permitted inputs

The protection guarantees, exact refusals, original-result semantics and numeric
cash/stock expectations are specified. Exact method/wire names, available adapters,
native observer/fault mechanisms and runnable commands are intentionally unbound.
Binding these facts does not authorize changing the frozen oracles.

The permitted requirements do not give the protected directory's name grammar or
production enumeration ceiling, the supported optional debug exception policies,
or a complete public boot-change/anti-rollback evidence protocol. This specification
uses an explicitly debug-forbidding policy, a qualification enumeration budget 3
and conservative retained-delay assertions. Unavailable public provisioning of
those fixtures remains a gap. Any necessary semantic clarification must come from
requirements/public behavior and be frozen as a new version with rationale.

The original full set of setup, permissions, activity workflows, recovery components,
141 business scenarios, platform-role combinations, physical devices/peripherals
and legal/fiscal qualification remains authoritative and separate. No case here
claims those unexecuted obligations as complete. Central implementation/testing
remains held.
