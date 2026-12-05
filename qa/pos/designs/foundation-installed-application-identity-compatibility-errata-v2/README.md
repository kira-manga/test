# Foundation installed-application identity — compatibility erratum v2

**Design ID:** `foundation-installed-application-identity-compatibility-errata-v2`
**Owning task:** #78 (E3-008), Feature #12, Epic #3; platform owners #56/#57.
**Base:** prepared worktree revision `afdd78b427017e7824c10c77a6385cb762a79801`.
**Status:** frozen additive design correction; **P1 pending**; **NOT RUN** at
every runtime/native/trust/Keychain/device/owner layer.

This is a local, independent requirements/public-contract design. It was written
without reading application implementation, application tests, diffs, source
audit, implementation reviews, results or algorithms. It does not claim
implementation, native provider wiring, installed execution, code-signing trust,
Keychain behaviour, device qualification, owner acceptance or production
readiness.

## Why this packet exists

The accepted v3 identity contract applies one generic `label` rule
(`1..640` UTF-8 bytes, no `Cc`/`Cf`) to both V2 `branchName` and legacy V1
`branchName`. The corrected lead compatibility declaration supplies the actual
historical V1 display-label boundary. The two are not equivalent:

- v3's generic rule would refuse old-valid V1 labels containing non-ASCII C1
  controls or Unicode `Cf`;
- the 640-byte cap alone would accept a 161..640-byte label that is over the
  historical 160 **UTF-16 code unit** bound;
- the historical trim/blank rule is not the v3 generic `label` rule.

This packet freezes a **domain split**:

- legacy V1 `branchName` → `legacyBranchDisplayLabelV1` (`ERRATUM.md` §3);
- V2 `branchName` → the unchanged v3 strict `label` (`ERRATUM.md` §4).

It also freezes the omitted negative/boundary obligations:

- BMP and supplementary `Cf` in the strict macOS `signingIdentifier`, plus a
  genuine supplementary non-control positive;
- valid/invalid UTF-8, including overlong and encoded-surrogate input;
- empty role tag;
- legacy 160/161 UTF-16 units, 640/641 bytes, blank/trim and preparation caps;
- iOS bundle comparison before Keychain/P1, including the same-team
  different-bundle explicit-group refusal;
- omitted-group Keychain observation as native **NOT RUN**, with no invented
  common observation API;
- the complete six-kind × six-factory discrimination matrix.

## What is frozen

- The legacy V1 label type and its exact refusal precedence/codes.
- The exact historical Kotlin common trim set as twenty-eight literal code
  points, independent of later Unicode category additions.
- The V2 strict label, V2 role tag, macOS strict `signingIdentifier` and UTF-8
  rejection classes.
- Literal legacy/V2/macOS/UTF-8/role-tag/cap vectors with lengths and SHA-256.
- The complete factory matrix and the twelve layer-exact cross-version
  outcomes.
- iOS decision precedence: bundle before group/marker/key proof/P1; P1 remains
  pending.
- Preserved v3 twelve-file bytes, manifest hash, canonical forty-two vectors,
  corrected legacy signed framing and native profiles.
- A static standard-library validator with negative controls.

## What is not frozen or implemented here

- Native Windows/macOS/iOS identity observation (E3-014/E3-021/E3-028), key
  custody (E3-009/010), storage/namespace, boot/session, employee authentication,
  Master authority and SDK peer identity.
- The P1 owner policy. It remains `PENDING_LEAD_OWNER_CONFIRMATION`; this packet
  chooses no answer and claims no iOS positive acceptance.
- Any signature verification or signer-authorization result. Synthetic
  signatures are fixed DATA-only bytes.
- Any installed packaging, service supervision, Keychain entitlement, Secure
  Enclave, device, peripheral or owner-acceptance result.
- The separate signing-mutation erratum. This packet neither reads nor depends
  on it; see `ERRATUM.md` §12.2 for the recorded overlap boundary.
