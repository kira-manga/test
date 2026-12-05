# Android P256 public-point compatibility — version 1

31 October 2026. Status: **FROZEN v1; NOT RUN**.

This bounded adapter specification covers public-point decoding and
`SHA256withECDSA` interoperability on Android API 24 and newer supported
versions. The six cases contain 25 fixed variants per execution environment.
Their inputs and exact outcomes are frozen in [cases-v1.md](cases-v1.md) and
[fixtures-v1.json](fixtures-v1.json), with mathematical rationale in
[fixture-rationale-v1.md](fixture-rationale-v1.md). The
[freeze manifest](freeze-manifest-v1.json) records their hashes before wiring.

## Public-point contract

Accept exactly 65-byte uncompressed SEC1 secp256r1 public points. Preserve the
exact unsigned affine coordinates and complete mathematical domain parameters
`(p, a, b, G, n, h)`. The decoded key must interoperate with `SHA256withECDSA`.
Reject wrong length, other/invalid point encodings, coordinates outside
`0 <= coordinate < p`, infinity and points outside the curve. A finite point
with a zero x coordinate is valid when it satisfies the curve equation.

Native private keys remain nonexportable. Decoding must not replace an original
identity or change a wire, credential, key-reference or protected-record format.
No particular decoding algorithm, internal construction method, method name,
exception class or provider identity is prescribed.

## Requirement references

| Label | Source and section |
| --- | --- |
| C | Public-point contract above: exact point/parameters, signature interoperation and rejection behavior |
| A | [Android owner directive](../../requirements/OWNER-ANDROID-COMPATIBILITY.md), bullets 1–4, 6–8 and 10: API24 operation, genuine native crypto, original nonexportable identities and format/state preservation |
| D | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), mandatory test-design separation and frozen expectations |
| B | [Domain and contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1 and 3: distinct durable device identity and protected persistence; private device keys are not copied |
| Q | [Test and quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §7 Q-DB-02 and §9 Q-SEC-01/07/10: identity/data preservation, invalid keys/payloads and qualified native crypto |
| T | [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §4 Android identity and §7.2 protected platform keys and noncloning recovery |
| E1 | [SEC 1, version 2](https://www.secg.org/sec1-v2.pdf), §§2.3.3–2.3.4 point octets, §3.2.2.1 public-key validation and §4.1.4 ECDSA verification |
| E2 | [SEC 2, version 2](https://www.secg.org/sec2-v2.pdf), §2.4.2 secp256r1 domain parameters |

## Binding and outcome limits

A unit adapter harness must bind the real production public-point decoder and
observe its public affine coordinates and EC parameters. A separately identified
host/JVM adapter result can cover regression behavior; it cannot qualify an
Android runtime. Required native profiles are an actual working API24 runtime
and an actual working API31+ runtime, retaining separate results for each profile.
Every additional supported API that is exercised retains its own result.

`DECODED_EXACT` means one finite public key with the fixture's exact coordinates
and every frozen parameter. `REJECT` means explicit failure and no usable decoded
key. Invalid input cannot return a normalized point, a replacement key or a
success-shaped placeholder. Signature variants have literal Boolean outcomes.

A missing production binding, parameter observation or working runtime is
**BLOCKED/NOT RUN**, never PASS. Unavailable infrastructure and unsupported
execution environments retain their actual gap. The executor records the tested
revision, artifact, actual API/provider, environment and each variant's outcome
separately. No application or native test was run to prepare this specification.
Central verification remains held.

## Existing frozen native obligations

These links retain the wider native expectations without adding workflow cases:

| Frozen case | Obligation relevant to this adapter |
| --- | --- |
| [AC24-N02](../android-api24-compatibility/cases-v1.md#ac24-n02--genuine-os-isolated-startup-original-enrollment-and-signing) | Original native enrollment/signature, wrong-message/tampered-signature refusal, nonexportability and reopen identity |
| [AC24-N07](../android-api24-compatibility/cases-v1.md#ac24-n07--existing-aliases-and-corruptunproved-state-are-never-silently-repaired) | Existing identity/parameters survive reopen; incompatible state cannot be repaired by replacement |
| [AC24-N08](../android-api24-compatibility/cases-v1.md#ac24-n08--production-protected-storage-keeps-wireaad-and-ciphertext-boundaries) | Original wire/AAD/profile, ciphertext and credential boundaries |
| [AC24-N15](../android-api24-compatibility/cases-v1.md#ac24-n15--supported-os-upgrade-preserves-original-keys-records-and-evidence-history) | Supported OS upgrade retains original keys, records and evidence |

Those cases remain independently frozen and separately classified. Passing these
public mathematical fixtures cannot establish private-key custody, enrollment,
restart, OS upgrade, storage compatibility or POS business acceptance.

Preserve version 1. A semantic correction requires a separately derived new
version and rationale; wiring may not change the fixtures or weaken outcomes.
