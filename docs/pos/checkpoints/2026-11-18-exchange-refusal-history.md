# Exchange native refusal history — 18 November 2026

Implementation: [`f0ea8fa2`](https://github.com/ukkera/kmp-apps/commit/f0ea8fa2),
`implement/ukkera-pos-local`. This completes the bounded producer deliverable
[#216](https://github.com/ukkera/kmp-apps/issues/216).

## Defect and reviewed change

The existing whole positive exchange producer and paid-offset scenario already
passed two native cold reopens. A new, separately frozen refusal scenario exposed
the missing path: stale revision, insufficient coverage and duplicate exchange
requests returned correct recorded refusals with no business effects, but the
first cold open returned `UNRESOLVED` because the producer ignored rejected originals.

The negative producer now qualifies actual native BEFORE sources and whole earlier
writers in live preparation order. It derives duplicate precedence, the exact domain
failure or typed scalar capacity failure, and checks the original requirement,
identity, result, resources and five nonbusiness mutations. A finite selector owns
only `sales.exchange.write` v1 and the three actual rejection codes. Original
configuration enum variants and matcher bodies remain unchanged.

The scalar exchange encoder is shared without inventing committed observations.
Live and positive-original paths still append actual read evidence. No historical
`CommandReadView`, `SalesCommand`, authority, physical evidence or accepting default
is created. Command bytes, schema, identities, permissions and deadlines are stable.
Missing/no-amount requests remain authorization denials before recording.

## Verification

The unchanged positive v1.0.5 scenario passed before the fix. The separately frozen
[EXR v1.0.0 inputs](../../../qa/pos/exchange-rejection-native-supporting-v1.json)
retain all its positive/source/balance/pending-supplier/two-cold assertions and add
three recorded refusals. The red baseline reached correct live outcomes, then failed
at cold admission. The same EXR assertions passed after the fix, including both
`OPERATIONAL` reopens, exact original lookup/replay and one result/journal/audit/outbox
per operation. Cash remains 122800, stock 9/value 36000/reserved 0, and the unrelated
UNKNOWN supplier evidence remains retained.

Focused verification passed 21 database methods, the genuine EXR method and affected
Android sales compilation. The final source-matched run passed:

```sh
./gradlew :core:database:jvmTest :adapters:sales-store:jvmTest \
  :adapters:catalog-store:jvmTest :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --continue
```

| Scope | Passed | Skipped | Failures/errors |
|---|---:|---:|---:|
| Database | 1225 | 15 | 0 |
| Sales store | 629 | 0 | 0 |
| Catalog store | 401 | 0 | 0 |
| Total | **2255** | **15** | **0** |

Android LocalTesting and desktop compilation passed. The 15 existing opt-in skips
are `RoomAuthenticationTcpFrozenSlicesTest` and `Dra09TcpNamespaceSupportingTest`.
They do not establish TCP behavior. The original v1.0.5 source remains unchanged;
failed inputs/results/native evidence remain preserved.

## Limits

The new tests are **Self-authored, NOT independent**, using genuine native/Room
services with same-OS Linux SOFTWARE training custody. They do not qualify TCP,
additional-device, installed OS keys, all frozen cases or owner acceptance. The
capacity derivation is implemented and source-reviewed; the native refusal case
exercises duplicate, stale revision and insufficient coverage. The three-family
cold-original integration deliverable remains #218. Delivered installers retain
their exact earlier source revisions.
