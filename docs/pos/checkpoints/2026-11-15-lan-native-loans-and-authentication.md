# LAN native loans and authentication checkpoint

15 November 2026. **LAN Development Complete and Owner Acceptance Complete have
not been reached.** #83 and unrelated feature work remain paused through required
LAN verification and the owner's final device testing. See #49, #50 and #59.

## Source and review

The authorized branch is `implement/ukkera-pos-local`. The business base remains
`91fd8c2e`; the earlier desktop pairing correction is `4e137d2f`.

| Commit | Bounded change |
|---|---|
| `107f25d7` | Queue native admission reads and SDK peer registration before actual native admission; retain the original pairing bridge and its actual owner. |
| `a5f617a3` | Bounded successful P-256 verdict reuse for exact immutable cryptographic inputs. No current identity, admission, history, permission or native availability is cached. |
| `c6e3b4ae` | Authentication waits use the official SDK's 30-second maximum; diagnostics contain fixed stages and bounded static source locations. |
| `f251b0b3` | Fresh random possession challenges bypass deterministic verdict retention. A synchronous native primitive retains actual preflight/postflight possession checks while avoiding redundant nested proofs of the same original key. |
| `add4fc6b` | Actual committed native settlement publishes memory-only admission wake hints. Every notification still requires a complete fresh native census. A successor read joins the actual prior worker after acquiring its released serial slot. |
| `1cf3accb` | Security service entry checks the actual caller's inherited native Room context; another independent request's active frame is not re-entry. The real writer still serializes transactions. |
| `ad18d6c4` | Disable JVM perf telemetry in an existing exact-output child probe, preserving its original assertions, fault/resource limits and required witness. |
| Native admission correction in this checkpoint | Coordinate the exact original password hasher with the same writer/native owner outside Room; queue all native principal-factory calls before the unchanged single-capacity verifier. |

The broader LAN business, coherent read-view, original-session recovery, discovery,
Host refresh and distributed physical sources remain a mixed working tree. The
checks below cover that tree; the listed Git head alone does not reproduce it.
Review is source review by the implementer/integrator, not an independent review.
Persisted/wire formats and frozen expectations were not changed by these fixes.

The Host observer originally collected Room's invalidation tracker outside a
watched native database loan. Room3's observer registration performs SQL trigger
work, so this was an invalid protected-database access path. The replacement
observer uses only an in-memory generation on the same actual Room owner, emitted
after outer SQL and native COMMITTED settlement when an admission image
participated. Initial replay covers startup; conflated hints reread the complete
current census. A hint supplies neither membership nor authority.

## Actual verification

| Check | Actual result and limit |
|---|---|
| Selected native/security methods | 41 methods in eight suites passed; zero failures, errors or skips. Separate execution from the affected regression batch below. |
| Whole local-RPC JVM suite | 208 methods in 26 suites passed after the loan fix; zero failures, errors or skips. |
| Selected catalog/setup methods | 32 methods in four suites passed after the loan fix; zero failures, errors or skips. |
| Selected gateway/setup/lifecycle methods | 22 methods in five suites passed after the loan fix; zero failures, errors or skips. |
| Selected database access/current-authorization/concurrency/lifetime methods | 52 methods in four suites passed with zero failures, errors or skips after the caller-context correction. |
| Existing launch-record/lifecycle methods on cold-role source | 70 methods in three suites passed with zero failures, errors or skips. These older cases do not qualify the new LAN role hint, automatic Client startup or cold network reconnection. |
| Desktop application Kotlin compilation | Passed on the mixed LAN tree. No native installer or installed behavior is established. |
| Android LocalTesting Kotlin compilation | Passed on the mixed LAN tree. This is not APK assembly, installation or native-device acceptance. |
| Latest selected database/authentication/access/retirement/approval regression | 110 methods in 11 suites passed, zero failures/errors/skips. The earlier 65-method selection also passed; these overlap and must not be added. |
| Genuine three-process supporting runs after native admission correction | **Failed later:** both Clients completed sign-in and CURRENT. Simultaneous protected reads then failed: first with `DeadlineExceeded`, then a phase-labelled `TYPED_READ` / `Unauthorized`. Neither Client completed all reads/snapshots. No business/sync/confirmed-close pass. |
| Complete frozen LAN campaigns | 68 v1 and 44 supplemental v2 cases remain unexecuted as complete cases. No full-case pass is inferred from supporting coverage. |
| Real-device acceptance | Not run. Linux software-key/file stand-ins do not qualify Android, Windows or macOS native behavior. |

The earlier selections contain **355 distinct methods across separate invocations**.
The newer 110-method selection overlaps those checks and is reported separately;
no additive total or full application regression is claimed. The genuine
fixture uses three independent JVMs and Linux network namespaces, a private LAN
bridge, actual production company/head/setup/ACK ceremonies, persistent software
keys, original native device admission/import, official SDK identities and TCP.
It uses synthetic businesses and does not contact central services.

The pre-fix startup attempt exited without a normal Master exception report or a
recorded child exit status. Native process exclusion is a possible explanation,
not a retrospectively proved one. After replacing the unsafe observer, the next
run reached the listener, but still failed during result authentication. Original
history independently showed both sign-ins committed. A timeout therefore remains
an uncertain outcome; it cannot authorize a new transaction identity or deletion.

