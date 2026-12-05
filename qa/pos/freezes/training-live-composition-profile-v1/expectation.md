# Training/live composition profile — frozen supporting expectations v1

Scope: independent supporting qualification of root commit `e8f94368` (integration of
source `2a0b2684`) against parent `8932e6f7`. The applicable frozen design is
`qa/pos/designs/foundation-training-live-native-isolation-v1` (`TLN-001`–`TLN-009`,
particularly `TLN-I1`–`TLN-I3`, `TLN-I7`–`TLN-I9`). This is a **narrow supporting
profile/codec/source freeze**, not a new whole-design review, not a `TLN` case
execution and not a native or device result.

Frozen before wiring or executing the new tests. No whole-design PASS is claimed.
`TLN-UB1`–`TLN-UB9` and `OSR-U1`–`OSR-U4`/`AOSF-UB1`–`AOSF-UB5` remain unbound. Every
native, Android instrumentation, device, emulator, simulator, Apple and Windows/macOS
result is **NOT RUN** by this record.

## Frozen observable expectations

- **TLP-01 live compatibility.** `LocalMasterSdkProfileV1` remains the LIVE profile.
  Its branch AppId and initial device label are byte-for-byte the existing frozen
  production values (the already-frozen `ukkera-pos.rpc.branch.v1:…` AppId and
  `Master <device>` label). Training values must not replace or reinterpret them.
- **TLP-02 distinct training SDK profiles.** `TRAINING_1` and `TRAINING_2` are
  `TRAINING` profiles. Their AppIds are pairwise distinct and distinct from the LIVE
  AppId for the same branch. Their initial device labels are pairwise distinct and
  distinct from the LIVE label. A training AppId resolves back to exactly its slot;
  the LIVE AppId and an unknown AppId do not silently resolve to a training slot.
- **TLP-03 retained-label preservation.** A valid retained master-original descriptor
  is decoded by its exact AppId, PeerId, fingerprint, pairing QR and scope. The exact
  retained device label is original DATA: a stored LIVE or TRAINING original whose
  label is not the generated initial label must still decode, preserve that label byte
  for byte and preserve its profile. Generated-label equality is not a decode
  invariant. This does not authenticate the descriptor or create native custody.
- **TLP-04 wrong namespace rejection.** A valid training AppId is bound to its exact
  branch scope. The same training AppId with a different organization/company/branch
  allocation, or an AppId that is neither the LIVE nor a supported training namespace,
  is rejected during retained original construction/decoding with no original produced.
- **TLP-05 root-name separation and legacy live names.** The existing LIVE target and
  provisioner directory names remain the legacy values. Each training slot's target
  and provisioner names are distinct from LIVE and from each other. Target-path
  validation accepts only known LIVE/training target roots; provisioner-path
  validation accepts only known LIVE/training provisioner roots; the two domains do
  not cross-accept and unknown suffixes do not pass. These are name/codec checks, not
  proof that native directories exist or are isolated.
- **TLP-06 T1/T2 Android source wiring.** The production Android training namespace
  accessors expose non-empty, pairwise-distinct launch and employee-setup intent
  namespaces for `TRAINING_1` and `TRAINING_2`. The production training SDK profiles
  remain TRAINING and distinct from LIVE on the Android target. This expectation is
  compiled through the existing Android runtime-test harness; it is **source/compile
  only** and asserts no native root, key, file, service or device success.
- **TLP-07 boundaries.** The new executed JVM tests may prove only production
  profile/DATA codec/name-validation behavior over synthetic inputs. They cannot
  prove native P1/P2 roots, Android Keystore custody, actual journals, launch/intent
  files, Room history, numbering, outbox/transport, current authority, UI behavior,
  close/reopen, `savedOriginalSetup` refusal, `matchesOriginalSetup` refusal, gateway
  installation withholding or caller/native-mode agreement. Those remaining items are
  source-review or Android-compile evidence only unless separately executed with real
  native owners. Source review findings are reported separately and are not test
  expectations.
- **TLP-08 no fabricated native fixture.** No fake production engine, fake native
  provider, invented ACK, invented master, simulated native success or host-side
  substitute is used. The Android class is compiled into the existing instrumentation
  module but is not executed.

## Planned changed tests

- `core/security` JVM: a new supporting class for TLP-01–TLP-05, plus the existing
  master-original supporting class as a regression for retained-label decoding.
- Existing Android runtime-test harness module: a source-only T1/T2 namespace/profile
  class for TLP-06. Compilation is evidence; execution is NOT RUN.

Frozen before test wiring; outcomes are recorded only after the targeted commands
complete.
