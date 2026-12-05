# Windows SDK store — ordinary profile execution

The [earlier ten-case pass](../windows-dpapi-native-execution-20261109/README.md)
used a hosted administrative account with owner-only setup and exact restoration.
This successor executor runs the **same unchanged frozen cases** under a fresh
synthetic standard-user account on a disposable hosted runner. It requires the
actual nonadministrator token, genuine OS profile and existing LocalAppData owner;
no owner normalization or known-folder redirection is allowed.

The account password remains in process memory, never in command-line arguments,
files or logs. Only a new tracked-source/output directory receives test-account
permissions. The exact synthetic account/profile is cleaned after the child
exits, or retained for disposable runner teardown if Windows still holds it
loaded. No existing user/profile or actual application data is deleted.

## Current result: ten native cases passed under a standard user

[Run 42710676090](https://github.com/kira-manga/test/actions/runs/42710676090)
executed all ten unchanged frozen methods on source `9e63887c8702f6bab1e664013c04327dac369115`:
**10 passed, zero failures/errors/skips**. The child proved a genuine
nonadministrator token and existing OS-known LocalAppData with its matching
owner; no owner or DACL normalization was performed. The exact synthetic
account/profile was removed after the child finished.

[Source, cases, XML and output hashes](execution.json) bind the result.
[Artifact 13715318082](https://github.com/kira-manga/test/actions/runs/42710676090/artifacts/13715318082)
retains the profile witness, test XML/report and selected diagnostics. The exact
Gradle selector is `:core:security:jvmTest --tests
"com.ukkera.pos.security.independent.windowsdpapi.WindowsDpapiSecureIdentityStoreNativeTest"`.

This closes the bounded ordinary-account SDK-store execution gap. It does not
qualify native STORAGE/PEPPER keys, original/history composition, installed
Master/Client, cross-process contention, other-user ACL attacks, crash/power loss
or owner acceptance. Earlier failed predecessors below remain failed.

## Preserved precheck failures

[Structured source/outcome/hash bindings](precheck-results.json) retain:

- [42706368628](https://github.com/kira-manga/test/actions/runs/42706368628):
  child inherited the administrator's environment; the .NET known-folder precheck
  addressed that parent's LocalAppData and failed with access denied.
- [42707194492](https://github.com/kira-manga/test/actions/runs/42707194492):
  the token-based native known-folder precheck returned `E_ACCESSDENIED` before
  the store tests. Both predecessor accounts/profiles were cleaned.

**Zero native store tests ran in either predecessor.** These are executor
precheck failures, not ten-case failures or storage passes. The corrected executor
resolves the actual token's OS profile and then uses the current-process native
known-folder lookup, matching the production adapter, without requesting
cross-token impersonation. No production profile/storage check or frozen oracle
was changed. A successful successor was later recorded above.

Cross-process, other-user ACL attacks, installed-original/history, Master/Client,
crash/power loss and owner acceptance remain separate obligations.

## Current-process lookup predecessor

Run [42708177416](https://github.com/kira-manga/test/actions/runs/42708177416)
also stopped at the current-process native known-folder precheck with
`E_ACCESSDENIED`; **zero native tests ran**. The exact synthetic account/profile
was removed. [Retained outcome](native-logon-predecessor.json) binds its source
and selected diagnostics.

The successor replaces `Start-Process -Credential` with native
`CreateProcessWithLogonW`, `LOGON_WITH_PROFILE` and a null environment block.
Windows constructs the new account's environment and loads its profile; only
public Java/SDK toolchain locations are supplied separately. Credentials remain
in memory, and temporary native password memory is zeroed immediately after
launch. The child still proves its SID, nonadministrator token and unmodified
OS-known LocalAppData owner before running the unchanged frozen cases. No
known-folder redirection or owner/DACL normalization is introduced. This is
executor preparation, not a passing native-storage result.

## Native logon profile confirmed; build prerequisite missing

[42709563644](https://github.com/kira-manga/test/actions/runs/42709563644)
confirmed the exact synthetic standard SID, a nonadministrator token and the
existing OS-known LocalAppData with its genuine matching owner, without
adjustment. The native-logon change clears the earlier profile prechecks.
Gradle then failed during configuration because the unprivileged account could
not install pinned NDK `27.2.12479018` into the shared SDK. **Zero native methods
executed**. [Selected profile and result hashes](native-logon-result.json) are
retained; the exact synthetic account/profile was cleaned after child completion.

The successor workflow installs the pinned NDK/CMake as build prerequisites
before launching the unchanged test selector under the same genuine standard
account procedure. It grants no write access to the shared SDK and changes no
native profile/storage guard or expected result.
