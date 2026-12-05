# Android API 24 compatibility cases — version 1

Status: **independent specification FROZEN v1; NOT RUN**. Source labels and
layer limits are defined in [README.md](README.md); fixed synthetic inputs are in
[fixtures-v1.json](fixtures-v1.json). Binding IDs below refer to
[binding-gaps-v1.md](binding-gaps-v1.md).

## Observable outcomes and shared assertions

`ALLOW` means only that the originally requested protection policy is established
under all current required context checks. `REFUSE` means an explicit safe reason
and no authorized protected operation. `UNRESOLVED` is an explicitly unproved or
storage-uncertain outcome; it is never an invented success or confirmed rollback.
These are behavior categories, not prescribed method names or enum ordinals.

Capture `S0` before each negative/reopen case: original public device identity,
logical key coordinates and aliases, original evidence, protected record
identities/revisions/ciphertext, branch/master epoch, operation results, stock,
cash, entitlements and audit/outbox links. Compare independent durable views
afterward. Never record private key bytes, passwords, verifier plaintext or bearer
secrets in a public result.

Assertion `Z` applies to refusals unless the case explicitly permits an effect:
no replacement identity/key, no policy substitution, no authorized signature,
plaintext disclosure, session/approval issuance, money/stock/entitlement movement,
fresh master appointment or deletion/reset of existing state. A bounded safe
denial audit may be appended; it cannot become a success event. Wrong-credential
cases deliberately retain the specified throttle reservation/completion effects.

Each common case uses synthetic observations and fixtures only and has no native
qualification claim. Native cases require actual current Android observations;
passing a fabricated capability value is only common-policy evidence. A required
fault seam must preserve the production boundary being tested. If unavailable,
mark its variant BLOCKED with the binding ID instead of substituting a provider,
database, verifier or business service.

## Bounded common-policy/domain suite

### AC24-C01 — requested protection and truthful hardware classification

- **Layer:** L1 common policy. **Fixtures:** F-CONTEXT; every observation E-SW,
  E-HU, E-TEE, E-SB, E-H-UNKNOWN and E-CORE-UNAVAILABLE.
- **Variants/actions:** For each observation independently request P-OS, P-HW and
  P-SB, then repeat with API labels R24, R28 and R31 while retaining identical
  evidence. Stable suffixes are `<observation>-<policy>-<runtime>`.
- **Exact expected:** The fixture table is the oracle: software permits only
  P-OS; proven unclassified hardware permits P-OS/P-HW; proven TEE permits
  P-OS/P-HW; proven StrongBox permits all three; unproved hardware with proven
  OS/nonexportability permits only P-OS; unproved core protection permits none.
  Changing the API label cannot change any decision. E-HU remains unclassified,
  never TEE/StrongBox. E-H-UNKNOWN remains unproved, never software or hardware
  by assumption. Refusals satisfy Z and name the unsatisfied requested guarantee.
- **Anchors:** A bullets 2–4, 7; T §7.2; Q-SEC-10. **Bindings:** B01, B02.

### AC24-C02 — optional evidence absence versus malformed required evidence

- **Layer:** L1 common policy. **Fixture:** a valid E-HU/E-SW observation with
  independently established core OS/nonexportability and current context.
- **Actions:** Independently make exact-kind discovery unavailable; hardware
  proof unavailable; core provider observation unavailable; or supply a malformed
  observation. Malformed suffixes: contradictory software plus secure-hardware
  proof, StrongBox plus no hardware proof, missing key identity, a different alias,
  wrong current UID/application, exportable key, unsupported evidence value,
  invalid required flag and stale evidence from another key incarnation.
- **Exact expected:** Optional exact-kind absence preserves the valid P-OS/P-HW
  decision where their own guarantee is independently proved. Hardware-proof
  absence permits P-OS only when its own proof remains valid. Missing required
  core evidence or any contradictory/binding-invalid observation refuses or
  explicitly leaves the operation unresolved, with Z. No malformed input is
  normalized into software/TEE/StrongBox success or a fresh zero-state fixture.
- **Anchors:** A bullets 2–4, 7; H protected record compatibility; Q-SEC-07/10.
  **Bindings:** B02, B04.

### AC24-C03 — StrongBox refusal has no fallback policy or replacement

- **Layer:** L1 common policy. **Fixtures:** F-KEY-FRESH and F-KEY-EXISTING.
- **Variants/actions:** Request P-SB with its facility unavailable; facility
  present but device support absent; requested native generation expressly
  refused/unavailable; or successful generation followed by E-HU/E-TEE/E-SW.
  Repeat the same original request identity after an uncertain result.
- **Exact expected:** No variant returns P-SB success. Existing aliases/records
  are not replaced, removed or re-enrolled. P-OS/P-HW fallback generation count is
  exactly zero, and accepted fallback policy count is zero. An original P-SB-only
  generation attempt may fail or remain unproved; no unproved candidate becomes
  an active identity. Retry resolves that original attempt and never silently
  creates a replacement or weaker enrollment. Reason identifies StrongBox as
  unavailable, refused or unproved, rather than claiming generic hardware suffices.
- **Anchors:** A bullets 2–4, 6–7; Q-SEC-01/10; Q-DB-02. **Bindings:** B01–B04.

### AC24-C04 — current context is required at every protected boundary

- **Layer:** L1 common policy. **Fixture:** E-SW under P-OS, valid F-CONTEXT.
- **Actions:** Independently set OS user locked; application identity different;
  actual UID different from expected UID; production policy disallows debugging
  while actual application is debuggable; or security-relevant required context
  information unavailable/invalid. Attempt startup, existing-key sign and protected
  record open. Valid control uses the actual expected context and unlocked user.