One bounded current-source profile reproduced that authentication failure. It
also identified unnecessary account-name lookups in the Linux fixture's `unix:*`
metadata reads. The fixture now requests all eight fields used by its unchanged
stamp checks, including actual numeric ownership and file identity, without name
resolution or cached facts. A mechanical old/new-selector comparison on 147
retained paths found equal values for every checked field. This is harness
equivalence evidence, not an application or platform pass. The changed-condition
run passed all 41 selected security methods with zero failures/errors/skips, but
the process attempt still failed with the authentication timeout.

Source review also found a separate concurrency defect: a security service entry
checked the owner's global active Room frame, which can belong to another
independent request. The committed correction uses the native worker's actual
inherited Room-context check instead. The real writer still serializes every
transaction, and nested native loans remain rejected. The 41 selected security
methods passed again, and the 52 database methods subsequently passed. Desktop
and Android application Kotlin compilation passed. The next genuine process run
still failed: Client 2 signed in first and timed out, while Client 1 completed
sign-in/CURRENT. Both sign-ins committed. The correction therefore does not
resolve the whole timeout.

One intermediate database run retained a failure in an exact-output cleanup
probe: its child exited successfully with the required witness, but HotSpot also
printed a full temporary-filesystem perf-memory warning. Adding only
`-XX:-UsePerfData` to that child's explicit JVM resource options removed this
unrelated diagnostic. The unchanged test then passed in the 52-method run. The
earlier failure remains preserved and is reported separately.

Existing-only cold LAN role reopening is being integrated in the broader working
tree. Separate non-secret startup hints bind the original native installation or
paired Master selection; they never enroll missing journals, supply identity,
restore employee login or replay business operations. Master RUN/STOP v1 remains
unchanged. Desktop and Android LocalTesting Kotlin compilation passed on this
source. The existing 52 database methods and 70 launch/lifecycle methods passed
again with zero failures/errors/skips. New LAN startup behavior remains
unqualified by those older cases.

Opt-in fixed-stage verification diagnostics narrowed the next genuine process
failure to protected native-fact reading. The storage boundary converts an
originating writer/cleanup exception into `RoomLocalStorageUncertain` before
result authorization. Both sign-ins still committed, and one Client completed
sign-in/CURRENT while the first timed out. A subsequent bounded observation caught
`SelfOwnedFailureV1` at the existing `AndroidOwnedInstallationWork.runRoom` BUSY
admission guard, before Room work starts. This proves contention with another
original native operation; the precise competing invocation was not recorded.
Source review found password derivation uses that same native worker outside the
writer/publication mutex. The correction coordinates the exact original hasher
through that same owner without acquiring Room. Once admitted, cancellation waits
for actual native completion before releasing the mutex; input passwords clear
on every path. It does not retry sign-in or relax the native admission guard or
current authority. Latency
alone is not a proved explanation. An intermediate cleanup-probe failure caused
by unconditional diagnostic output is preserved.
Those new diagnostics are now disabled by default and enabled only for the
bounded investigation; the unchanged exact-output test passes again.

A subsequent run passed 65 existing database methods but caught the raw access
verifier's capacity refusal. Native composition now adds one owner-scoped bounded
queue shared by every call through that principal factory. Waiting owns neither
Room nor a verified identity. Inherited native Room entry is rejected before
waiting; cancellation and owner mode are checked after admission. The same raw
verifier retains its capacity and fresh peer/protected facts/environment checks.
Non-native composition, final transaction/delivery authority, schema and wire
formats remain unchanged.

After both corrections, 110 selected methods in 11 suites and desktop/Android
LocalTesting Kotlin compilation passed. Both genuine Clients then completed
sign-in and CURRENT. The next failure occurs after simultaneous reads start,
not during login. Original history contains both committed session issues and
verified intent/chunk digests, with no outstanding native write/capture frames.
A bounded follow-up profile labels the failing call `TYPED_READ` / `Unauthorized`.
It shows active native verification, but does not prove that latency alone caused
the refusal. Failure-only read-boundary diagnostics are under investigation;
requests, assertions, original identities and deadlines remain unchanged.

## Remaining development and delivery

Resolve the genuine simultaneous protected-read failure before claiming
concurrent business or automatic synchronization success. Complete production
physical Host routes, typed financial disclosure/continuation, unknown-result
recovery, bounded retirement, cold LAN role reopening and the remaining remote
workflow paths. Required failed/unbound automation stays in development scope.

The [manual organizer](../manual-testing/LAN-TESTING.md) prepares the unchanged
112 LAN cases as 290 per-variant result rows and includes all original business,
resilience and platform material. Installer identity/checksums and actual results
remain separate. Current Android assembly remains pending. Actual macOS/Windows packaging
preflights refused on Linux because the respective native host is required;
no native installer or installed behavior is qualified by this checkpoint.

[#88 remains open](2026-11-15-lan-retention-investigation.md). Its original frozen
counter failure is preserved; the separately observed reply-retention lifecycle
does not silently replace it. Complete versioned retention suites and genuine
production acceptance remain unfinished. Device and owner execution remain
tracked separately in #63/#61.
