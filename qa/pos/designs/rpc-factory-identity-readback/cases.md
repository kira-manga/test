# Frozen cases v1

All cases start `NOT RUN`. Source keys and evidence limits are in [README.md](README.md).
Fixture recipes and exact mutations are in [fixtures.json](fixtures.json).
Unless stated otherwise, use synthetic local data, central disconnected (N1/N2),
both Host and Client variants, and an isolated owner/profile. No case calls LAN
start or registers private serving merely to obtain identity. Zero-effect checks
include no native admission, employee session, business mutation or protected RPC
grant. Identity-store creation permitted by the official factory is not admission.

## Genuine official factory checks

### RFIR-SDK-01 — construction reads the owned identity without activation

- Layer/variants: supporting L3; actual matching official factories, Host and Client, N1/N2; qualified desktop runner and separate Android runner.
- Inputs/actions: F-SDK-ORIGINAL and each short EN/AR name; construct without calling start/connect; read `localIdentity`; independently observe the actual authenticated-v2 Kit owned by that exact factory through a genuine official interface/evidence source.
- Exact result: all five snapshot fields equal that actual owner's original facts; QR is canonical and app-bound to its AppId, its fingerprint equals the snapshot fingerprint, and PeerId is authenticated v2. No constructor-attributable LAN start, discovery/advertising, peer connection or RPC serving occurs; the zero-effect checks hold.
- Evidence rule: config, a supplied tuple, a snapshot copied from another owner or the getter alone is insufficient independent proof of actual Kit correspondence. Missing genuine owned-Kit observation is `BLOCKED`, never SDK `PASS`.
- Sources/mapping: S-F; S-N Two distinct identities/Additive V2 descriptor profile; S-L §§3/8; Q-SEC-01/02/10, T09.

### RFIR-SDK-02 — exact explicit names, including Unicode

- Layer/variants: supporting L3; Host and Client, F-NAMES; no start.
- Inputs/actions: construct independent factory owners with each exact configured name; retain the returned snapshot, read it repeatedly, and close the owner.
- Exact result: `deviceName` equals the supplied UTF-8 text exactly before and after close. The NFC and decomposed EN labels remain distinct; the Arabic label retains every code point. No trimming, Unicode normalization, translation or role-label substitution changes an explicit valid name. Other fields retain their own owner's actual identity. Zero-effect checks hold.
- Scope: short nonblank fixtures only; null defaults and unspecified validity limits have no asserted policy values.
- Sources/mapping: S-F exact explicit-name behavior; S-N exact original acquisition; UX-05, T08/T09.

### RFIR-SDK-03 — actual close preserves immutable original readback

- Layer/variants: supporting L3; Host and Client; normal owned close, repeated read and repeated close using the official public lifecycle.
- Inputs/actions: retain S0 from RFIR-SDK-01; close/await that actual owner; verify actual owned close rather than a test-double callback; read both the original retained snapshot and `localIdentity` afterward.
- Exact result: all five original fields remain exactly S0 and readable; caller-held snapshot/data copies cannot change S0. Closed-owner readback grants no connection/admission or live binding. Repetition retains the same original facts and cannot create/start a replacement owner. A failed/incomplete close is recorded as such, without claiming confirmed teardown.
- Sources/mapping: S-F; S-N Persistence and recovery; S-P retirement/confirmed-close requirements; REL-07, Q-RES-04.

### RFIR-SDK-04 — a fresh same-app owner is checked against the original

- Layer/variants: supporting L3; Host and Client, sequential owners; intact qualified SDK persistence and separately prepared missing/unavailable-state variant, N5.
- Inputs/actions: capture S0, perform actual owned close, then construct a new same-app factory with the same exact name and documented persistence profile; observe its actual S1 before any start/trusted use.
- Exact result: intact qualified persistence supplies the existing original transport identity and exact name, or reports an explicit refusal preventing trusted continuation. Any obtained S1 different from S0 is visibly a mismatch; it cannot be reported as original recovery. SDK construction alone is not proof the POS refusal/cleanup path ran. Missing persistence has no assumed recovery guarantee and may not silently substitute a newly created identity as the trusted original.
- Sources/mapping: S-F; S-N Persistence and recovery; S-L §§3/8; REL-07/08, Q-RES-04/10/13.

## Public DATA checks

### RFIR-DATA-01 — every retained transport fact participates in original comparison