- U1–U6 exact facts. They remain unresolved and are not silently converted into
  profiles.

## Files

| File | Purpose |
| --- | --- |
| [ERRATUM.md](ERRATUM.md) | Normative domain split, exact trim set, precedence/codes, producer/decoder/display obligations, factory/no-authority limits |
| [CASES.md](CASES.md) | 14 independent cases (`E3-008-CE-*`), all `NOT_RUN` |
| [vectors.json](vectors.json) | Frozen canonical pins, literal legacy/V2/macOS/UTF-8/role-tag/cap vectors, factory matrix, cross-version and iOS decision oracles |
| [validate.py](validate.py) | Independent standard-library-only static reconstruction/validation |
| [STATIC-CHECKS.md](STATIC-CHECKS.md) | Actual command, result, counts, negative controls and limits |
| [manifest.json](manifest.json) | Counts, content hashes and v1/v2/v3 predecessor pins |
| `manifest.sha256` | Manifest hash outside manifest self-recursion |

## Counts

The packet freezes:

- **42** canonical v3 vectors (5 legacy + 19 targets + 6 preparations + 12
  signed-body/signed-envelope);
- **76** legacy label vectors (positives, caps, trim probes, C1/`Cf`, blank and
  control refusals);
- **16** V2 branch vectors;
- **19** macOS signing-identifier vectors;
- **24** UTF-8 vectors (valid, overlong, encoded-surrogate and malformed);
- **8** role-tag vectors;
- **2** legacy preparation cap controls;
- **36** factory matrix cells + 6 special cells + 7 unsupported-target controls;
- **12** cross-version consumers;
- **15** iOS decision oracles;
- **5** native observation bindings (all `NOT_RUN`);
- **14** cases (all `NOT_RUN`).

## Requirement mapping

| Input | Use in this packet |
| --- | --- |
| Corrected lead compatibility declaration | Normative legacy V1 label boundary and preservation rule (`ERRATUM.md` §1–§3) |
| v3 `CONTRACT.md` §2/§4.3/§5/§6/§10/§11 | V2 strict label, macOS identifier, factory/consumer boundaries, native-profile preservation |
| v3 `P1-DECISION-RECORD.md` | P1 stays pending; no iOS positive acceptance |
| `OWNER-ANDROID-COMPATIBILITY.md` lines 16–19 | Exact legacy bytes/identity, no bypass/reset or replacement; API 24 unchanged |
| `OWNER-DIRECTIVE.md` test-design separation | Independent expectations; no implementation-derived behaviour; frozen before execution |
| `OWNER-MASTER-AUTHORITY.md` | DATA match never grants Master/employee/device authority |
| `OWNER-DEVICE-VERIFICATION.md` | Static pass is not runtime/device/owner acceptance; NOT RUN remains distinct |
| Kotlin stdlib `Char.isWhitespace()`/`String.trim()` docs/source | Exact historical trim set derivation (`ERRATUM.md` §3.2) |
| Unicode UCD 15.0.0 | `Cc`/`Cf`/`Zs`/`Zl`/`Zp` test expectations; trim set itself is frozen as literals |
| v3 native cards E3-014/E3-021/E3-028/E3-009/010 | Native observation bindings; all remain NOT RUN |

## Platform and role preservation

All five platforms and both required roles remain represented:

| Platform | Profile(s) | Roles preserved | Native observation still separate |
| --- | --- | --- | --- |
| Windows | `WINDOWS_PACKAGED_APP_V1`, `WINDOWS_SERVICE_V1`, `WINDOWS_PACKAGED_SERVICE_V1` | UI/client; supervised service/Master | E3-014 package/AUMID/SID/token/install trust |
| macOS | `MACOS_SERVICE_V1`, `MACOS_UI_V1` | supervised service/Master; UI/client | E3-021 `SecCode`, Apple anchor, launcher, Team ID/DR |
| Android | legacy `ukkera.installation/self-owned-local-p256/v1` | Master; Client, API 24+ | exact four-field target and legacy display label unchanged |
| iPhone | `IOS_ACTIVE_APP_V1` | Master while active; Client | E3-028 bundle/group/marker/key proof; P1 pending |
| iPad | `IOS_ACTIVE_APP_V1` | Master while active; Client | same, device class observation only |

