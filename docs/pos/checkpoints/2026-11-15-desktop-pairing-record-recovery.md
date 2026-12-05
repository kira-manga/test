# Desktop SDK pairing record recovery

The genuine three-process LAN executor found a production defect before TCP
admission: desktop SDK association records wrote an unsuffixed inner domain but
their desktop decoder required the desktop domain. Both Clients stopped during
SDK acquisition. The native originals and failed run were preserved.

## Bounded correction

The SDK-ready encoder now selects the actual platform domain. The desktop reader
also recognizes the exact historical unsuffixed inner domain while still requiring
the explicit desktop purpose. Android encoding and purpose checks are unchanged.
This is an original-record reader, not a re-enrollment or replacement signature.

The unchanged production core continues to require the desktop outer record,
exact embedded identity/key-ready/acquisition/signing-intent originals, actual native
key and signature, and the original SDK binding. Arbitrary domains, Android-purpose
records and mismatched nested originals remain rejected. Source review covered
this compatibility boundary; no independent whole-LAN review is claimed.

## Actual verification

| Check | Result and limit |
|---|---|
| Existing-only recovery of both failed Client originals | **Passed.** Actual production origin, nested-original and native-signature checks, followed by actual SDK-owner matching. All nine immutable original files per Client remained byte-identical. No re-signing or enrollment. |
| Original pairing/record JVM classes | **18 tests passed**, zero failures, errors or skips: `DevicePairingTargetRecordsV1CharacterizationTest` (4), `DevicePairingTargetRecordsDesktopV2FrozenTest` (7), `DesktopDevicePairingTargetFrozenTest` (7). Original assertions unchanged. |
| Existing journal/allocation JVM regressions | **11 tests passed**, zero failures, errors or skips: `DesktopClientJournalFrozenTest` (6), `PairedActorAllocationFrozenTest` (5). These ran with the separate uncommitted journal-owner attachment correction. |
| Combined selected regression invocation | Ordinary Gradle, JDK 21, `:core:security:jvmTest` and `:adapters:app-gateway:jvmTest` with the named class filters; successful in 2m04s, 61 tasks, 21 executed/40 up-to-date. |

The recovery fixture uses persistent Linux software keys and genuine native-file
operations as explicitly disclosed test support. It does not qualify Windows,
macOS, Android key isolation, hardware protection or physical devices. Application
dependencies included the uncommitted LAN integration; this is not a clean whole-app
revision acceptance claim. Original frozen expectations and every earlier failure
remain unchanged.

A later LAN attempt passed both SDK acquisitions and the first Client's genuine
challenge, possession proof, head approval, admission and native Master import,
then found a separate credential-journal owner attachment defect before Host TCP
startup. Attachment incorrectly required a native task segment that had already
settled. Its working-tree correction separates memory-only owner attachment from
native IO while retaining the same admitted head, current process/owner, retirement
and uncertain-close fences. Actual IO retains its watched deadline checks.
The journal regression result above is not a substitute for rerunning that path.

No successful complete multi-Client TCP workflow, full frozen LAN case,
installable candidate or owner acceptance is established here. Remaining LAN
implementation and verification continue under #49/#16, with genuine fixtures
under #59 and physical/owner execution under #63/#61. #83 remains paused.
