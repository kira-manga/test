# Shared session-check result identity — 29 October 2026

**#50 / #14 / #3: bounded shared-code prerequisite integrated and source-reviewed;
compilation and existing UI regressions passed. Complete session acceptance is pending.**

`LocalSessionCheckResult` now carries the attachment identity captured with its
success or failure. The shared runtime rejects stale results before comparing
private display state or retiring a successor session. Read/refresh exceptions
retain request-start identity; the final identity check follows the validity sample.
Actual shared cleanup uncertainty still ends the session rather than being ignored.

This does not install replacing gateway adapters. The current fixed adapter keeps
its existing null-identity form. Master authorization, credential/persistence/wire
formats, original operation identities and central behavior are unchanged.

## Actual checks

From the POS build root:

```sh
python3 -B tools/compile_local.py --offline --no-build-cache \
  :ui:app:compileKotlinJvm :adapters:app-gateway:compileKotlinJvm \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
python3 -B tools/verify_local.py --offline --jvm-regression-modules ui/app
```

- Required compilation targets passed with unchanged source fingerprints.
- The **same 45 unchanged UI JVM regressions** passed: zero failures, errors or skips.
  These are existing regression checks, not newly designed independent acceptance.
- [Exact reviewed source and results](EVIDENCE.json).

The 33 frozen independent session cases / 70 variants remain **NOT_RUN**. This
increment does not establish the new race assertions, current-policy continuity,
durable replacement/confirmed close, production persistence/RPC integration or
installed-device behavior. No Issue closure, owner-ready build or central
authorization follows from these checks.