- **Exact expected:** Each invalid/currently unproved variant satisfies Z and
  names the relevant boundary. The valid control permits the same requested P-OS.
  A supplied application/UID scalar or earlier valid observation cannot override
  current actual context. Unlocking permits a fresh current evaluation of existing
  state; it never creates new keys/accounts. This case does not introduce a product
  exception allowing a debug build; the explicit fixture policy forbids it.
- **Anchors:** A bullets 4–5; T §§4, 7.2; Q-SEC-01/08/10. **Bindings:** B01–B04.

### AC24-C05 — existing key/record failure is explicit, never replacement

- **Layer:** L1 common policy. **Fixture:** F-KEY-EXISTING plus F-RECORDS and S0.
- **Actions:** Open with the same requested policy and valid current evidence;
  independently substitute a missing alias, another key/role, incompatible key
  parameters, unusable key, corrupt envelope, wrong schema, or unsupported profile.
  Also request P-SB for an original key currently evidenced only as E-HU/E-TEE.
- **Exact expected:** The valid control uses the original identity/key coordinates
  and records. Each failure is explicit REFUSE/UNRESOLVED with Z; unchanged original
  valid aliases, record bytes and historical evidence remain retained. No reset,
  replacement key, profile-ordinal remapping or policy relaxation is an outcome.
- **Anchors:** A bullets 3–4, 6; H protected record compatibility; B §§3, 8;
  Q-DB-02/10, Q-RES-13. **Bindings:** B03, B05, B06.

### AC24-C06 — richer current evidence preserves original uncertainty

- **Layer:** L1 common policy. **Fixture:** F-KEY-LEGACY-HW originally E-HU on R24.
- **Actions:** Reopen the identical key after a supported upgrade with current
  E-TEE; separately current E-SB; separately current E-HU, E-SW or unavailable
  core evidence. Request the same original P-HW; use P-OS and P-SB as separate
  explicitly requested controls.
- **Exact expected:** Original observation remains E-HU on its original epoch of
  observation. E-TEE/E-SB may be recorded as richer *current* evidence for the same
  key, never as its invented original hardware kind. Current E-HU/TEE/SB permits
  the unchanged P-HW; current E-SW refuses P-HW but can satisfy an explicitly
  requested P-OS; unproved core evidence permits neither. An explicitly requested
  P-SB succeeds only with current E-SB and all other current guarantees proved.
  Public identity/key coordinates/records are unchanged; refusal never switches
  the running request to another policy. This is a policy oracle, not an executed
  OS-upgrade claim.
- **Anchors:** A bullets 2–4, 6–7; H protected record compatibility; Q-DB-02;
  S REL-08. **Bindings:** B02, B05, B06, B09.

### AC24-C07 — wire profiles, budgets and AAD keep original boundaries

- **Layer:** L1 common record-contract validation. **Fixture:** all ten F-RECORDS
  profiles, each explicit wire identity, schema 1 and original key coordinates.
- **Actions:** Select profiles by wire identity with their presentation order
  permuted. At the bounded-payload contract use one byte, exact maximum and maximum
  plus one, plus zero bytes. Substitute each listed AAD-bound field individually;
  throttle variants exchange `account` with the named device dimension. Unknown
  profile and unsupported envelope/schema are separate variants.
- **Exact expected:** Selection retains the same ten wire identities and budgets,
  independently of enumeration order. For structurally valid payloads, one byte
  and exact maximum are permitted; zero/excess are rejected without truncation or
  write. The envelope remains format/schema 1, AES-256-GCM, 12-byte nonce/16-byte
  tag. Every cross-key/profile/scope/identity/dimension/revision substitution fails
  to open and leaves original stored bytes unchanged. Unavailable codecs are a
  binding gap, not permission to pass arbitrary bytes as valid account records.
- **Anchors:** H protected record compatibility; A bullets 4, 6; B §§2–3;
  Q-DB-02, Q-SEC-07/10. **Bindings:** B05, B06.

### AC24-C08 — independently calculated durable guessing limits

- **Layer:** L1 credential-attempt behavior. **Fixture:** F-AUTH, active enabled
  employee/admitted client and controlled suspend-inclusive elapsed clock.
- **Actions:** Reserve/verify/complete five genuine nonmatches at the exact fixture
  schedule. Probe at each next-allowed timestamp minus one millisecond and exactly
  at that timestamp. After failure 2, reopen and move to admitted client 2; keep
  the same account protection. Separately supply verifier-unavailable, expire an
  outstanding attempt at 5,000 ms, and cancel before versus after reservation.
- **Exact expected:** Delays are exactly 0, 2,000, 4,000, 8,000 and 8,000 ms.
  The four delayed deadlines are 102000, 106000, 114000 and 122000; all minus-one
  probes deny without verifier guessing. Both applicable bucket dimensions commit
  atomically, and switching devices cannot clear the account delay. Verifier
  unavailability is not a match/wrong-password fact and imposes at least 2,000 ms.
  Expiration/interruption is not a free guess. Before-reservation cancellation has
  no effect; after-reservation cancellation retains the durable original attempt
  and cannot issue another session or fresh duplicate attempt. A later genuine
  permitted match clears failed-attempt delay through the same completion boundary.
- **Anchors:** H credential-attempt boundary and throttle policy/clocks; O §2;
  B §4.2; Q-SEC-03; S REL-01/04. **Bindings:** B07, B08.

### AC24-C09 — stale authentication or permission cannot issue current authority

- **Layer:** L1 current authorization/session behavior. **Fixture:** F-AUTH and a
  reserved original attempt; separate valid account/policy/admission generations.
- **Actions:** Between reservation and completion separately disable the account,
  change credential/policy, revoke the device, retire the master, or advance the
  relevant generation. Reuse a completion capability with a different captured
  actor/device/branch/attempt. Supply a caller-claimed MATCH without installed
  verifier success. Attempt a financial action after current permission withdrawal.
