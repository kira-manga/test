# Native key protection without downgrade

The shared Original Master policy checks the requested protection against
its exact native provider before it records company or key intent. Windows
and macOS expose OS-isolated custody through their own service identities
and key providers. The desktop profiles make no hardware or StrongBox
claim. Android retains its frozen distinction between OS isolation, hardware
evidence and StrongBox.

The actual desktop provisioner on the Linux software-backed fixture refused
both unproved stronger policies with zero key acquisitions and no bootstrap
intent. A separate explicit OS-isolated choice prepared seven keys and
retained that exact choice. The other selected cases cover Android policy
selection and desktop registry/key/current-owner recovery. Unknown
original signing retention is recorded separately.

All 28 selected checks passed with zero failures, errors or skips. Production
and frozen formats are unchanged. This is shared policy and fixture
verification. Actual hardware, installed Keychain or CNG rights, and the
native iPhone/iPad key owner require their own evidence. [Issue #231](https://github.com/ukkera/kmp-apps/issues/231)
· [Supporting mapping](../../../qa/pos/native-desktop-protection-supporting-v1.json)
· [Original signing retention](2026-11-20-native-pairing-retention.md)
