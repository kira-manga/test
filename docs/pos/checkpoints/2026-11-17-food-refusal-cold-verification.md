# FOOD original, Pending and AlreadyApplied cold verification

Verification of #110 used reviewed source `70c87400` without implementation or
test-source changes. All **three methods passed**, with zero failures/errors/skips:

| Existing supporting class | Verified outcome |
|---|---|
| `FoodRefundSupervisorNativeSupportingTest` | Native UNKNOWN, separate scoped supervisor resolution/application, exact retries and cold recovery; cash100,000 |
| `FoodRefundSupervisorPendingNativeSupportingTest` | Recorded value11,401 against obligation11,400 remains Pending, with no refund; exact retries/cold recovery preserve cash111,400 |
| `FoodRefundSupervisorRefusalNativeSupportingTest` | Fresh AlreadyApplied refusal, UI deduplication, exact refusal recovery/retries and cold recovery; no second payout, cash100,000 |

The original v1.0.3 source remains byte-identical. The existing expectations,
permissions, amounts, operation identities and native deadlines were preserved.
Each scenario performs genuine setup, signed policy/activity/recipe inputs,
native journals, production Room/business execution, current authority/logout
denials, existing-only OPERATIONAL admission and confirmed native closure.

Source review also checked the distinction between actual first-refusal causes
and failed ancestor qualification. Source-proof exceptions cannot become a known
Pending/capacity result. Missing targets remain nonrecording admission deferrals;
the exact original facts and deterministic refusal order remain required.

These are **self-authored, NOT independent** Linux SOFTWARE-key cohost/native
checks. Cold reopen retains the same test-key owner across simulated boots; this
does not prove an actual OS/key-process restart, TCP/additional-device FOOD,
other Pending source/custody/capacity causes, installed platforms or owner
acceptance. The [foreign-Client checkpoint](2026-11-17-foreign-client-native-resolution.md)
separately records the actual supplier Client SIGKILL/TCP recovery case.

#110's named verification deliverable is satisfied. Final combined verification
and investigation of the intermittent connection refusal remain. #107's retired
physical-source qualification stays blocked; these tests do not supply it.
Existing Android/Windows/macOS installers still contain older `3d7b4ca4` source.