- **Exact expected:** Every stale/rebound/claimed-match variant denies success;
  session/approval issuance count is zero and no success audit/money/stock effect
  appears. Original reservation/history may remain durably invalidated. Matching
  scalar IDs do not transfer a one-use completion capability. Cold/process reopen
  does not turn immutable issuance/archive/revocation records into bearer tokens.
  Branch-A account cannot acquire branch-B authority without its separate enabled
  account. Current local activation, not pending central intent, governs permission.
- **Anchors:** H credential-attempt boundary/protected record compatibility;
  O §2; B §§1, 4.2, 5; Q-SEC-03/06/09; S OWN-01/02, CFG-05.
  **Bindings:** B07, B08, B10.

### AC24-C10 — cash, stock and original retry arithmetic is platform invariant

- **Layer:** L1 independent business reference outcomes. **Fixture:** F-CASH-STOCK.
- **Actions:** Open, sell two, accept one inspected same-branch return/refund and
  close using the fixture inputs. Repeat sale/return/close under the same identity
  and content. Separately change quantity, amount, target or originating actor
  under an already-used operation ID. Repeat the reference journey for R24/R31.
- **Exact expected:** Opening cash 10000, sales 0, stock 5/value 25000. Sale payable
  24000; received 30000 less change 6000 gives net cash 24000; drawer 34000;
  stock 3/value 15000; cost issued 10000; entitlement 2/24000. Return refunds
  actual cash 12000 once, drawer 22000, stock 4/value 20000, entitlement 1/12000,
  refund due 0. Close count/expected 22000, variance 0, retained float 10000 and
  safe transfer 12000 with one custody identity. External tender and tax are 0.
  Matching retries add zero effects and preserve original documents/actor. Changed
  content is payload mismatch and changed actor is denied/conflicting: no second
  operation, money, stock or entitlement effect. API labels do not change arithmetic.
- **Anchors:** O §§4, 8.1, 9–10, 12; B §§2, 5, 7; P financial/retry semantics;
  Q §§2, 6; Q-RES-02; S CASH-01/03/04/05, PAY-03, RET-01/03, REL-04.
  **Bindings:** B10. This unit case does not satisfy the actual POS journey N11.

### AC24-C11 — clock and record rollback cannot reset retained protection

- **Layer:** L1 protected lifecycle policy. **Fixture:** F-AUTH after failure 2;
  a current protected record revision 7 and independent trusted revision evidence 7.
- **Actions:** Same boot moves elapsed backward; wall clock jumps forward one day;
  new boot BOOT-B appears without verified same-boot elapsed credit; separately
  reopen valid encrypted revision 6 against retained trusted revision 7.
- **Exact expected:** Same-boot rollback denies; wall clock adds zero lockout credit.
  New boot retains account protection and does not treat boot/time change as a fresh
  zero-attempt bucket or wall-time expiration. In the immediate-reboot fixture, no
  guess is accepted before the conservative retained 2000-ms delay is established
  and elapsed under the published boot-reconciliation contract. Older record against
  current trusted revision evidence is explicitly refused/unresolved, with original
  current records intact. This does not claim detection after an adversary has
  replaced every trust anchor; the actual anti-rollback binding must be specified.
- **Anchors:** A bullet 4; H throttle policy/clocks; B §2; Q-SEC-03/09;
  Q-RES-12. **Bindings:** B06–B08, B11.

### AC24-C12 — bounded native-I/O observations cannot become fabricated protection

- **Layer:** L1 public protected-I/O policy only. **Fixture:** F-IO with an explicit
  qualification enumeration budget 3; required current UID, file/directory identity,
  access flags, exclusive lock, atomic close-on-exec and final-symlink refusal.
- **Actions:** Supply each valid required observation, then independently missing/
  wrong/invalid observations. Enumerate 0, 3 and 4 valid names under that budget;
  inject each invalid-name fixture at the bounded observation boundary. Report an
  unproved/failed consumed close; then a distinct handle with the same scalar value.
- **Exact expected:** Valid bounded observations permit their requested operation;
  absent/wrong proof refuses with Z. Exactly 0 or 3 valid names completes within the
  budget; 4 or any contract-invalid name rejects rather than truncating or claiming
  a complete accepted listing. No unbounded materialized input is required. A failed
  consumed close stays unproved; retrying the old close against the new handle count
  is exactly zero. Current actual facts cannot be replaced by supplied UID/flags or
  an assumed successful unlock/closure. Budget 3 is a qualification fixture, not a
  newly mandated production limit; the public budget/grammar binding is required.
- **Anchors:** A bullets 4–5; T §§4, 7.1–7.2; Q-DB-04/06, Q-SEC-10.
  **Bindings:** B12–B14. Native execution is separately N18–N21.

## Ordinary Android native adapter suite

These cases qualify named native boundaries only. They do not constitute full
login, business acceptance, LAN qualification or physical lifecycle evidence.

### AC24-N01 — environment observations do not become business acceptance

- **Layer:** native qualification prerequisites, separate L4/L6 evidence slots.
  **Variants:** working R24, R31 and boundary R28; emulator and physical recorded
  separately. **Fixture:** isolated fresh synthetic application namespace.
- **Actions:** Record boot, stability interval, ADB availability where used,
  installation, launch, API/CPU, actual app build and provider observation separately.
- **Exact expected:** Each observation has its own result. Launch without actual
  protected readiness, enrollment/login and ledger outcomes is not a business PASS.
  An unstable/unavailable runtime blocks dependent native cases without changing
  their expectations. Emulator evidence does not claim physical secure hardware,
  OEM lifecycle, peripheral or physical power-loss qualification.
