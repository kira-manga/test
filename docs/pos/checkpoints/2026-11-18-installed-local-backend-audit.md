# Installed Local Backend readiness audit — 18 November 2026

> Historical source audit. B1/B2/B5 application integration has since been
> implemented; see the [18-November integration checkpoint](2026-11-18-installed-ui-integration.md)
> for current checks, package status and remaining physical-device work. The
> original audit findings and evidence below are retained unchanged.

## Result and scope

Android, macOS and Windows have real native Master and Client compositions and
setup UI. **The complete installed, UI-driven Local Backend is not ready for all
nine platform combinations.** There are application-composition gaps in addition
to missing installed-platform verification. A packaged service, a compiled screen,
and a successful supporting TCP fixture do not establish an installed UI journey.

This is a source/wiring audit, not a new execution result. Reviewed development
HEAD is `e8354234a481152e9cb69154c080c90a7eed2134` on
`implement/ukkera-pos-local`. Its `apps/pos` tree is identical to the delivered
source `46b89828ea133d9d5f7f802f2fa5546bbe3c31a6`. No application code was changed
and no builds or device tests were launched for this audit.

Use the existing [test installers](../INSTALL-AND-TEST.md). Windows requires the
signed MSIX, not the separate unsigned MSI. macOS has signed ARM64 and Intel DMGs;
the application must be copied to Applications and is not notarized. Development
source and issue ownership remain in `ukkera/kmp-apps`; `kira-manga/test` remains
the existing workflow/artifact repository.

## Status definitions

- **Wired / unverified:** the installed entry point reaches the native service and
  the relevant UI/gateway in source, but the installed journey has not been run.
- **Partial UI:** part of the native capability is exposed; the full requested
  workflow cannot be completed through the installed UI.
- **Blocked:** an identified application wiring component is missing. This is
  implementation work, not merely a pending device test.
- **Verified:** only the precisely described execution below; no wider inference.

No platform has a fully verified installed Master/Client business journey.

## Platform capability matrix

| Capability | Android | macOS | Windows |
|---|---|---|---|
| Create company, branch and first employee | Wired / unverified: shared setup in the app-owned service | Wired / unverified: Master-service console over an owner-only local socket | Setup wired, installed journey unverified; ordinary-user console access restricted, B5 |
| Native authoritative Master, Room database, history and RPC host | Wired / unverified | Wired / unverified | Wired / unverified |
| Master lifecycle | Foreground service, retained original reopen; no boot receiver and `START_NOT_STICKY` | Per-user test LaunchAgent with UI install/remove controls; runs in the logged-in Aqua session | Packaged automatic LocalService Windows service; host startup observed in native runner |
| Prepare a Client and exchange pairing documents | Wired / unverified | Wired / unverified in signed application | Wired / unverified in installed MSIX |
| Discover or enter the approved Master's address | Wired / unverified; Android LAN permission UI | Wired / unverified | Wired / unverified |
| Secure transport, employee login and current Master permissions | Wired / unverified on installed devices | Wired / unverified on installed devices | Wired / unverified on installed devices |
| Ordinary admitted remote business commands and saved-result UI | Wired / unverified | Wired / unverified | Wired / unverified |
| Remote physical payment/refund/supplier journal attachment | **Blocked: B1** | **Blocked: B1** | **Blocked: B1** |
| Full Master employee workspace: device/session administration, company publications and setup closure | Wired to same-device gateway / unverified | **Partial UI: B2** — gateway exists inside service, not the employee UI | **Partial UI: B2** — gateway exists inside service, not the employee UI |
| Live read projections and missed-update catch-up | Wired / unverified on installed devices | Wired / unverified on installed devices | Wired / unverified on installed devices |
| Restart and original-operation recovery | Existing-only paths wired; installed verification pending; remote financial path blocked by B1 | Same; actual OS service/key lifecycle pending | Same; actual OS service/key lifecycle pending |
| Master/Client status display | Own LAN role/state/endpoint; limited monitoring, B3 | Same; full device administration additionally affected by B2 | Same; full device administration additionally affected by B2 |
| Move an existing branch to another Master / promote a paired Client | No exposed handoff flow, B4 | No exposed handoff flow, B4 | No exposed handoff flow, B4 |

Client storage is not a full independent branch replica. The Master owns the
authoritative business database. Clients retain protected credentials, original
intents/results and read-view projections. A disconnected Client is not authorized
to complete new financial work locally.

