# Safe-float native history — 18 November 2026

Implementation: [`8fd5be0c`](https://github.com/ukkera/kmp-apps/commit/8fd5be0c2dcb081e205d1da879a77818427a3f4e),
`implement/ukkera-pos-local`. This completes the bounded producer deliverable
[#86](https://github.com/ukkera/kmp-apps/issues/86), not the complete native-history campaign.

## Change and review

Issue, Receive and Recall already committed successfully, but genuine native reopening
returned `UNRESOLVED`. The commerce registry lacked their history producer. A genuine
safe-funding prerequisite also exposed an unsupported ordinary DropToSafe original;
recorded float refusals lacked a closed native capture selector.

The installed producer now derives the exact first outcome from the native BEFORE cut
and previously joined source originals. It checks canonical operation identity,
original authority requirements, result bytes, literal writes, claims and resources.
Shared domain calculations return inert values and preserve the live transition and
authorization order. The funding join reuses the existing complete cash-drop validator.

A distinct closed selector reuses the existing authenticated five-mutation rejection
proof. Every original configuration enum variant and matcher body is preserved. No
command format, schema, operation identity, timeout or accepting authority default changed.

## Verification

The final implementation candidate's source hashes matched the integrated source.
The following tasks passed in one run:

```sh
./gradlew :core:database:jvmTest :adapters:sales-store:jvmTest \
  :adapters:catalog-store:jvmTest :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --continue
```

| Scope | Passed | Skipped | Failed/errors |
|---|---:|---:|---:|
| Database | 1,214 | 15 | 0 |
| Sales store | 629 | 0 | 0 |
| Catalog store | 401 | 0 | 0 |
| Total | **2,244** | **15** | **0** |

The 15 existing opt-in skips are `RoomAuthenticationTcpFrozenSlicesTest` and
`Dra09TcpNamespaceSupportingTest`; they are not passing TCP verification. Android
LocalTesting and desktop compilation passed. The unchanged sales-domain source also
passed all 161 methods during the focused implementation run.

The six new supporting methods are included in the database total. Their expectations
were [frozen before execution](../../../qa/pos/safe-float-history-supporting-v1.json).
Actual provisioning, head approval, two custodians, protected commands, Room/native
history, confirmed close and existing-only reopening verify:

- Issue/receipt/recall conservation: final drawer 70,000 EGP minor units, available
  safe cash 30,000, issued 30,000, recalled 10,000 and no awaiting floats.
- Exact count-mismatch, stale, duplicate and insufficient-cash refusals, foreign
  authorization denial and no extra money effects.
- Operational cold admission and exact successful/refused original results without
  replacement identities or repeated effects.
- Seven separate fixture variants damaging amount, custodian, receipt actor,
  recall actor, claim destination, literal result or required source after confirmed
  close. Every variant refuses operational admission. Genuine native history/head/
  intent bytes remain unchanged; these are native integrity controls, not isolated
  business-only tamper proofs.

The earlier failing source, assertions, logs, results and native roots remain preserved.
The original positive and refusal failures were rerun successfully without reducing
their money, identity or cold-admission assertions.

## Limits and remaining work

These are **Self-authored, NOT independent**, Linux SOFTWARE custody supporting
checks. They do not qualify additional-device/approval combinations, genuine TCP,
installed Android/Windows/macOS keys or owner acceptance. Exchange #216, deposit #217
and the broader cold-original campaign #218 remain separately tracked. Current
source validation does not relabel or rebuild the previously delivered installers.