- Layer/variants: L0/L1 DATA only; F-DATA-ORIGINAL, exact clone and four isolated F-TRANSPORT-MUTATIONS.
- Inputs/actions: compare the decoded original public DATA with its exact retained transport tuple; then change only AppId, only PeerId, only fingerprint or only QR in the candidate observation. Leave the original DATA unchanged.
- Exact result: the exact original four-field tuple matches; each single-field changed tuple fails original correspondence. All four mutations fail independently, even with equal labels or three equal fields. Invalid candidate syntax may be refused earlier; no path reports original correspondence. Original encoded bytes/fields remain unchanged; zero-effect checks hold.
- Scope: controlled equality is DATA evidence only. Device name is not an added V2 DATA field and is tested separately in RFIR-NATIVE-01/02.
- Sources/mapping: S-N Complete original context/Additive V2 descriptor profile; Q-SEC-01/09, T08/T09.

### RFIR-DATA-02 — original context and returned buffers stay exact

- Layer/variants: L0/L1 DATA only; F-CONTEXT, F-CONTEXT-MUTATIONS; independently frozen original canonical descriptor bytes.
- Inputs/actions: capture/decode the complete original descriptor; change one original context fact at a time in a candidate; alter caller-returned byte buffers; reread/re-encode the original.
- Exact result: another acquisition/preparation, organization/company/branch, original Master authority, target/device/native key, installed-application fact, original pairing action or complete requested admission cannot match the retained original. Missing/conflicting/incomplete evidence refuses original correspondence. Returned-buffer edits cannot alter retained fields, canonical bytes or digest. Zero-effect checks hold, including no newly signed association or approval expansion.
- Sources/mapping: S-N Complete original context/Additive V2 descriptor profile/Persistence and recovery; OWN-01, Q-SEC-01/05/09.

### RFIR-DATA-03 — public canonical syntax is preserved without claiming authenticity

- Layer/variants: L0/L1 DATA only; F-SYNTAX; all rejection rows independent.
- Inputs/actions: decode the syntactic original; exercise the specified AppId, PeerId, fingerprint, QR, purpose/domain, malformed UTF-8/trailing-data and noncanonical mutations.
- Exact result: only the contract's authenticated-v2/canonical syntax is accepted; malformed/noncanonical input is refused without normalization or original correspondence. QR fingerprint equals descriptor fingerprint exactly. AppId is nonblank, at most 255 UTF-8 bytes, preserved without normalization; descriptor is at most 16 KiB. A syntactically valid foreign AppId/PeerId/app-binding remains public DATA and cannot prove actual Kit correspondence. Zero-effect checks hold.
- Sources/mapping: S-N Additive V2 descriptor profile; Q-SEC-07/10. This case adds no limits to another protocol/profile.

### RFIR-DATA-04 — additive V2 leaves original V1 and approvals intact

- Layer/variants: L0/L1 plus separately required genuine native integration; F-LEGACY and complete new original V2 acquisition.
- Inputs/actions: load the independently supplied exact legacy absent-association V1 fixture; round-trip/recover its original; prepare a fresh V2 association before the full-definition head approval; try to reuse the old approval for later-supplied SDK facts.
- Exact result: V1 original bytes/meaning remain unchanged and do not acquire remote association authority. V2 uses its distinct purpose/domain and complete original fields. A pre-association approval cannot approve subsequently supplied SDK identity. No old original is rewritten, upgraded in place, re-signed or made usable for new effects. A missing canonical legacy/profile fixture blocks that subcase.
- Sources/mapping: S-N Persistence and recovery/Additive V2 descriptor profile; Q-SEC-05/09, REL-08, Q-RES-13.

## Genuine native production and physical-lifetime checks

### RFIR-NATIVE-01 — capture joins actual transport facts and the separately retained exact name

- Layer/variants: production L3; installed Android execution separately recorded; Host and Client, F-CONTEXT/F-SDK-ORIGINAL/F-NAMES, original qualified synthetic native acquisition.
- Inputs/actions: obtain the actual owner S0 before irreversible native signing; retain the four original transport fields in DATA and the exact original acquisition name separately. Check the same owner; present copied config/caller IDs/discovery labels matching the original while the actual owner differs; present an actual owner with matching four transport facts but a different name.
- Exact result: only actual original four-field correspondence **and** exact separately retained original name satisfy the acquisition check. Copied/friendly facts and a changed actual name refuse before association/trusted admission/connection/private serving. The immutable original is not overwritten. Native signing identity remains distinct from SDK identity; actual native approval/admission still requires its separate complete original evidence. Zero effects hold for rejected candidates.
- Sources/mapping: S-F; S-N Two distinct identities/Complete original context/Additive V2 descriptor profile; S-I trusted peer/current authority; Q-SEC-01/09, T08/T09.

### RFIR-NATIVE-02 — close/reconstruction retains the original or refuses and closes mismatch