- **Anchors:** A bullets 1, 8–9; Q §§1, 3–4, 14; T §4. **Bindings:** B03, B09.

### AC24-N02 — genuine OS-isolated startup, original enrollment and signing

- **Layer:** actual Android native setup/key adapter. **Required variants:** R24
  and R31; R28 boundary. **Fixture:** F-CONTEXT, F-KEY-FRESH, P-OS. Include a genuine
  software-backed device/emulator observation where available; no forced hardware claim.
- **Actions:** Start with WAN/standby absent and optional newer exact-kind/StrongBox
  facilities unavailable. Perform the genuine original authorized local enrollment,
  capture its original public identity/key references, sign challenge 1, verify with
  the corresponding public key, and verify the signature against challenge 2 and
  tampered signature. Reopen and repeat startup/sign without re-enrollment.
- **Exact expected:** P-OS succeeds with genuine OS-isolated nonexportable keys
  even when protection is software. Correct challenge verifies; changed challenge
  and tampered signature do not. Private/symmetric key bytes are unavailable for
  export; no software file key or private-key bytes beside SQLite substitute for
  AndroidKeyStore. Exactly one original enrolled device identity is retained;
  matching enrollment/reopen creates no replacement identity/key set. Observation
  truthfully says software or the actually established kind. Missing optional newer
  capabilities cause no linkage crash and do not gate P-OS. This is synthetic local
  provisioning qualification, not real central registration.
- **Anchors:** A bullets 1–4, 7–8; T §§4, 7.2; B §§1, 3; Q-SEC-01/10;
  S UX-04, REL-01. **Bindings:** B01–B03, B05.

### AC24-N03 — genuine secure hardware and exact StrongBox are separate results

- **Layer:** actual native provider, physical qualification for hardware claims.
  **Variants:** available genuine E-HU device on R24/R28, actual E-TEE/E-SB devices
  on supported APIs, and genuine E-SW control. **Fixture:** F-KEY-FRESH/EXISTING.
- **Actions:** Observe the actual key under P-HW; sign/verify original challenges.
  Independently request P-SB for that key/enrollment where supported. Inspect
  public provider evidence, key binding and nonexportability without exporting keys.
- **Exact expected:** Proven E-HU/TEE/SB satisfies P-HW; E-SW does not. E-HU remains
  unclassified even if the device API/model suggests a TEE. P-SB succeeds only with
  actual positively classified StrongBox evidence; E-HU/TEE/SW refuses with Z.
  All accepted signatures use the bound original native key. Absence of a named
  physical device/evidence is BLOCKED, never filled by E-SB/E-TEE test constants or
  an emulator's API level.
- **Anchors:** A bullets 2–4, 7, 9; Q-SEC-01/10; T §7.2. **Bindings:** B02, B03, B09.

### AC24-N04 — absent/refused StrongBox never falls back during native generation

- **Layer:** actual native key setup/provider failure boundary. **Variants:** R24
  facility absent; R28/R31 device lacking StrongBox; facility/device advertised
  available but original StrongBox request refused by the actual provider.
- **Actions:** Request P-SB using the original enrollment/request identity; retain
  unrelated valid aliases/records in S0. Recover/retry the same original request.
- **Exact expected:** Explicit unavailable/refused/unproved P-SB state, no usable
  weaker identity, no generic/software fallback generation, and no existing alias or
  record replacement/deletion. No linkage failure is reported as successful setup.
  An uncertain requested-only candidate remains unproved; it is not silently accepted
  or substituted. The advertised-support/refusal variant requires a genuine failure
  or a narrow public native-generation fault binding, not replacing AndroidKeyStore.
- **Anchors:** A bullets 2–4, 7; Q-SEC-01/10; Q-DB-02. **Bindings:** B02–B04, B09.

### AC24-N05 — unavailable/malformed native observations fail required guarantees

- **Layer:** actual native observation boundary with bounded documented fault.
  **Variants:** R24/R31, optional exact-kind facility absent as valid control;
  unavailable key/core observation; wrong key identity/UID; contradictory or
  structurally invalid required native evidence. **Fixture:** F-KEY-EXISTING, S0.
- **Actions:** Start, sign and open a protected record with the relevant original
  requested policy. Reevaluate once a genuine valid current observation returns.
- **Exact expected:** Optional-kind control keeps valid P-OS/P-HW usable without
  inventing a kind. Required missing/malformed evidence gives REFUSE/UNRESOLVED and
  Z, never software/hardware success by default. Restored valid current evidence
  reuses the original keys/state. Faulted evidence is recorded as faulted evidence,
  not proof that real hardware exists. No broad mocked provider qualifies this case.
- **Anchors:** A bullets 3–4, 6–7; H protected record compatibility; Q-SEC-10;
  Q-DB-02. **Bindings:** B02–B05.

### AC24-N06 — real locked user, invalid debugging and wrong UID cannot bypass custody

- **Layer:** native key/context/storage boundary. **Variants:** R24/R31; a physical
  boot-before-unlock variant where available; nonroot unrelated application UID.
- **Actions:** For an existing valid P-OS identity attempt protected startup/sign/
  record open while OS user is locked. Unlock and reevaluate. Separately use a
  genuinely debuggable package under an explicitly debug-forbidding policy, actual
  wrong application/UID context, and an unrelated unprivileged app trying the same
  alias/storage location. Preserve F-KEY-EXISTING/S0.
- **Exact expected:** Locked/invalid-debug/wrong-UID cases refuse protected use,
  issue no human session and satisfy Z. An unrelated UID cannot obtain the original
  private key/protected storage. After unlock the original valid identity can resume
  without new keys or a fabricated cashier login. Actual manual screen lock and
  OS user's unlocked state must be observed separately; one is not assumed to be
  the other. Root access is not an unrelated-unprivileged-UID control.
