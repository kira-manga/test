# API24 original company/retail baseline — 1 November 2026

**Instrumentation process crashed; no completed JUnit result or PASS.**
Scope: #51/#55/#59. This result concerns the retained
[diagnostic APK pair](../android-enrollment-diagnostic-build-20261101/README.md),
not the newer employee-policy or catalog source.

## Actual invocation

API24/x86_64 software Android booted and passed public unlocked-user, ADB,
package and runner preconditions. The unchanged synthetic selector ran once:

```text
com.ukkera.pos.android.independent.retailhandoffhistoryv1.NativeRetailBaselineTest#nativeBaselineMatchesFrozenRetailFixture
```

Native key protection was explicitly OS_ISOLATED; no hardware policy was
downgraded. The native 30,000-ms deadline and password work factor were unchanged.
The selector returned after **55.286 seconds**. Host ADB exit was **0**, but the
runner reported `INSTRUMENTATION_RESULT: shortMsg=Process crashed.` There is no
completed test count, no full retail result and no passing baseline.

## Observed failure boundary

Both installer and named-head credential factory, derivation and pepper-tag
stages returned. Company founding reached `retention-next`,
`bootstrap-retention-returned` and company `validation-returned`.
No `replacement-returned`, founding `retention-returned` or test-finish marker
was recorded. A self-targeted SIG9 followed approximately **30.006 seconds**
after the founding native-action entry.

That timing is consistent with the existing native watchdog bound; it does
**not** prove its exact trigger or distinguish which encoding/sealing/replacement
operation was interrupted. Missing best-effort logs do not prove that a durable
replacement never happened. Original company intent/result remains uncertain
and retained; this installation is not a fresh-company fixture for another
founding attempt.

The run establishes deeper real credential/retention execution. It provides no
evidence of completed company output, branch grant, target installation, Master
or employee installation, or the thirteen downstream business-command results.
Current authorization, SQLite effects, restart, admitted RPC, recovery and the
installed shared UI remain unverified.

## Preserved artifacts and next action

Application SHA-256: `e97ca581f458b9fe9351ad2deef38a6f559b397eac8d2305b2c1fbff83a73e64`.
Runtime-test SHA-256: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`.
Existing APKs, original sentinel/intents and synthetic guest state were preserved;
there was no rebuild, reinstall, reset or second selector invocation.

Investigate the actual native watchdog/retention boundary before any changed
runtime attempt. The emulator itself is now usable for bounded runtime work;
the native founding failure blocks this deeper integration baseline, not
independent shared POS development.

Owner acceptance remains separate in #61. **No complete Android/local-POS or
owner-ready claim. Central implementation and verification remain held.**
