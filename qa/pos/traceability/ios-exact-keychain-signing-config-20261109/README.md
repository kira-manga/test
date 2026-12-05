# Exact iOS Keychain group — native Xcode configuration check

**PASS, configuration only.** Native Xcode resolved Debug and Release for both
iPhone/iPad families at source `2f0605e0367b769fb1556b32b58118a78f0014c9`.
Both select `UkkeraPos.entitlements`, bundle `com.ukkera.pos.local`, automatic
signing and device families `1,2`. `plutil` accepted the entitlement plist.
The sole requested group is
`$(AppIdentifierPrefix)$(PRODUCT_BUNDLE_IDENTIFIER)`; no prefix, Team ID,
certificate, profile, wildcard or other application group is supplied.

[Run 42699413974](https://github.com/kira-manga/test/actions/runs/42699413974),
auxiliary snapshot `9ad42d3a013b20a9d35549f1501ac46fdff7dc51`,
[artifact 13711011126](https://github.com/kira-manga/test/actions/runs/42699413974/artifacts/13711011126).
[Selected settings, source/run and evidence SHA-256](results.json) were checked
again after download. This uses real `xcodebuild -showBuildSettings -json` for
both configurations and `plutil -lint`, with signing explicitly disabled.

This does **not** build a new app, sign an executable, resolve a real owner
profile or execute a successful Keychain/native identity observation. The
previous app/archive artifacts remain at their individually recorded sources;
rebuild from the configured source with authorized signing for a physical test.
The profile must permit the exact expanded group; native code must still verify
its own expected group, existing marker and current app lifetime. The App ID
prefix is not asserted to be a literal Apple Team ID. Custody/history and
Master/Client authority remain separate unfinished production work.