- **Anchors:** A bullets 4–5; T §§4, 7.2; B §§1, 3; Q-SEC-01/08/10;
  S REL-07. **Bindings:** B01–B04, B09, B12.

### AC24-N07 — existing aliases and corrupt/unproved state are never silently repaired

- **Layer:** actual native key plus durable protected-state open, R24/R31.
  **Fixture:** F-KEY-EXISTING/F-RECORDS and disposable failure copies, S0.
- **Actions:** Valid close/reopen; independently make the required alias unavailable,
  map a different key to a required coordinate, present incompatible parameters,
  corrupt an envelope or set unsupported schema/profile. Restore the untouched
  valid disposable fixture and reopen under its original policy.
- **Exact expected:** Valid reopen/sign/open uses the same public identity/key
  coordinates, original records and historical observation. Failure is explicit
  REFUSE/UNRESOLVED with Z. Original valid evidence is preserved; no database/key
  reset, replacement alias or fallback algorithm/policy makes the failure pass.
  Read-only opening does not rewrite ciphertext merely to relabel hardware. Restored
  valid fixture remains usable. Never damage preserved historical artifacts.
- **Anchors:** A bullets 3–4, 6; H protected record compatibility; Q-DB-02/10;
  Q-RES-13; S REL-08. **Bindings:** B03–B06.

### AC24-N08 — production protected storage keeps wire/AAD and ciphertext boundaries

- **Layer:** actual AndroidKeyStore crypto and production protected SQLite path,
  R24/R31. **Fixture:** all F-RECORDS profiles via valid public codecs.
- **Actions:** Persist each valid record, close all owned connections, process
  restart and open from a fresh production connection. Read permitted ciphertext
  metadata independently; substitute each AAD field in disposable encrypted copies,
  unknown profile/schema, invalid/empty/excess payload and wrong key. Exercise the
  exact storage-budget boundary where its public bounded-payload port is available.
- **Exact expected:** Valid records recover exactly, retain original identity/key
  coordinates/profile/schema/envelope constants and budgets, and have encrypted
  secret fields. The synthetic nonsecret plaintext marker is absent from raw protected
  envelope ciphertext; private credential/token/key material is absent from ordinary
  diagnostics/exports. Every substitution/invalid payload refuses without truncation,
  plaintext release or mutation of the original valid record. No new profile can
  alias an old wire identity. Storage success alone does not prove hardware or login.
- **Anchors:** H protected record compatibility; A bullets 4, 6; B §3; T §7.2;
  Q-DB-02/04, Q-SEC-03/08/10. **Bindings:** B03, B05, B06, B12.

## Actual local POS integration and application journeys

The following cases use installed application workflows and real production local
authority/authentication/persistence. Required main runtimes are R24 and R31.
One-device protected adapter and genuinely admitted peer-client variants are
separate results; actual local communication is required for a peer claim.

### AC24-N09 — real local authentication, persisted throttles and restart

- **Layer:** production authentication/verifier/SQLite plus application sign-in.
  **Fixture:** F-AUTH with configured policy; genuine P-OS native identity; N2 WAN/
  standby absent. **Variants:** one-device and real admitted peer; R24/R31.
- **Actions:** Sign in with the correct synthetic input and perform a permitted
  read. On an independent fresh auth fixture perform genuine wrong inputs per the
  C08 schedule, reopen between failures 2/3, and process restart. Try another admitted
  device while account delay remains. Probe native monotonic deadlines; separately
  revoke/expire a session and reopen. Boot change is a separate native-clock variant.
- **Exact expected:** Correct credential issues exactly one current local session
  through the installed verifier; wrong credential issues zero and retains the
  exact configured delays/account and device protection from C08. Reopen/process
  restart cannot reset counters, audit or account identity. Native timing is measured
  relative to the observed reservation/completion boundary; no guess before the
  deadline and valid later attempts are governed by current state. New boot grants
  no wall-time credit or fresh bucket. Revoked/expired/archived issuance facts do
  not become active bearer credentials. Backend restart never manufactures a
  logged-in cashier and ordinary login does not call central/WAN.
- **Anchors:** A bullets 1, 4, 6–8; H all sections; O §2; B §4.2;
  Q-SEC-02/03; Q-DB-02/04; S REL-01/04, OWN-01. **Bindings:** B03, B05, B07–B09.

### AC24-N10 — current Master permission, admission and private-user boundaries

- **Layer:** actual production authentication/current master command checks/UI.
  **Fixture:** F-AUTH, employee A open cash session/order, second employee, branch B
  without an enabled account for A. **Variants:** R24/R31, one-device/real peer.
- **Actions:** Attempt branch-B login/action with A's branch-A credentials. Reserve
  a login attempt then separately activate account disable/credential change/device
  revocation/master retirement before completing. During a valid session atomically
  activate withdrawal of the requested money/stock permission; invoke its real
  direct command. Logout/switch to other employee on the same device; reopen.
- **Exact expected:** Wrong branch requires its separate enabled account; stale
  attempts cannot issue success/session/approval. After actual local activation,
  the withdrawn action has zero money/stock/entitlement effects even if an old UI
  hint allows it. User switch/cold reopen reveals no old private UI/token/instruction;
  pending protected history keeps original actor. A's cash custody stays with A
  and is neither closed nor moved by logout/device change. Current healthy backend
  can continue independently of cashier login; retired master cannot write.
- **Anchors:** A bullets 1, 4, 8; H credential-attempt boundary; O §§2, 4;
  B §§1, 4.2, 5; Q-SEC-03/04/06/09, Q-NAV-06/07;
  S OWN-01/02, CASH-06, CFG-05, UX-07, REL-06. **Bindings:** B03, B07–B10.

### AC24-N11 — actual stock check, cash sale, same-branch return and drawer close

