# Retained Master-to-RPC Host handoff — frozen v1.0.0

Every whole case and supporting variant starts **NOT RUN**. This specification
tests SDK resource handoff, not Master appointment/transfer, authorization or
network activation. It follows the
[handoff contract](../../contracts/master-rpc-host-handoff-v1.md), clauses 1–6
(lines 7–31), and
[original DATA contract](../../contracts/master-original-data-v1.md), immutable
original and native-history compatibility (lines 11–47).

Original requirement mapping:

- [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
  §1 lines 14–23: admitted device and employee authority are separate; the
  embedded Master service is not stopped by a client/human context transition.
- [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md),
  §8 lines 163–176: one branch runtime, pinned identities, unchanged authority
  checks and no permissive fallback after a provider/security failure.
- [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md),
  §§3–5 and §9 Q-SEC-01/07/09: separate test layers, explicit direct negative
  boundaries, changed identity/scope refusal and preservation of original DATA.
  These focused cases supplement those engineering gates; they do not complete
  them or any full business scenario.
- [Owner directive](../../requirements/OWNER-DIRECTIVE.md) and
  [device directive](../../requirements/OWNER-DEVICE-VERIFICATION.md): synthetic
  local inputs, independent frozen expectations, genuine production integration
  and separate device/owner evidence. Central work remains held.

## Fixtures and observations

[fixtures-v1.json](fixtures-v1.json) defines requirement-only markers, schedules
and exact counters, **not** application classes, SDK keys or wire schemas:

- `S1`: one actual operational authoritative Master service lifetime.
- `R1`: the exact common Host resource accepted by `S1`; `R2`: a refused second
  resource. Neither is the SDK factory role itself.
- `A1`: the one retained original/SDK acquisition shared by temporary waiters
  `W1`, `W2` and a later `W3`.
- `O1`: a complete genuine synthetic original authenticated by the current
  native record6, matching allocation/branch namespace and retained exact bytes.
- `F1`: the exact official Host role actually returned by reconstruction of
  `O1`. Factory invocation without a returned/closed role is not proof of cleanup.

`O1` is a prerequisite, not a literal fabricated PeerId/key/QR. Its exact original
AppId, PeerId, fingerprint, canonical QR and acquired name are captured and
retained before comparison. The expected AppId is independently derived from
its canonical original branch scope; reconstruction uses **the retained name**,
not a new/default/replacement label. Complete allocation/descriptor/original
bytes remain unchanged. Decoded/candidate DATA and legacy absence do not prove
native provenance or absence of a prior initial/partial Kit.
It must already exist at this handoff; an initial/partial Kit created inside
`S1` cannot be used to manufacture the positive fixture for the same lifetime.
No genuine `O1` is provided by these requirements-only inputs. Its native
variants are NOT RUN pending a separate executor's valid prerequisite binding;
this is not a claim about whether a production environment can supply one.

Use explicit admission/completion gates, not elapsed sleeps. A counter means an
observed invocation/effect at the stated layer, not an inferred native effect.
`x ≺ y` means event `x` must complete before `y` may begin. If an exact returned
role or actual close cannot be observed, record the native variant unverified;
never replace that observation with a stopped flag or null handle.

## Frozen cases

| ID; layer; original gate; handoff lines | Inputs/actions | Exact observable expectations |
| --- | --- | --- |
| **MHH-01**; common controlled L1 supporting; actual service L2/L3; Q-SEC-01/09; 7–9 | In `S1`, accept `R1`, then admit `W1` and hold original read. Attempt retention of `R2` both before and during `A1`; repeat after `A1` terminates while the same `S1` remains alive. Inspect the retained resource and later teardown target. | Accepted retention count is **1**. `R1 retained ≺ first asynchronous original read` and `R1 retained ≺ first factory construction`. Every second retention refuses; replacement count **0**, new acquisition due to duplicate retention **0**. `S1` still owns/drains exact `R1`, never `R2`; failure, cancellation or a finished acquisition does not create another retention slot in the same lifetime. |
| **MHH-02**; portable missing/unknown supporting L1; actual existing-only native L2/L5; Q-SEC-01/07/09; 10–14 | Exercise the eligibility matrix below. Independently include a prior initial/partial native Kit whose public handle is now null, and an uncertain prior creation. Attempt existing-only recovery, then explicitly repeat once. | Every ineligible row refuses with **0** fresh original capture/repair/substitution, **0** new initial/partial Kit creation and **0** factory reconstruction calls. No original mutation, namespace rewrite, authenticated-history repair/replacement or replacement acquisition. Native ownership must independently prove no prior initial/partial Kit in this operational lifetime; a null handle or missing legacy original is not that proof. Eligible `O1` permits only the exact reconstruction subject to current lifetime guards; it supplies no authority. |
| **MHH-03**; genuine native reconstruction L2/L3/L5; Q-SEC-01/09; 15–23 | With genuine `O1`, no prior initial/partial Kit and current native/application lifetime, yield SDK ownership and obtain `F1`. Inspect the actual reconstructed public identity and acquired name; inspect authoritative Master/Room/history/key/namespace/lease state before and after yield and a client facade close. | Successful exact reconstruction has original-read count **1**, official factory-construction count **1**, and one underlying returned `F1`. Every public SDK identity value and retained acquired name equals `O1` exactly. The original allocation, descriptor and bytes stay exact. Yield/client facade close invokes **0** authoritative Master close/retire, Room/history close, authoritative native custody/key release, namespace change or lease retirement effects. Factory-role cleanup is separate from those Master resources. Networking/start calls **0**; new device/employee/business authority **0**. A facade cannot terminate the authoritative Master. Controlled candidate DATA is not a positive `O1/F1` result. |
| **MHH-04**; common sharing/failure supporting L1; genuine construction/current-lifetime L2/L5; Q-SEC-01/09; 19–23 | Admit concurrent `W1/W2`; hold original read and then construction. Repeat with lost waiter delivery and with read/construction failure. Independently make native registration or retained application lifetime stale (a) after read/before construction and (b) after construction admission/before publication. Add `W3` after failure/lost delivery. | All waiters share **one `A1`**: original read count **1**, factory construction count at most **1**, replacement acquisition **0**. Genuine successful waiters observe the same underlying returned `F1` and original values, not independently reconstructed roles. Stale-before-construction yields factory calls **0** and publication **0**. Stale-before-publication yields publication **0**; any returned `F1` remains owned for exact cleanup, never discarded/replaced. Failure/lost delivery/later waiter cannot reread/reconstruct as a replacement. Unknown constructor outcome remains unavailable and retained. |
| **MHH-05**; portable cancellation/failure supporting L1; genuine SDK/delivery variants L2/L5; Q-SEC-01/09; 19–27 | Cancel temporary `W1` after original work is admitted while `W2` remains. Repeat with only `W1`, then add `W3`. Separately cancel during admitted construction and after `F1` returns but before waiter delivery. Release the held work to its genuine result or an explicit missing/read-failure result. | Cancellation affects only the waiter: admitted original/SDK cancellation count **0**, replacement acquisitions **0**. `W2/W3` share the same `A1`; original read count **1**, construction at most **1**. Work is not abandoned because no temporary waiter is present. A returned-but-undelivered `F1` stays retained for exact close; no identity or resource leak is justified by lost delivery. A missing/read-failure controlled result can prove continued admitted work only, not actual SDK construction/custody. |
| **MHH-06**; controlled missing/read-drain supporting L1; genuine factory close L2/L5; Q-SEC-01/09; 24–27 | Close `R1` while original read is held, while construction is admitted, and after `F1` returns before delivery. Attempt another waiter/publication after close; explicitly repeat close. Hold `F1` actual close completion. Independently return a stopped flag while actual close is pending; inject constructor uncertainty and failed/unknown actual close. | Close denies further publication and drains the **same `A1`**; publication after close **0**, replacement acquisition **0**. Any returned role is exact `F1`; other-role substitution/close **0**. Host-close completion cannot precede `F1 actual close completion`. A stopped report/null handle does not satisfy this gate. Constructor/close uncertainty stays retained/unavailable; no successful-cleanup claim, reset or fresh reconstruction. Closing `R1` alone does not close/retire the authoritative `S1` or release its native/Room/key/lease resources. Repeated close does not create a new acquisition; the contract does not prescribe the number of idempotent close invocations. |
| **MHH-07**; controlled resource-order negative supporting L1; actual service/native/Room teardown L2/L5; Q-SEC-01/09; 28–31 | Teardown `S1` with exact retained `R1` while original read or construction is held. Observe installation-slot/native-Room-loan ownership when Host drain runs. Hold `F1` actual close, attempt new work and observe native-participant close/release. Repeat with failed/unknown Host cleanup; separately close a client facade without requesting `S1` teardown. | `deny new work ≺ drain exact R1`. Drain occurs **outside both installation slot and native/Room loan**; it cannot hold either while waiting for work that needs them. `F1 actual close completion ≺ first native participant close/ownership release`. While Host cleanup is pending, failed or unknown: native participant close/release count **0** and no successful teardown claim. Exact `R1`, not a replacement, is drained. Client facade close alone invokes **0** authoritative Master teardown/native release. Controlled slot/loan/callback markers prove only their route; real service-slot/lender/native release requires production evidence. |

### MHH-02 existing-only eligibility matrix

| Current original/history | Allocation/namespace | Native prior initial/partial Kit fact | Eligible for exact reconstruction |
| --- | --- | --- | --- |
| Genuine authenticated record6 `O1` | both exact | independently proven none | yes, current lifetime guards still required |
| Missing original | otherwise matching | any | no |
| Legacy revision 2, 3, 4 or 5 without original | otherwise matching | even claimed none | no |
| Candidate/decoded unauthenticated record6 | matching DATA | even claimed none | no native provenance |
| Authenticated record6 | allocation mismatch | proven none | no |
| Authenticated record6 | branch AppId mismatch | proven none | no |
| Read/authentication/original outcome uncertain | any | any | no |
| Otherwise valid authenticated record6 | exact | prior initial/partial Kit created, handle now null | no |
| Otherwise valid authenticated record6 | exact | prior initial/partial creation uncertain | no |

### Portable supporting variants are not whole native cases

The bounded supporting IDs in the fixture use explicit **missing/legacy/failed
original** providers, read/cancellation gates, controlled lifetime flags or a
retained non-SDK close marker. They can check zero construction, single admitted
read, continuation after waiter cancellation, no publication and callback/drain
ordering. They cannot manufacture a positive authenticated `O1` or returned
official `F1`, prove actual factory close, operational no-initial-Kit, real
installation-slot/native-loan behavior, key custody, persistence or restart.
Keep support-only results separate; no whole-case PASS follows from them.

## Platforms, failures and unresolved prerequisites

Whole native cases require genuine synthetic `O1`, actual operational `S1/R1`,
current authenticated native registration and production factory/close/readback
observations. Record actual source/artifact revision, platform/minimum OS,
prerequisites, unchanged steps, actual effects and limitations. Windows, macOS,
Android, iPhone and iPad retain their applicable obligations. Installed Android
API24 and API31+ are separate contract profiles, not inferred from JVM checks.

Controlled cases need no network. Applicable native profiles preserve refusal
and exact identity with WAN/standby unavailable (N1/N2); N4 repeats/lost waiter
delivery never create a replacement; N5 cancellation, teardown and real lifecycle
restart remain distinct. No networking is started by this handoff. Genuine
non-device production integration remains #59; installed/device runs remain #63.
This focused specification does not waive required acceptance/admission/LAN or
restart verification elsewhere.

Unresolved requirements-only/native prerequisites: complete approved record6
authentication/allocation/descriptor/original fixture binding and public identity
codec; independent no-initial/partial-Kit lifetime evidence; current-registration
and retained-lifetime observations; exact returned factory-role actual-close
evidence; actual installation-slot/native-Room-loan release observations; public
typed failure names and any bounded cleanup/reconciliation remedy. Missing facts
block only dependent variants; do not invent permissive originals, infer cleanup
from a stopped flag, retry replacement work or release uncertain ownership.

[freeze-v1.json](freeze-v1.json) binds this README, fixture, source contracts and
expectations before execution. Preserve earlier identity/DATA/namespace freezes
unchanged. A correction requires a separately versioned requirements-derived
rationale and retains all old inputs/assertions/outcomes. Specification checks
are not application/native test results.
