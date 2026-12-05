# Windows SDK identity store — genuine native execution

At source `65473f592f21a5da14eb40a000b339d32c6655ff`, all **10 frozen
WDPAPI methods passed**, with zero failures, errors or skips on the genuine
Windows hosted runner. The [original freeze and case bindings](../windows-dpapi-secure-identity-store-20261109/README.md)
remain preserved; this successor records execution rather than rewriting that
historical NOT RUN record.

- [Workflow run 42695387189](https://github.com/kira-manga/test/actions/runs/42695387189),
  auxiliary snapshot `8376fec91188894a3451d3d7305313447d7fe253`, attempt 1.
- [Artifact 13707729386](https://github.com/kira-manga/test/actions/runs/42695387189/artifacts/13707729386)
  contains XML, HTML report, command output, source/harness/run provenance and
  profile restoration evidence. Counts and SHA-256 bindings are in
  [results.json](results.json). Downloaded XML was independently parsed and checked.
- Executed `:core:security:jvmTest --tests
  "com.ukkera.pos.security.independent.windowsdpapi.WindowsDpapiSecureIdentityStoreNativeTest"`;
  the workflow requires exactly `(10 tests, 0 failures, 0 errors, 0 skips)`.

## What actually ran

Real current-user HKCU and DPAPI backed the concrete SDK identity store. The
methods cover absence, exact empty/binary/65,536-byte round trips, immutable
winner, defensive copies, exact deletion/recreation, eight concurrent same-process
callers, two store instances, namespace isolation and a non-enumerating at-rest
DPAPI read of the exact synthetic record. No fake registry or crypto provider
was supplied. Only exact synthetic records were deleted by the harness.

This runner uses a disposable hosted account with an **administrative token**.
The genuine OS-known LocalAppData directory already existed under another owner.
The executor changed only that directory's owner, nonrecursively, before the test,
kept production owner/DACL checks active, restored the original owner afterward,
and verified the original owner and unchanged DACL. The retained
`profile-restoration.txt` confirms that verification. This is not qualification
of an ordinary nonadministrator installation profile or other-user ACL behavior.

## Preserved failures and corrections

Production `1f527504` repairs the writer to emit the strict `UKPID001` envelope
already required by the reader. `f313e6ab` serializes same-namespace operations
across JVM store instances with 64 bounded monitor stripes while retaining the
mandatory native cross-process exclusive handles. Neither change accepts raw
ciphertext, exports a key or relaxes owner/DACL checks.

Run [42694318025](https://github.com/kira-manga/test/actions/runs/42694318025)
executed all ten cases: **nine passed, one failed**. WDPAPI-010's test probe passed
the entire application envelope to DPAPI rather than the ciphertext field. The
failure remains retained. Test-only `65473f59` now extracts that field after the
unchanged strict header/length checks; DPAPI unprotect and all original
magic/version/namespace/payload comparisons remain mandatory. The freeze and
expected values are unchanged. The successor run above passes all ten methods.
Earlier profile initialization, unsupported known-folder redirection, source
mismatch, owner/DACL setup and PowerShell argument failures remain failed
predecessors; none is counted as native evidence.

## Limits

This passes a bounded store contract. It does not qualify cross-process
contention, hostile/other-user ACLs, crash/power loss, roaming/service profiles,
installed package identity, signing trust, native original/history, setup,
Master/Client authority or owner acceptance. The required opaque STORAGE/PEPPER
custody and strict Windows report-name publication remain separate production
dependencies. No independent source-review approval or merge qualification is
implied by this native test execution.
