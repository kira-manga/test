# Android packaging contract

[Frozen cases](cases.md), version `android-pos-packaging-contract-v1`, define
14 behavioral cases. The [executor](../../../../apps/pos/tools/tests/test_android_packaging.py)
uses temporary synthetic files and mocked Gradle/JDK/Android commands.

On 30 October the unchanged suite passed 14 methods / 45 parameter rows after
fixing portable APK path validation (C05) and missing-credential guidance (C07).
Initial failures remain retained; expected outcomes were not weakened.

This verifies helper behavior, not real APK assembly/signing, installation,
security hardware, application workflows or owner acceptance. Real tool/package
checks remain unexecuted; use [build instructions](../../../../docs/pos/BUILDING.md).
