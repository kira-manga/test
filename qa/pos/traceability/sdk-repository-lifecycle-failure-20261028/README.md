# SDK private repository lifecycle failure — 28 October 2026

**FAIL_PREPARATION_NOT_QUALIFICATION.** #48 / #16 remain open.

Actual producer `fd2555d3349448aa920e310851aea5c0`, recipe
`61dbf3d154db562f5e3e350d9de4baae11eed785c6b940cbd743e9fc1da7e427`,
exited 1 at `assembleUkkeraPosCompileRepository`: the `Sync.doFirst` guard refused
an existing destination. Gradle reports **3m 3s, 156 tasks executed** (including the
failed task). The prior Apple metadata error was not the failure in this attempt.

The actual destination is an empty directory. Read-only disassembly of the actual
Gradle 9.7 `PreCreateOutputParentsStep` shows output-directory creation before task
actions; the existence-only guard ran too late. The correction must still refuse
pre-existing output/replays, but check before Gradle output creation and reject
nonempty/aliased output before copying. A new source operation needs separate review.

[Exact command/raw evidence hashes, source identity and limits](EVIDENCE.json).
Raw logs/observer files remain local, not committed. No consumed operation is replayed
or cleared. No SDK receipts, new APK, native/RPC acceptance or Issue closure.
Central implementation and verification remain held.