- **Layer:** real POS application journey plus production authority/SQLite;
  independent ledger/result views. **Fixture:** F-CASH-STOCK via authenticated
  synthetic provisioning; correct local login. **Variants:** R24/R31, N2 WAN and
  standby absent, protected one-device master and genuine admitted peer separately.
- **Actions:** Start and enroll original identity, login, check stock, open drawer,
  create/lock two-unit sale, record the actual synthetic cash collection/change,
  finalize, inspect committed durable views from a fresh connection, accept/inspect
  one same-branch return and actual cash refund, then count/close with disposition.
  Close/reopen after sale and after return; repeat retained original result lookup.
- **Exact expected:** Every number and document/actor invariant in C10 is observed
  on production paths: sale 24000, cash receipt 30000/change 6000, drawer 34000 and
  stock 3/value 15000; refund 12000, drawer 22000, stock 4/value 20000 and entitlement
  1/12000; close count/expected 22000, variance 0, float 10000/safe transfer 12000.
  Opening sales 0; external tender 0; tax/charges/discount 0; refund due 0. One sale,
  one return, one original close and linked custody facts exist. Actors, operation
  IDs/results, entitlement, stock/cash ledger and outboxes survive reopen. No central
  lease, bank verification or standby ACK gates local completion. No real money is
  moved by automation. Missing any production workflow/provisioning/read binding
  blocks that whole journey; native startup or arithmetic is not its substitute.
- **Anchors:** A bullets 1, 4, 6, 8; D local scope and integration requirement;
  O §§4, 8–10, 12; B §§1, 5, 7; P business/financial boundaries; Q §§2–5, 7;
  S CASH-01/03/04/05, PAY-03, RET-01/03, REL-01/04, UX-04.
  **Bindings:** B03, B05, B07–B10. This small journey does not complete all activities.

### AC24-N12 — lost committed response/restart returns original result once

- **Layer:** actual production money/stock operation, durable SQLite and response
  fault/recovery; R24/R31, one-device/real peer. **Fixture:** F-CASH-STOCK after opening.
- **Actions:** Allow original sale to commit, lose its response before the initiator
  observes it, cancel the UI wait, kill/restart the initiating process and reopen
  offline. Reauthenticate as permitted, recover/retry the original operation/content.
  Retry return/close similarly on their independent fixture cuts. Separately reuse
  sale identity with quantity 1 instead of 2, amount 12000 instead of 24000, another
  target or a different employee. Apply a current permission withdrawal before recovery.
- **Exact expected:** Original matching recovery returns the original committed
  documents/results and original actor, once; C10 numbers stay unchanged by every
  duplicate. No new collection/refund instruction, stock issue, receipt, entitlement,
  tax, cash or outbox identity is created. Changed payload returns mismatch/conflict;
  changed actor is denied unless separately authorized scoped recovery returns only
  its permitted projection with original attribution. Withdrawn current permission
  prevents new work and private disclosure; it does not erase old accepted facts or
  silently make a new actor inherit them. UI cancellation is not proof of rollback.
  A fault before commit is separate: no committed business effects or false success.
- **Anchors:** P public interaction/recovery; O §12; B §§2, 4.2, 5, 7;
  Q-DB-03/04, Q-SEC-09, Q-RES-02; S PAY-04, RET-03, REL-04/10, UX-06, OWN-02.
  **Bindings:** B03, B05, B07, B10, B14.

### AC24-N13 — unknown external observation survives retry, user change and offline reopen

- **Layer:** real production physical-observation retention and business application,
  durable local storage plus application presentation. **Fixture:** F-EXTERNAL-UNKNOWN,
  original authorized employee/device session, R24/R31 and N2/N4/N5.
- **Actions:** Establish durable local recording before the original instruction;
  capture UNKNOWN under the original operation/observation/reference. Lose response,
  logout/change user, restart and reopen offline; recover through an actually
  authorized original/supervisor route. Later append a linked resolution confirming
  the original external payment and apply once; duplicate original and resolution
  delivery. Separately make required local retention known unavailable before the
  first instruction.
- **Exact expected:** Pending state is on-hand 2, reserved 1, available 1, paid sales
  0, applied external 0, drawer 10000. Unknown is not rewritten as failed/not-performed
  or success; recovery alone does not finalize a paid sale. Original amount 12000,
  operation/observation, employee/device/branch and reference remain bound. New user
  receives no old private instruction or revived credential; retained evidence remains
  recoverable under actual authorization. Linked confirmed resolution gives on-hand 1,
  reserved 0, available 1, one paid sale/external application 12000, drawer 10000.
  Original unknown history is retained. All retries/restarts add zero new physical
  instructions/effects; no bank/provider call occurs. Known retention failure before
  first instruction gives instruction count 0 and no cash/stock/paid-sale effect.
- **Anchors:** P public local interaction/recovery and financial invariants;
  O §§8–9; B §4.2; Q-RES-02/09, Q-SEC-04/09;
  S PAY-01/02/04, STK-08, REL-04/10, OWN-02, UX-06.
  **Bindings:** B03, B05, B07, B10, B14. No substituted payment demo satisfies this case.

### AC24-N14 — mobile process/lifecycle reopen recovers only the still-active master

- **Layer:** installed POS/native lifecycle, production persisted authority and actual
  client reconnection. **Variants:** R24/R31 emulator runtime; named physical devices
  separately for lock/background/OEM/service limits. **Fixture:** active original
  master, epoch 4, durable sale/result plus pending work; N2.
- **Actions:** Close/reopen UI, logout, background/manual-lock, service stop and
  force-stop/process termination in separate runs; observe runtime/client availability.
  Reopen when allowed with OS user unlocked. Separate existing intentional-stop,
  retired, sealed/handover and corrupt/unavailable protected-state fixture variants.