- Layer/variants: production L3/L5; Android reopen/restart/force-stop variants remain installed cases; Host and Client, N1/N2/N5.
- Inputs/actions: complete and retain the original acquisition; capture S0; close/await its actual factory owner; construct a new same-app actual owner under intact persistence. Repeat with only the configured name changed, and with controlled missing/conflicting SDK protected state while preserving the original native evidence.
- Exact result: original recovery returns only the exact retained evidence and checks the new actual owner against all four original transport fields plus the separately retained exact name. A different key/AppId/QR/name is refused before network/trusted use, and its exact owned resources are actually closed/awaited. No adopted replacement, overwritten association, new signature, renewed expiry or revived consumed/retired original occurs. If close fails/incompletely completes, original recovery remains refused and cleanup stays explicitly incomplete; copied matching state cannot turn it into success.
- Sources/mapping: S-N Persistence and recovery; S-F; S-P confirmed teardown; REL-07/08, Q-RES-04/10/13.

### RFIR-NATIVE-03 — a descriptor is not native custody, admission or current authority

- Layer/variants: genuine native/authoritative integration, L3/L5; F-CONTEXT with unjoined, missing, retired, consumed and revoked originals; no genuine source means `BLOCKED`/`NOT RUN`.
- Inputs/actions: supply valid decoded DATA/snapshot alone; vary one original context fact and current original admission; keep copied labels equal; try trusted binding/protected use under an absent or changed employee/session/device/branch/current Master policy.
- Exact result: no snapshot/decoded descriptor/string/signature alone grants native admission, employee identity, live connection or business/private-disclosure permission. Missing/mismatched/unjoined originals refuse without effects; old approval cannot gain another SDK key. Current native/physical and Master resource checks remain independently required. The test cannot remotely attest hardware nonexportability or another device's native custody.
- Sources/mapping: S-N Complete original context/Current authority and exact physical lifetime/Boundaries requiring a separate concrete profile; S-I; OWN-01/02, Q-SEC-01/04/05/06/09.

### RFIR-PHYSICAL-01 — same-key successor cannot acquire the original physical binding

- Layer/variants: genuine scoped SDK callback/transport plus production adapter, L3/L5; N3/N4/N5; cancellation, incomplete/failed close and repeated retirement variants.
- Inputs/actions: establish the separately qualified original authenticated physical binding; retain its factory snapshot; replace the physical connection with a same-key successor, including repeated generation; retire the original, cancel the caller or fault original owned close, and repeat retirement.
- Exact result: equal factory readback/fingerprint cannot adopt the successor or grant it original login/private delivery. Retirement irreversibly removes original local availability and its retained credential; revokes the original application session; closes/awaits the exact captured original lifetime. Caller cancellation does not stop owned cleanup. Failed/incomplete close stays incomplete; repetition retains its target/outcome and never closes the successor by latest-peer lookup. Committed business effects and unresolved evidence are preserved. Controlled lifetime seams establish adapter behavior only.
- Sources/mapping: S-P Observable requirements; S-N Current authority and exact physical lifetime; S-I; Q-RES-02/04, REL-04. Full private serving/restart acceptance remains separate.

## Installed owner campaign

### RFIR-OWNER-01 — unchanged identity/name cases on the qualified Android device

- Layer/variants: installed L4/L6 in #63; owner acceptance #61; record exact Android device/OS/minimum OS, app/artifact revisions, Host/Client role, EN/AR name, N1/N2 and supported restart/permission/lifecycle profile.
- Inputs/actions: run RFIR-SDK-01/02/03 and RFIR-NATIVE-01/02 unchanged on the installed production path; owner observes original name/identity capture, actual owned close, same-app reconstruction and refusal/close of a mismatched candidate before LAN/trusted use. Record each supported lifecycle variant independently.
- Exact result: the same frozen field/name/no-effects/cleanup oracles hold. Display/localization cannot substitute a changed original name; startup without WAN requires no central renewal. Unavailable actual close/native evidence is not inferred from UI. Emulator, source inspection, DATA-only runs and a generic hardware capability flag do not pass installed physical or hardware-custody claims.
- Sources/mapping: S-O device-verification split; S-Q §14/§16; S-B REL-01/03/07/08, UX-05; Q-SEC-01/02, Q-RES-04/10/13.

Concrete native proof-envelope, protected retention, expiry and unknown-signing
status APIs are not defined here. Preserve originals and unknown outcomes; do not
invent a status enum, re-sign, allocate an implicit replacement or infer that no
signature occurred. Boundary execution needing those details remains blocked
until a compatible concrete profile is independently specified. No unexecuted
native admission, private-serving/restart or hardware guarantee is claimed.
