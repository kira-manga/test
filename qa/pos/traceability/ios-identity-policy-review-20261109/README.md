# iOS identity policy — qualification review addendum, 9 November 2026

Independent source review at `63f28bf7` found no production security defect in the
additive identity DATA boundary. Every acceptance requires the expected target
and current native re-observation; historical factories retain their refusal.
The restored twelve-file identity-v3 packet passes its static validator unchanged.
This is bounded source review, not code-signing, Keychain or custody execution.

## Correction to the focused execution claim

The predecessor [execution record](../../freezes/ios-installed-identity-native-boundary-v1/EXECUTION.md)
records **17 methods, zero failures/errors/skips**. That method count is valid.
Its statement that every frozen IOSID semantic passed is too broad. The frozen
expectations remain unchanged; the following obligations are still unqualified:

| IDs | Actual controlled check | Additional frozen observable not established |
| --- | --- | --- |
| IOSID-03 | Binding re-acceptance and stale-evidence refusal | Preservation of independent custody and pending business results across replacement |
| IOSID-11 | Refusal returned by native re-observation | A real public callback/notification claim attempting to influence acceptance |
| IOSID-13–15 | Synthetic unsupported-context refusal propagation | Native classification of simulator, extension and unknown contexts |
| IOSID-16 | Keychain-scope/authorization refusal propagation | A valid identity observation combined with a separate failed custody/security condition |
| IOSID-17 | Serialized binding remains unchanged | Readback of independent custody/security state and a committed business result |

The IOSID-13 native simulator negative slice subsequently **passed once** in
[Apple run 42680343828](https://github.com/kira-manga/test/actions/runs/42680343828),
source `038c115e`, within 337 passing native security methods. It calls the actual
native observation and verification APIs and proves no accepted identity/evidence
is returned in that simulator test context. Its exact unsupported-context check
is conditional on simulator signals and main-thread observation; this is not
full native context-classifier qualification. Extension/unknown and positive
installed-device identity/custody remain unexecuted. Missing production
composition cannot be classified as merely pending owner testing.

## Integrated provenance

The independent freeze `6afd433f` is integrated as `2a86af91`; the test sources
from `4744dd5b` are integrated as `2a94561b`. The original execution used the
byte-equivalent `f5f4d4d7`/`896c1c17` policy changes. The primary full security
rerun at `7f6dc27f` executed **423 methods with zero failures/errors/skips**,
including these 17 methods. The earlier 423-method / 26-inventory-failure run at
`ebfe6a13` remains a failed historical result. `fb96988e` restored exact frozen
packet bytes without altering assertions.

Published reproduction needs JDK 21 and the POS Gradle wrapper, from `apps/pos`:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.iosidentitynativev1.*'
```

The predecessor's machine-specific lock path and executor resource configuration
are historical operational metadata, not reproduction or acceptance requirements.
They grant no authority and are not required for ordinary builds.
