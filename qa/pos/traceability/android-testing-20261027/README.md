# Android testing/permission-list checkpoint — 27 October 2026

### Follow-up device observation

After the launch timeout, UIAutomator captured the actual Ukkera device-choice
entry screen at14:04:22Z. This establishes first-screen display, **not** native
setup, login, catalog or checkout. Observation is exploratory (not an independent
case): `apps/pos/.workspace/android-local-testing/api31-20261027T134405Z/ui-observations/20261027T140422.920187Z.xml`.
The original timeout and command output remain unchanged evidence.


Source `82f6ad5a10b647f2602f42ac41122817683bf90a381c5cf36ecce43e3fd2c1c3`,791 inputs;
base`ed828f9`. Lead `/root` implemented, reviewed and executed unchanged historical
regressions, **not independent acceptance**. Compile/APK assembly PASS62.599s;
45 UI regressions PASS67.862s, zero failures/errors/skips. Exact packet hashes,
ownership and device observations: [SOURCE-AND-OWNERSHIP.json](SOURCE-AND-OWNERSHIP.json).

The isolated APK installed on the synthetic API31 emulator. Android start output
reported timeout; setup/checkout remain unobserved. No native/platform or original
scenario pass is inferred. Later helper source edits are not covered by this APK.
New designer `/root/android_checkout_test_design` has a fresh requirements-only
context; its focused cases are pending, not frozen or executed. No implementation
or historical implementation tests were supplied to it.

All105 features,141 original scenarios and79 gates remain in the current matrix.
318 local/mixed full obligations remain NOT_RUN; only Q-BE-01..07 are
DEFERRED_NOT_PASS. Requirement/case-definition references from the previous matrix
are retained, **not its source results or acceptance**. Existing original/frozen
cases remain unchanged. Full local POS is incomplete; central remains held.
