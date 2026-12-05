# API24 retained native-key reader — 1 November 2026

**One selected existing-only native-key method passed: 1 test, 0 failures.**
This is an artifact-specific fresh-process recovery slice, not complete Android
or POS acceptance. Owning scope: #55/#39; automated integration: #59.

## Environment and actual result

The same synthetic installation and signed APK pair from the
[clean native-key observation](../android-api24-clean-native-key-20261101/README.md)
were retained. No APK update, data reset, key preparation, orphan adoption or
replacement was performed. API24/x86_64 software Android booted with an unlocked
user and unchanged framework/SystemUI across five positive samples spanning
141.836 seconds. Public package and instrumentation registration checks passed.

After one application force-stop, actual target/test/child-process absence was
observed before invoking this unchanged selector exactly once:

```text
com.ukkera.pos.android.independent.androidapi24v1.AndroidApi24V1NativeKeySlicesTest#n02_n07_existingOnlyFreshProcessStartupSlice_noIndependentPreRestartIdentityComparison
```

The host command completed normally (exit 0) with a completed AndroidJUnitRunner
report: **OK (1 test)**, 0 failures, 5.225 seconds. The real production
`AndroidDevicePairingTarget.openExisting` admitted the retained signed KEY_READY
state. The method checked reference/descriptor/key consistency, private-key
nonexportability, challenge verification and rejection of altered inputs, and
unchanged aliases through read, signing and actual close. The native work deadline
and security policy were unchanged. [Structured result](EVIDENCE.json).

## Interpretation and limits

- This demonstrates usable retained native key state after an observed process
  stop and a later boot. There is **no independent comparison with the original
  pre-restart random identity/descriptor**; that full continuity obligation remains
  unverified. Passing this method does not pass whole AC24-N02/N07 scenarios.
- Key protection was SOFTWARE under explicit OS_ISOLATED. Hardware/StrongBox
  policies were neither exercised nor downgraded.
- These are the older [diagnostic APKs](../android-enrollment-diagnostic-build-20261101/README.md),
  not current policy/kitchen/application-source artifacts. Package checks were
  performed without independently extracting and comparing installed APK bytes.
- Company founding, employee enrollment/login, current Master permissions,
  production SQLite/business effects, admitted RPC, backup/restore and installed
  UI/platform acceptance remain unverified. Earlier company crashes, separate
  ancestry refusals and API31 framework failures remain preserved.
- An earlier retained-reader attempt invoked **zero tests**. Its qualification
  used an incorrect user-state parser and overstrict startup-ANR rule; it is not
  evidence that API24 could not boot. The corrected runtime used Android's actual
  unlocked-user representation and retained terminal framework-failure checks.

No application code or frozen expectations changed for this run. Owner acceptance
remains separately pending in #61. **Development incomplete; not owner-ready;
central implementation and verification held.**
