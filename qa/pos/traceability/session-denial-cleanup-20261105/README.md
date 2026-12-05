# Permission-denial cleanup — 5 November 2026

Owners: [#50](https://github.com/ukkera/kmp-apps/issues/50) →
[#14](https://github.com/ukkera/kmp-apps/issues/14) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).
Source: the commit containing this record, based on `a02575b7`.

## Implemented and reviewed

The shared `LocalWorkflowController` now attempts independent supplier, retail,
document and configuration cleanup after a current permission denial even when
one required cleanup fails. Failed cleanup invalidates local access before a
generic error handler can reactivate it; the exact failed owners remain available
for negative cleanup retry. Ordinary successful scoped denial does not itself
log out the employee or revoke a Master session. Original-operation handling,
Master authorization, wire formats and database schemas are unchanged.

Source review accepted the bounded correction and its ownership/callback guards.
This does not establish durable financial-evidence retention or native closure.

## Automated verification

```sh
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.sessiondenialv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionterminalv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionnoaccessv1.*' \
  :ui:app:compileAndroidMain
```

JVM results on JDK 21: **25 methods passed; zero failures, errors or skips**.

| Selection | Passing methods | Observed boundary |
|---|---:|---|
| New permission-denial checks | 3 | Live private form/configuration cleanup after a reference-read denial; late former-attachment denial cannot alter current safe input; failed physical-owner cleanup remains retryable while independent holders clear. |
| Existing session presentation | 10 | Original-operation presentation, same-actor policy continuity and private-state retirement regressions. |
| Existing terminal cleanup | 6 | Terminal entry/root ownership and cleanup-failure regressions. |
| Existing no-access checks | 6 | Zero-access runtime/navigation and the existing rendered session-status check. |

The first run had three new-test setup/dispatch failures. The corrected harness
uses the supported reference read while a form is open, supplies the original
pending identity before lookup, and explicitly rereads the page that a Recorded
result correctly retired. Expected assertions were not weakened; the production
patch did not change between runs. The corrected selection passed in full.

The combined command completed successfully, including affected shared UI Android
compilation (`:ui:app:compileAndroidMain`). No APK packaging or device run was part
of this check.

## Frozen mapping and limits

- [Local session presentation](../../freezes/local-session-presentation-v1/cases.json),
  with its separate [freeze](../../freezes/local-session-presentation-v1/FREEZE.json):
  bounded LSP-002-A01/A03/A04 and LSP-010-A01/A03 observations.
- [Terminal cleanup v1](../../freezes/session-terminal-cleanup-v1/cases.md):
  bounded STC-S08/S10/S12 observations; frozen inputs/outcomes remain unchanged.
- The new tests exercise production shared controllers, runtime and entry/negative
  lifetime holders with controlled session/read/instruction inputs. The physical
  fault test delivers a fixed denial by reflection; it does not manufacture an
  admitted Master request or a successful physical observation.
- The new reference-read and reflected physical-fault checks exercise the shared
  denial handler, not an isolated regression of the page-read denial entry branch.
  The late-reply check observes current-state isolation, not every old read route.
- Hiding an ordinary operation ID is not proof of erasing or retaining its durable
  financial original. No money capture, new business submission or acknowledgement
  is permitted by these denial observations.
- Genuine current Master permissions, admitted RPC, durable original evidence,
  native close/reopen and whole frozen cases remain unverified under #50/#59.
  Device execution remains [#63](https://github.com/ukkera/kmp-apps/issues/63), and
  owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).
- The signed APK pair at `75308e99` does **not** contain this later correction.
  Compilation alone does not refresh an APK or establish installed behavior.