The packet does not claim the 25 ordered Master/Client runs. No platform or role
is dropped. A target-kind match never grants authority; the current Master
remains authoritative for protected operations.

## Reproduce

From this directory:

```text
python3 validate.py --parent-erratum-dir <preserved-compatibility-v1>
python3 validate.py --negative-controls --parent-erratum-dir <preserved-compatibility-v1>
```

If the preserved twelve-file v3 proposal is available outside the checkout, the
same validator can also check the predecessor pins:

```text
python3 validate.py --predecessor-root <directory-containing-the-v3-proposal> --parent-erratum-dir <preserved-compatibility-v1>
```

The packet itself contains only project-focused design data. The local
allowed-read log, isolation attestation, predecessor pin verification and raw
command output are retained in the ignored campaign provenance, not in this
directory.

## Acceptance and limits

A static pass proves only that the frozen DATA is internally consistent and that
the declared literals/hashes/counts/references match. It does **not** prove case
prose, native context, Keychain entitlement, signer trust, Secure Enclave
custody, installed packaging, OS lifecycle, P1 or owner acceptance. Fresh
independent review is required; this packet is not self-approved.

**P1 remains pending. All runtime/native/trust cases remain NOT RUN.**


## V2 bounded clarification and preservation

This v2 preserves the eight-file rejected v1 packet in `parent-pins.json`.
All literal vector inputs, expected values, cases, counts, contexts and native
bindings are unchanged. Only packet version metadata changes in vectors.json.


### Explicit adjudication of the preserved v3 context-code conflict

The preserved v3 literals conflict: `vectors.json` mutation `IOS-OBS-EXTENSION`
groups “extension or App Clip context” under
`REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`, while `fixtures.json` transition
`T-IOS-CONTEXT` groups extension/App Clip/Mac Catalyst/other idiom under
`REFUSE_UNSUPPORTED_CONTEXT`. The v3 CONTRACT §6.4.3 and §8 permit either code
for that combined context family. This is an exact-refusal ambiguity, not
permission to accept an unsupported context.

This compatibility erratum explicitly adjudicates that conflict for its
existing exact DATA oracles: extension and background/suspended/terminated
contexts return `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; App Clip and Mac
Catalyst return `REFUSE_UNSUPPORTED_CONTEXT`. This is the normative mapping
for IOS-012/013/014/015, applicable special-factory cells and CE-011 when
executing this erratum. It makes the already independently designed v1 split
explicit; no vector input or expected value is changed in v2. Historical v3
literals remain preserved; their broader combined-family code is not an
additional alternative to this erratum's exact context oracle.

All twelve v3 files and all 42 canonical vector bytes are unchanged. No v3
vector is edited, no unsupported iOS context becomes accepting, no common
native-observation API is invented, and P1 remains pending. Actual native
context capture remains NOT_RUN in the owning native task.


The validator also checks the already-frozen `tested_utf16_units`,
`macos_signing_vectors.value_bytes` and `role_tag_vectors.tag_bytes` metadata.
This closes a static-tool completeness gap without adding expectations.
Optional future literal coverage for V2 edge whitespace and non-ASCII role
tags remains a nonblocking limit; the existing exact contract rules still apply.

Run `python3 validate.py --negative-controls --predecessor-root <preserved-v3>
--parent-erratum-dir <preserved-compatibility-v1>`. The latter pins the complete
previous packet and verifies unchanged vector data apart from packet metadata.
No static check is runtime, contract, cryptographic or native acceptance.