- **Exact expected:** Actual availability is shown truthfully; when unavailable,
  clients cannot finalize against cache or elect themselves. Healthy still-active
  master resumes its same identity/epoch and durable result/pending work without
  internet, new assignment or cashier login. Human UI starts at authentication and
  never flashes a protected old screen. Required operating notice, hosting screen
  policy and appropriate supported foreground-service/notification behavior are
  observed; ordinary clients/stopped/retired roles do not acquire hosting screen policy.
  OS force-stop is not claimed to guarantee automatic restart. Intentional-stop,
  retirement/sealed state or unproved protection prevents unauthorized writer startup
  and satisfies Z. Physical/OEM unrun variants remain unverified.
- **Anchors:** A bullets 4, 8–9; M §4.1; T §4 and §7.2; B §8;
  Q-SEC-09, Q-NAV-06/07, Q-RES-07/13, Q §14;
  S CASH-06, REL-03/04/06/07, UX-04/07. **Bindings:** B03, B05, B09, B10, B14.

### AC24-N15 — supported OS upgrade preserves original keys, records and evidence history

- **Layer:** actual supported in-place OS upgrade/native key-storage compatibility;
  subsequent production login and business/result recovery. **Fixture:** original
  F-KEY-EXISTING/F-RECORDS, F-KEY-LEGACY-HW where genuinely available, durable sale/
  pending result and retained revocation history. Record old S0 before upgrade.
- **Actions:** Use a device-supported upgrade preserving the application/UID/native
  key store, including a pre-31 to 31+ evidence boundary where truly supported.
  Reobserve current protection, sign/verify with the original public identity, open
  original protected records, login freshly and recover the original result. Repeat
  unavailable/incompatible/unproved current protection through supported fault bindings.
- **Exact expected:** Original aliases/key coordinates/public identity, wire records,
  original actor/results/money/stock/entitlement remain unchanged and usable when
  current required proof is valid. Original E-HU remains historically unclassified;
  richer current TEE/StrongBox is a distinct current observation, not retroactive
  original classification. C06 policy outcomes apply; no hidden weakening or key
  replacement rescues an unproved/failed upgrade. Stale bearer credentials are not
  resurrected. A database copy onto a new device, imported key or fresh emulator
  setup is not this in-place upgrade; unavailable supported upgrade hardware is BLOCKED.
- **Anchors:** A bullets 3–4, 6; H protected record compatibility; T §7.2;
  B §§4.2, 8, 10; Q-DB-02/10, Q-RES-10/13; S REL-08/09.
  **Bindings:** B02–B03, B05–B09, B11. Complete backup recovery is not inferred.

### AC24-N16 — storage/restore/rollback uncertainty never resets security or business facts

- **Layer:** production protected SQLite and actual local supported recovery path,
  R24/R31. **Fixture:** disposable F-RECORDS/F-AUTH/F-CASH-STOCK; valid independent
  protected recovery copy with documented local authorization; original S0 preserved.
- **Actions:** Inject precommit storage failure and indeterminate commit separately
  during authentication and money/stock mutation; reopen from a fresh process.
  Separately attempt corrupt/truncated/wrong-key/wrong-branch recovery input and
  older protected state against available independent current revision/authority
  evidence. Exercise a valid supported local restore only if its complete public
  provisioning/recovery binding is available.
- **Exact expected:** Precommit effects roll back atomically; uncertain commit is
  explicitly storage-uncertain and fresh authoritative lookup determines retained
  original state without duplicated session/payment/stock effect. Accounts, throttle,
  audit and operation history are never zeroed or deleted to reopen. Invalid recovery
  leaves original usable state intact; detected rollback is refused/unresolved, not
  silently made current. A replacement target gets its own admitted identity and
  fresh authentication, never cloned old private keys or resurrected bearer tokens;
  historical actors/original results remain historical. Missing local supported
  recovery bindings block that variant; central recovery stays deferred, not passed.
- **Anchors:** A bullets 4, 6; H credential-attempt boundary; B §§5, 8;
  Q-DB-02/03/06/10, Q-SEC-03/09, Q-RES-08/09/10;
  S REL-04/09/10. **Bindings:** B03–B08, B10–B11, B14.

### AC24-N17 — native production last-stock competition remains serializable

- **Layer:** real production stock reservation/payment command and durable result;
  two admitted actual local clients, R24/R31. **Fixture:** F-LAST-STOCK, distinct
  employee/drawer assignments, N2/N4/N5. Use barriers, not timing sleeps, for race.
- **Actions:** Both clients start independent authorized collection for the last
  one-unit SKU. Complete the permitted winner once with cash 12000; lose its reply,
  restart/recover/retry. Separately fail durable observation retention before a new
  physical instruction. Repeat with relevant current permission withdrawn before
  uncommitted publication.
- **Exact expected:** At most one unit is reserved/sold. With a completed winner:
  exactly one paid sale, on-hand 0, total net cash increase 12000; loser has shortage
  before collection, cash delta 0 and no new instruction. Neither client becomes
  an alternate master. Winner's recovery returns the original result/actor and adds
  zero effects. Known retention failure/withdrawn current authorization before new
  instruction produces instruction count 0, no paid sale and no money/stock issue;
  any durably recorded pending reservation follows its explicit safe recovery state.
  No negative-stock override or manager flag bypasses availability.
- **Anchors:** P retention/publication/retry semantics; O §§1, 8, 12;
  B §5; Q-DB-03, Q-RES-01/02; S STK-01/02, REL-03/04/10.
  **Bindings:** B03, B05, B07, B10, B14.

## Focused ordinary native protected-I/O suite

N18–N21 test actual native file/directory handles in isolated owned synthetic
storage on R24 and R31. They remain separate from N09–N17 production POS acceptance.
Do not execute file faults against preserved source/evidence or other applications.