## Nine requested configurations

Every row requires real installations and remains **unverified**. The existing
Linux supporting process tests do not qualify any row in this table.

| Master | Client | Setup, pairing, login and ordinary commands | Full financial/restart campaign | Tracking |
|---|---|---|---|---|
| Android | Android | Source-wired; installed execution pending | Blocked by B1; installed recovery unverified | [#317](https://github.com/ukkera/kmp-apps/issues/317) |
| Android | macOS | Source-wired; installed execution pending | Blocked by B1; installed recovery unverified | [#316](https://github.com/ukkera/kmp-apps/issues/316) |
| Android | Windows | Source-wired; installed execution pending | Blocked by B1; installed recovery unverified | [#315](https://github.com/ukkera/kmp-apps/issues/315) |
| macOS | Android | Source-wired; B2 limits fresh full business setup/admin | Blocked by B1 and B2; installed recovery unverified | [#312](https://github.com/ukkera/kmp-apps/issues/312) |
| macOS | macOS | Source-wired; B2 limits fresh full business setup/admin | Blocked by B1 and B2; installed recovery unverified | [#311](https://github.com/ukkera/kmp-apps/issues/311) |
| macOS | Windows | Source-wired; B2 limits fresh full business setup/admin | Blocked by B1 and B2; installed recovery unverified | [#310](https://github.com/ukkera/kmp-apps/issues/310) |
| Windows | Android | Setup exists; B5 restricts console access; B2 limits full workspace | Blocked by B1/B2; installed recovery unverified | [#307](https://github.com/ukkera/kmp-apps/issues/307) |
| Windows | macOS | Setup exists; B5 restricts console access; B2 limits full workspace | Blocked by B1/B2; installed recovery unverified | [#306](https://github.com/ukkera/kmp-apps/issues/306) |
| Windows | Windows | Setup exists; B5 restricts console access; B2 limits full workspace | Blocked by B1/B2; installed recovery unverified | [#305](https://github.com/ukkera/kmp-apps/issues/305) |

For each row, Master creation/start, service persistence, discovery/pairing,
connection/authentication, employee permissions, command execution, synchronized
views, disconnection/reconnection, Client restart, Master/device restart, pending
operation recovery and status visibility must all be recorded separately. Their
installed result is currently **not run**, even where source wiring is present.
Same-platform rows require distinct devices/OS installations for remote testing;
a same-device cohost is a separate scenario.

## Concrete gaps and required completion

### B1 — installed Client setup does not attach the remote physical binding

Both real application compositions construct `LocalRemoteBusinessClientConnection`
without its optional `retailPhysicalBinding`:

- Android: `apps/pos/apps/android/src/main/kotlin/com/ukkera/pos/android/AndroidLocalSetupNativeServices.kt:738`.
- Desktop: `apps/pos/adapters/app-gateway/src/jvmMain/kotlin/com/ukkera/pos/app/gateway/setup/DesktopLocalSetupNativeServices.kt:367`.

The default is null in
`adapters/app-gateway/src/commonMain/.../LocalRemoteBusinessClientConnection.kt:20`.
`LocalEndpointBranchGateway.businessAttachment` only obtains a remote physical
actor from that binding (`:393–400`); without it the session exposes
`UnavailableLocalRetailPhysical` (`:792–803`). This blocks new remote physical
recording and the associated physical-original recovery, including the supplier
cash UI. Ordinary cash configuration/non-sale commands use a separate path.

The genuine production factories already exist:
`AndroidPairedDeviceClientCredentials.remotePhysicalBinding` (`:70`) and
`DesktopPairedDeviceClientCredentials.remotePhysicalBinding` (`:116`). The
supporting `LanGenuineProcessEndpoint.kt:339–343` calls the latter explicitly in
payment mode. That fixture composition is not used by installed application setup.

Required work: connect the same retained paired-root/RPC/directory binding in both
application compositions before publishing the business connection; preserve
enrollment versus existing-only recovery, failed acquisition custody and cleanup.
Then test fresh login, reconnect, pending-original reopen and all applicable
payment/refund/supplier/supervisor UI paths on installed platforms. Do not add an
accepting fallback or infer installed success from the helper's passing run.
This is a static composition finding, not a newly executed installed failure.
The corresponding application workstreams remain [Android #55](https://github.com/ukkera/kmp-apps/issues/55),
[Windows Client #239](https://github.com/ukkera/kmp-apps/issues/239) and
[macOS Client #246](https://github.com/ukkera/kmp-apps/issues/246).

### B2 — desktop Master full business/administration gateway stays service-local

`DesktopMasterServiceHost` creates the real Master setup composition. Its cohost
gateway is published on `DesktopMasterSetupNativeServices.localClient`
(`:101–126`, `:203–207`). The desktop entry point instead passes
`DesktopClientComposition.localClient` to the employee runtime (`Main.kt:48–50`).
The Master console renders `LocalSetupScreen`, not the service's employee business
workspace. Its IPC transports setup commands/views/documents.

This separation is intentional process isolation, but it leaves a UI exposure gap:
the desktop employee route is an additional LAN Client. In
`LocalEndpointBranchGateway.kt:769–791`, full administration, native company
publications and setup closure require `business.fullConnection`. The LAN Client
does not have that connection. Employee creation has a separate limited remote
port; that does not install device/session administration or native catalog signing.

Consequences: desktop Master setup/pairing can be attempted through its console,
and a separately paired desktop till can attempt admitted ordinary commands.
However, a fresh desktop Master cannot complete the full UI-only catalog/go-live
and device-management workflow through that employee route. Source-level shared
screens and a service-local gateway do not make those capabilities usable there.

Required work: provide an authenticated, permission-checked service-to-UI route
for the missing Master workflows (or the corresponding explicit protected remote
ports), with correct service-owned credentials/custody/lifecycle. Keep native
signing authority in its genuine owner. Improve Client-only setup presentation:
the shared chooser currently also offers company creation even though
`DesktopLocalSetupNativeServices.openProvisioner/openMaster` refuse that role.
The correct desktop Master entry is the separate Master-service console.
The existing implementation tasks are [Windows #238](https://github.com/ukkera/kmp-apps/issues/238)
and [macOS #245](https://github.com/ukkera/kmp-apps/issues/245); packaging and installed
verification remain separate deliverables.

### B3 — basic status UI exists; complete connection monitoring does not

`LocalSetupLanSection` displays own Host/Client role, listener/selected endpoint,
listening/connecting/connected/unavailable states, discovery candidates and explicit
refresh/reconnect/close controls. `LocalSetupLanView` has no live connected-Client
roster, heartbeat or per-peer connectivity records. The Devices screen displays
admission and retained sessions; it explicitly states that admission does not prove
a live connection (`LocalAdministrationScreen.kt:273–299`). Full administration
on desktop is also affected by B2.

Required work for the requested monitoring experience: expose actual Host peer
connection observations and clear disconnected/reconnecting state, while keeping
them separate from device admission, retained ACTIVE sessions and permissions.
Current status controls are sufficient to attempt basic attachment checks, not to
certify an at-a-glance live M/C1/C2 dashboard.

### B4 — changing the hosting platform is not an existing-branch migration flow

Each platform has a Master implementation. Pairing binds a Client to its exact
approved original Master, branch and keys. Entering another IP does not authorize
a different Master. Retained startup expressly does not change roles
(`LocalSetupCoordinator.kt:954–1029`, `:3849`). No installed UI flow was found to
promote a paired Client or transfer an existing branch's authoritative Master.

Independent fresh test installations can exercise each platform as Master.
Moving the same branch between platforms, or repointing an already-approved Client
to a different Master, needs an explicit supported transition. Do not delete
native data/reuse another Master's keys to simulate this. A safe test-instance
plan is needed before cycling all nine configurations on the same few devices.

### B5 — Windows Master console requires an admitted OS security context

`DesktopSetupWindowsPipe.kt:28` installs the explicit DACL
`D:P(A;;GA;;;SY)(A;;GA;;;BA)(A;;GA;;;OW)`: SYSTEM, Administrators and owner.
The Master host is LocalService; there is no ordinary interactive-user allow entry.
The UI calls `CreateFileW` directly (`:32–35`), and the Master-console route does
not request elevation. Package-family checks run only after a handle opens.

Under normal Windows access-check rules, an ordinary non-elevated UI process
without one of those admitted principals cannot open this pipe. This is a
source-level access restriction, not an observed new installed failure. The
successful automatic service-start probe did not exercise this UI connection.
Installing an MSIX as administrator does not establish the token of a later
ordinary application launch. See Microsoft's [named-pipe access rules](https://learn.microsoft.com/en-us/windows/win32/ipc/named-pipe-security-and-access-rights)
and [token SID access rules](https://learn.microsoft.com/en-us/windows/win32/secauthz/sid-attributes-in-an-access-token).

Required work: define and verify the intended authenticated UI/service access or
privileged setup/elevation journey, retaining peer/package verification and narrow
pipe rights. Do not fix this by granting unrestricted pipe access. This restriction
concerns the local Windows Master console, not Windows-to-remote-Master LAN Client
connections. Ordinary-user and intended privileged installed launches need separate
checks.

## UI test procedure

These are source-derived procedures to execute, not claims that they have passed.
Stop and record the first failed step. Do not substitute backend helpers, SQL
edits, generated fixture data or training screens for a missing installed UI step.

### 1. Prepare the installation and network

1. Install the matching current package from the existing delivery guide. Use
   MSIX on Windows; copy the correct Mac application out of its DMG to Applications.
2. Put devices on the same private LAN. Record each actual interface/IP/CIDR.
   Observe Android local-network permission and desktop OS network prompts. Avoid
   a guest network with peer isolation. A numeric endpoint is the UI fallback if
   discovery fails; it does not bypass pairing.
3. Use distinct synthetic employee accounts for the two Clients, or explicitly
   configure the required concurrent-session/device-move policy. The first-account
   form defaults to one concurrent session and no preselected administrator grants.

### 2. Choose and create the Master

- **Android:** “Set up or inspect the original local branch” → “LIVE production
  setup”. This exercises the real local stack; use synthetic data. The separate
  training compositions are not evidence for this installed live-path campaign.
- **Windows:** “Administer this computer's Master service”. The packaged service
  must be reachable; the Client setup route does not create the Master. B5
  currently restricts ordinary-user console access. Record an unavailable console
  as a blocked step; package/service startup is not proof of successful UI access.
- **macOS:** the same Master-service entry. If the console cannot connect, its
  existing “Install Master service” control registers the per-user test LaunchAgent.

Then, using the shared setup screens:

1. Select “Create a new local company”; enter company, installer and head details,
   choose supported key protection, review and retain the original credentials.
2. Name and issue the branch preparation, then “Prepare only the original target”.
3. “Define the first employee account”; choose exact required permissions and
   session policy, review the installation and supply head/employee credentials.
4. Complete the original acknowledgement if requested. If runtime publication is
   held, use the offered close/verify-original path. Do not recreate the company.
5. “Enroll this original client once”; on later launches reopen the existing
   journals. Missing/uncertain records must remain visible as unresolved.
6. In “Explicit branch LAN attachment”, select an observed private network,
   review interface/address/CIDR/listener port and enable discovery if desired.
   “Start LAN Host on this existing Master”; record the displayed actual endpoint.

On Android, return to “Employee sign-in / existing branch” to reach the original
Master's business workspace and provision the synthetic catalog/configuration and
cash custody needed by the chosen operation. On desktop, B2 currently interrupts
that complete fresh UI-only workflow. The setup console remains usable for its
own supported ceremonies.

### 3. Pair every Client through the UI

1. On the Client, use local setup (Android: the LIVE composition) → “Prepare this
   new device as a pairing target”. Enter the Master's displayed exact
   organization/company/branch UUIDs and a private device name; review and prepare.
2. Acquire the original SDK identity and export identity document **I**.
3. On the Master, “Pair a new target through this original Master”: import I,
   review and create/export challenge **C**.
4. On the Client, import/review C, retain the exact signing intent and export
   possession response **P**.
5. On the Master, import/review P, verify the proof, then open the separate head/
   admission review. “Approve this exact original only”, followed by the distinct
   “Admit this approved original device”. Export the original approval/root.
6. On the Client, import/review the approval/root and confirm the native-verified
   original Master. File exchange is currently part of pairing; discovery alone
   does not pair a device. Repeat with the other Client.

Android uses system document pickers; desktop uses file dialogs bridged into the
service console. The installed cross-platform document exchange remains unverified.

### 4. Connect, sign in and exercise ordinary operations

1. On the Client's LAN section, choose **“Branch business operations”** rather
   than the default **“Authentication only — no business workflow”**.
2. Choose independent device-credential and employee-intent custody actions:
   initialize/enroll for a genuinely new allocation; reopen for existing data;
   recovery only for an actual interrupted original write. Do not reenroll to
   hide an existing pending operation.
3. Select the private network and review the inputs. Discover and explicitly
   select the approved original Master, or use its displayed numeric endpoint.
4. Return to “Employee sign-in / existing branch”; sign in as the enrolled branch
   employee, not the company head. Confirm role, scope and current access.
5. Start with a permitted nonphysical command, such as supplier creation or cash
   configuration, then own-order/stock workflows when genuine catalog and stock
   prerequisites have been configured through the UI. Review/save and submit the
   saved original; observe the result before acknowledging it.
6. Keep both Clients on the same eligible live listing and change it on the
   Master/other authorized Client. Confirm updates without pressing Refresh.
   An active cash-session page does not list drawers; use an eligible safes listing
   for that observation. Check quantity/cost/balance consistency for the chosen flow.
7. Attempt a stale change and an operation without the required permission; verify
   the refusal and unchanged stock/cash, while retaining the actual original ID.

**Current stop point:** do not claim the payment/refund/supplier physical sequence
has passed. B1 must be completed before those installed Client flows can run.
Do not bypass it using a test helper or a newly generated replacement operation.

### 5. Reconnection, restart, pending work and status

For each matrix row, with a second Client observing independently:

1. Disconnect one Client; commit a synthetic change from the other. Observe the
   unavailable state, restore the LAN, use “Reconnect to this approved Master”
   when needed, sign in again and verify missed-update catch-up.
2. Restart the Client app. Verify retained device identity/pairing, existing-only
   journal reopen, fresh employee authentication and exact saved-original lookup.
3. Restart the Master app/service, then the hosting OS/device. Verify the original
   installation, keys, roles and committed data survive; reconnect both Clients.
   Android currently needs application-triggered startup after process/device loss;
   macOS service hosting is tied to the user's login session.
4. After B1 is fixed, interrupt a submitted payment at a defined point, reopen the
   saved original and recover that exact ID. Confirm one financial effect and
   consistent stock/cash on all eligible views. A missing reply is not proof that
   money did not move. Resolve unknown outcomes only through the supported UI.
5. Revoke an employee session/device from the authorized Master administration
   UI and confirm protected work is denied while already committed originals
   remain retained. Desktop execution of this step requires B2.
6. Record each observed connection/state/close result. Own transport state and
   retained admission/session records must not be reported as a live peer roster.

## Existing evidence and its limits

- The exact Android APK installed/launched and retained its PID at five seconds
  on hosted API 24/35/37 and API 35 with 16-KiB pages. No setup/login/LAN/business
  UI flow or instrumentation method was run in those checks.
- Windows native verification installed the signed MSIX, checked packaged identity
  and Client key/journal reopen, and observed the automatic Master service host.
  It did not create a branch through the UI or execute cross-device POS work.
- Both Mac architectures passed native signature/identity/Client-key/journal and
  bounded startup checks. Full installed Master console and business flows were
  not run.
- The reviewed combined backend checkpoint passed supporting stock/cold,
  supplier payment, concurrent cash, session updates and financial restart cases.
  Metadata partition/catch-up/restart and FOOD cases have separate bounded evidence.
  These use Linux SOFTWARE custody and synthetic process compositions, not the
  nine installed combinations. See [combined verification](2026-11-17-combined-runtime-verification.md)
  and [Android startup verification](2026-11-18-android-startup-verification.md).
- The historical intermittent post-partition `NotConnected` cause remains unproven.
  Current supporting reconnect tests pass; no installed-platform recurrence/root
  cause has been established.

## Completion order for practical installed testing

1. Finish B1 in both real application Client compositions; verify original custody,
   publication and cleanup with targeted tests and the existing genuine TCP cases.
2. Finish the missing desktop Master UI exposure in B2; verify fresh UI-only
   catalog/setup/device management without introducing a parallel authority path.
3. Resolve and verify the intended Windows Master-console access in B5 with
   both ordinary-user and intended privileged installed launches.
4. Complete the requested live connection monitoring in B3 and clarify role routes.
5. Establish a supported isolated-instance/role-transition plan for B4. Fresh
   independent Masters and migration of one existing branch are different tests.
6. Refresh installers only after reviewed fixes, using the existing infrastructure;
   then execute all nine installed combinations and the lifecycle/financial checklist.

This audit does not reopen already verified backend fixes or claim that every
backend feature is absent. It identifies the remaining gap between those fixes
and the requested complete, usable installed application journeys. No readiness
or issue-closure claim extends beyond its actual evidence.
