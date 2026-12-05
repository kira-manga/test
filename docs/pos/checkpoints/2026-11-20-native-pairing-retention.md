# Original native and SDK pairing retention

The existing-only pairing tests use the production target storage, actual
P2pKit SDK identity construction, native signing interfaces, and the protected
Master on Linux with software-backed keys. They exercise four supporting cases.

- A lost SDK metadata-signature reply preserves the forced signing intent and
  the original preparation, device, key and SDK acquisition across reopen.
  Retries perform no additional signatures or SDK constructions. Changes to
  the application or device name are refused.
- A lost target-possession signature reply leaves the exact Master challenge
  pending on the target, with no completed data or admission. The reopened
  target refuses both a retry and a separately prepared target context.
- An SDK reconstructed from a different original with the same visible name
  and branch closes before the target writes another intent or signs. With
  the genuine original, target possession and named-head approval complete.
  Existing-only recovery returns the same challenge, possession, authority
  certificate and root announcement.
- A lost named-head endorsement reply retires the current native lifetime.
  Confirmed close and existing-only reopen retain the original challenge,
  possession and approved-head signing intent. Fresh retries of the existing
  and changed requests leave one original, one endorsement attempt and the
  original admission census.

Across two runs, 52 existing pairing checks, three original-device admission
checks and four new supporting cases passed. The first run’s two missing
fixture directories and retired-owner review assertion are recorded in the
v1.0.1 mapping. It corrects the setup and observes the same head intent after
reopen. The original frozen cases and production code are unchanged.

Run the database scenarios with `./gradlew :core:database:jvmTest --tests
'*NativeSdkPairingRetentionSupportingTest' --tests
'*OriginalDeviceAdmissionNativeSupportingTest'` from `apps/pos`. The
supporting mapping identifies the original specifications and the tested
failure boundaries. Hardware keys, physical-device execution and the
SDK fault-close case remain separately tracked. [Issue #264](https://github.com/ukkera/kmp-apps/issues/264)
· [Supporting mapping v1.0.1](../../../qa/pos/native-sdk-pairing-retention-supporting-v1.0.1.json)
