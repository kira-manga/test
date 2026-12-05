# Bounded Android process startup — 10 November 2026

Clean application source `ecc42c630f4111c006767fea5138d37df769320a` passed
activity launch and the exact same initial PID after five seconds on three
fresh disposable x86_64 emulators. [Run 42747967931](https://github.com/kira-manga/test/actions/runs/42747967931)
used the same signed application APK on API 24, 35 and 37. All three result
records were downloaded and inspected; all four bounded observations are true.

| SDK | Initial / final PID | Artifact |
| --- | --- | --- |
| 24 | 3724 / 3724 | 13732576620 |
| 35 | 3261 / 3261 | 13732945521 |
| 37 | 3050 / 3050 | 13732232788 |

Application SHA-256:
`609b1d8429bab6aa50d55cbfc643f4493ccdb99efa52cbb273b99bb5c0f3108c`
(34,202,286 bytes). Clean application packaging and fatal lint passed: 372 Gradle
tasks, 45 executed. The separately retained artifact manifest says
`working_tree_dirty=false`. The runtime-test APK was installed to preserve the
pair prechecks; **zero instrumentation methods executed** in this startup run.

The script requires `am start -W` success with `Status: ok`, one positive initial
PID and that same PID after five seconds. It retains activity/launch/crash/exit
observations. [Exact observations, input identity and evidence hashes](results.json)
and [installation instructions](../../../docs/pos/INSTALL-AND-TEST.md) identify
the obtainable packages. The auxiliary repository is private.

This is two observations of process startup, not continuous liveness, rendered-UI
qualification, setup, signing/custody qualification, authentication, LAN,
Master/Client, business operation or owner acceptance. The independent
[closed native read](../android-original-ack-acquisition-20261109/README.md)
still has no completed passing method. These results do not supersede that failure.

Static inspection of the same APK found all four declared ABIs and 16 native
libraries. Their ELF LOAD alignment meets the minimum 16,384 bytes for 64-bit and
4,096 bytes for 32-bit. This is header inspection only; that static header check alone establishes no 16 KiB runtime,
RELRO/ZIP-layout or architecture execution. Subsequent bounded executions follow.


## Legacy 32-bit API24 execution

The same clean APK and unchanged runtime-test bytes executed on a fresh **x86**
API24 emulator. The runner now checks the exact requested ABI before installation,
records the complete ABI list and preserves it with the input identity.

- [Native I/O 42750978133](https://github.com/kira-manga/test/actions/runs/42750978133),
  artifact `13733776023`: **3/3 frozen N18/N19/N20 methods passed**, zero failures/skips.
  Actual descriptor identity/content, final-symlink refusal and complete bounded
  directory enumeration were exercised through the existing native adapter.
- [Startup 42750984616](https://github.com/kira-manga/test/actions/runs/42750984616),
  artifact `13734180429`: activity launch and original PID `4028` at both observations
  passed; **zero instrumentation methods** in the startup run.

[Exact legacy inputs, observations and evidence hashes](legacy-x86-results.json).
No APK, frozen method input, assertion or expected value changed. These results
exercise a real 32-bit packaged path, but do not qualify armeabi-v7a, ARM hardware,
original/history/setup/ACK, employee authorization, LAN or financial operations.


## Official 16 KiB emulator profile

The exact APK also executed on the official API35 `google_apis_ps16k` x86_64
image. Both isolated jobs required observed SDK35, ABI x86_64 and shell
`getconf PAGE_SIZE` equal to **16384 before installation**; no image substitution
or compatibility bypass was used.

- [Native I/O 42752034219](https://github.com/kira-manga/test/actions/runs/42752034219),
  artifact `13734425904`: **3/3 unchanged N18/N19/N20 methods passed**, zero failures/skips.
- [Startup 42752039418](https://github.com/kira-manga/test/actions/runs/42752039418),
  artifact `13734466189`: activity launch and exact PID `5412` after five seconds
  passed, zero instrumentation methods in the startup job.

The packaged APK separately passed `zipalign -c -P 16 -v 4` with
`Verification successful`. [Exact profile, inputs, observations and hashes](page16k-results.json).
These are bounded emulator results, not physical ARM/16 KiB-kernel qualification,
proof that every packaged library was loaded, full application compatibility,
original/setup/ACK, employee authorization, LAN, business or owner acceptance.

The same APK subsequently passed both unchanged original-key selectors on each
of these new profiles, including existing-only invocation after observed target
process absence: **4/4 selector executions**. [Separate native-key result and
limits](../android-original-key-slices-20261109/README.md#additional-runtime-profiles--10-november-2026).
The startup observations themselves still execute zero instrumentation methods.

## Native RPC permission-owner source — 10 November 2026

Clean APK `1490aa6125c9ebb366604df67efdc950ed7541de`, SHA-256
`ee24da8d1f0279d052ef79993559fe3330bce0050a4b283c350171c2a9a5aa16`,
passed [run 42759031363](https://github.com/kira-manga/test/actions/runs/42759031363)
on API24/35/37 x86_64. Exact initial/final PIDs: **3986/3986**, **2846/2846** and
**2994/2994**, each after five seconds. **Zero instrumentation methods**; these
are three bounded startup observations. The app adds direct native RPC permission
checks, whose [source/compile/package limits](../android-native-lan-permission-20261110/README.md)
remain separate. Permission denial/revocation and full native/setup/LAN/business
behavior are not qualified. Prior I/O/key/x86/16KiB results remain attached to the
predecessor APK. [New exact inputs and hashes](native-lan-owner-results.json).
