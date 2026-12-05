# Native security admission and cancellation

15 November 2026. Bounded correction for #49/#50/#59, on
`implement/ukkera-pos-local` after `ad18d6c4`. Complete LAN development and owner
acceptance remain open.

The exact original password hasher now shares its native owner's admission lock
with protected database work. Password derivation remains outside Room. All
authentication, credential/account administration, approval and initialization
services created by that security root use the same wrapper; input passwords
clear on every exit. Original dependency identity is checked before wrapping.

The same native owner also provides one bounded queue for principal verification.
Queued requests hold neither a Room connection nor a verified identity. Inherited
Room entry is refused before waiting; cancellation and owner state are checked
again after admission. The original verifier retains its capacity and freshly
reads bearer, physical peer, protected issuance, account, credential, admission,
environment and expiry facts. No verified principal or grant is cached.

Once native password or verification work is admitted, caller cancellation waits
for its actual completion and cleanup before releasing the slot. The original
caller is checked before a result can escape. A cancelled SDK callback therefore
cannot abandon an active native loan or receive a verified identity. Native
watchdogs, SDK deadlines, final transaction authorization and disclosure checks
are unchanged. Non-native composition keeps its original providers.

Source review by the implementer checked shared ownership, lock order, cancelled
waiters, input cleanup and result withholding. This is **not independent review**.
No schema, persisted/wire format, command identity or frozen expectation changed.

The final pre-integration selection passed **110 database methods in 11 suites**
and **208 RPC methods in 26 suites**, zero failures/errors/skips. Desktop and
Android LocalTesting Kotlin compilation passed. Commands used the ordinary POS
Gradle wrapper, selected authentication/access/retirement/approval tests,
`:adapters:local-rpc:jvmTest`, `:apps:desktop:compileKotlin` and
`:apps:android:compileLocalTestingKotlin`.

Those checks ran on the broader mixed LAN working tree, including the pending
read-path correction; the Git commit alone does not reproduce the entire tested
application. Earlier test counts overlap and are not additive. No clean full-app
regression, package or installed-platform pass is claimed.

The latest genuine three-process TCP run completed both original device
admissions, both sign-ins and both CURRENT checks, then **failed at simultaneous
protected reads with a request deadline**. The previous callback-cancellation
native-retirement exception did not recur in that run, but this does not prove
all cancellation schedules. Both committed sign-ins and the failed run's native
originals remain preserved; no outstanding native write/capture frames were found
by the subsequent read-only inspection.

The next read-path correction remains separate working-tree work. Complete
business operations, automatic cross-device updates, reconnect/restart,
physical routes, unchanged frozen LAN campaigns, native builds and owner device
acceptance remain required. Linux software-key/file support does not qualify
Android, Windows or macOS native behavior. #83 and unrelated features stay paused.