### AC24-N18 — protected opens keep actual flags and atomic close-on-exec

- **Layer:** actual Android native protected-file adapter and independent OS witness;
  R24/R31. **Fixture:** F-IO with correct current application/UID and owned directory.
- **Actions:** Open an existing protected file with required read/write access and
  an existing read-only control; independently observe actual descriptor access
  flags and close-on-exec from the first descriptor publication. Use a controlled
  process-exec boundary/race with a synthetic child to check inheritance. Request
  use when the required flag evidence is unavailable/invalid/wrong.
- **Exact expected:** Actual access matches the required operation, not a cached or
  requested flag scalar; wrong/unproved access rejects without protected mutation.
  Close-on-exec is atomic at native creation, and the protected descriptor is absent
  from the executed child. Observing a flag only after open is insufficient proof
  of atomic creation; an independent native creation/exec observation binding is
  required. Reopen retains original file identity/content and releases owned handles
  only with proved closure. No newer optional API gates this behavior on R24.
- **Anchors:** A bullets 4–5, 7; T §§4, 7.1–7.2; Q-DB-04/06, Q-SEC-10.
  **Bindings:** B12, B14.

### AC24-N19 — final symlink, identity/ownership mismatch and lock conflicts refuse

- **Layer:** actual protected native file/directory open/lock adapter; R24/R31.
  **Fixture:** F-IO, original expected directory/file identities and owner UID.
- **Actions:** Substitute a final-component symlink to another synthetic owned file
  and to an unrelated-UID inaccessible target; open/create through that final name.
  Separately replace the expected file/directory identity at the same pathname,
  supply a wrong actual owner UID/invalid identity observation, and have another
  actual process hold the required exclusive native lock. Release that lock and
  retry a fresh allowed original operation; do not replace keys/data to gain access.
- **Exact expected:** Final symlink is refused, never followed/truncated/created
  through; target content is unchanged. Required actual file/directory identity,
  ownership and application/UID binding mismatch or absent proof refuses with Z.
  A conflicting lock prevents a second protected writer/open from claiming its
  exclusive guarantee. After valid release, fresh current valid proof permits the
  original file; no alias/data replacement bypasses the lock. Report actual lock
  availability distinctly from app/backend health.
- **Anchors:** A bullets 4–5; T §§4, 7.1–7.2; B §8; Q-DB-04/06, Q-SEC-10.
  **Bindings:** B12, B14.

### AC24-N20 — directory enumeration streams within its budget and rejects invalid/excess

- **Layer:** actual native directory enumeration with public bounded consumer;
  R24/R31. **Fixture:** F-IO, qualification public budget 3, valid names 0/3/4 plus
  separately large directory and contract-invalid name variants in disposable storage.
- **Actions:** Enumerate the actual owned directory, consume its bounded stream,
  and independently observe retained-name bound/completion. Make the fourth valid
  name exceed the fixture budget; separately supply a native observation with each
  contract-invalid name when it cannot be represented by a real OS directory entry.
- **Exact expected:** 0/3 valid names completes exactly within the bound; no order
  assumption is imposed. Excess/invalid name yields explicit rejection, never a
  success containing a silently truncated subset or replacement-normalized invalid
  name. Retained accumulated names do not exceed the declared budget; no eager
  allocation scales with an unbounded directory. Earlier streamed data is not
  falsely called a complete accepted listing on later failure. Fault-returned
  invalid-name evidence qualifies validation only, not actual OS-produced corruption.
  If the public budget/grammar/stream-observation binding is absent, this exact
  fixture variant is BLOCKED; inventing a production limit or accepting a large
  materialized list is not a substitute.
- **Anchors:** A bullet 5; T §7.1–7.2; Q-SEC-07/10, Q-DB-06.
  **Bindings:** B12–B14.

### AC24-N21 — unproved consumed close never targets a reused handle

- **Layer:** actual native close/resource-lifetime adapter with deterministic narrow
  fault and independent OS handle witness; R24/R31. **Fixture:** F-IO, original file
  handle A, later unrelated synthetic file handle B reusing A's scalar handle value.
- **Actions:** Close A in a fault schedule where close has consumed A but its result
  is failure/unproved. Allocate B with the same scalar value before any retry path
  could run. Trigger ordinary cleanup/reopen/cancellation completion and inspect B.
  Include failed/unproved unlock or directory close as distinct owned-resource variants.
- **Exact expected:** Closure/lock-release failure stays explicitly unproved, never
  reported as proved successful release or clean protection. Old close retry against
  reused B count is exactly zero; B remains usable/unchanged until its own owner closes
  it once. Uncertain old resource state does not become a second master/session or
  permission to delete/reset existing files. Deterministic consumed-close/handle-reuse
  observation is required; a mock successful close does not qualify the native path.
- **Anchors:** A bullet 5; T §§4, 7.1–7.2; Q-DB-04/06, Q-SEC-10.
  **Bindings:** B12, B14.

## Required result classification and residual scope

Each base case and parameter suffix retains an independent result. Record actual
revision/artifact/environment, requested policy, actual protection evidence, fixture
cut, original IDs and observed ledger/resource outcomes. Unrun, failed, uncertain,
blocked and central-deferred cases never count as PASS. A passed native adapter
case cannot fill a production POS journey or physical-device evidence slot.

These cases exercise focused obligations within cited original scenarios/gates.
Remaining obligations include full restaurant/café/clothing/supermarket coverage,
all 141 scenarios, wider master/client platform combinations, 24-hour offline/load,
complete permission-surface inventory, every recovery component/handover, hardware/
peripherals, fiscal qualification and physical device lifecycle/power durability.
This specification does not relax those obligations or reactivate paused work.
