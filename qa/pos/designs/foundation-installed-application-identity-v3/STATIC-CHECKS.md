# Static checks — E3-008 installed application/service identity v3

**Status:** static DATA checks **PASS**. Every runtime/native/device/trust case
remains **NOT RUN**. A static pass is not contract acceptance, native evidence,
security acceptance or product readiness.

## Command

From this directory:

```sh
python3 validate.py
```

Environment: Python 3.12.3, standard library only. The validation command
performs no production imports, Gradle, application, native, device, emulator,
simulator, browser, Apple service, certificate-trust or network execution.

## Actual output

```text
PASS: E3-008 identity v3 static design validation
  canonical vectors: 42
  cap controls: 8
  mutations: 308
  cases: 36 (all NOT_RUN)
  targets: 19; preparations: 6; signing: 6
  iOS target kind: IOS_ACTIVE_APP_V1 (P1 pending)
  manifest files checked: 10; manifest.sha256 checked: yes
  runtime/native/signature/trust verification: NOT RUN
```

## What was checked

- Literal legacy Android V1 target, preparation body, framed preparation record,
  signing message and signed envelope reconstruct byte-for-byte from the
  supplied declaration; lengths and SHA-256 match `vectors.json`. The legacy
  signing/envelope full-record boundary is 1,190/1,262 bytes; the old v1
  body-only shape is a negative control and is refused
  `REFUSE_PROFILE_UNSUPPORTED`.
- 19 V2 identity targets (6 canonical + 6 field-minimum + 6 field-maximum + 1 relative-ID minimum) and
  6 V2 preparations reconstruct byte-for-byte; lengths and SHA-256 match.
- 6 V2 signed-body and 6 V2 signed-envelope vectors carry the entire framed
  `native-preparation/v2` record; the old post-framing-body shape is a negative
  control and is refused `REFUSE_PROFILE_UNSUPPORTED`.
- 8 cap controls reconstruct at their exact lengths (8,192/8,193 target;
  65,024/65,025 preparation; 65,024/65,025 body field; 65,536/65,537 whole
  document) and produce the frozen refusal codes. They are length guards with
  padded malformed data, not accepted-record positives; no grammar-valid target
  or preparation can reach those caps.
- All 308 frozen mutations produce the frozen expected code or accepted
  identity/observation outcome, with matching mutated lengths and SHA-256 where
  bytes exist:
  - 40 legacy mutations;
  - 220 V2 target/preparation/signing mutations;
  - 11 factory-discrimination mutations;
  - 12 cross-version presentation mutations;
  - 25 native observation oracles (iOS 19, macOS 4, Windows 2).
- AUMID boundaries are literal: 20 and 129 accepted; 19 and 130 refused;
  relative ID 1 and 64 accepted; empty and 65 refused; reserved exact values,
  reserved prefixes, `xn--`, `.xn--`, trailing dots and wildcard App IDs refused.
  PFN is case-insensitive; AUMID is exact; the 19-character AUMID is a
  deterministic `REFUSE_GRAMMAR` control.
- Cross-version codes are layer-exact: V2 target to the legacy target matcher is
  `REFUSE_GRAMMAR`; V2 target/preparation to the legacy preparation parser is
  `REFUSE_PROFILE_UNSUPPORTED`; V1 target/preparation to V2 parsers is
  `REFUSE_PROFILE_UNSUPPORTED`; V2 target to V2 preparation (and reverse) is
  `REFUSE_DOMAIN`.
- macOS self-signed/copied-field observation is `REFUSE_SIGNER_TRUST`; generic
  and child JVM observations are `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`; the
  signed packaged launcher observation is the only macOS accept.
- Windows process-token/thread-impersonation observation is identity-preserving;
  the locally trusted self-signed package observation is inside the OS install
  trust boundary. These are observation oracles, not executed native results.
- iOS same-device restore is `REFUSE_POLICY_PENDING` when marker/key/coordinates
  revalidate and `REFUSE_UNRESOLVED` when key proof is absent; other-device
  migration is `REFUSE_UNRESOLVED`; a same-team different-bundle explicit grant
  is `REFUSE_IDENTITY_MISMATCH`. P1 remains pending.
- Legacy Android V1 remains exact four-field equality; no V2 Android target kind
  exists; no `OTHER`/`UNKNOWN` accepting default exists.
- Comparison-domain entries distinguish Windows manifest `Name`/`Publisher`
  (case-sensitive at authoring) from runtime PFN (documented case-insensitive),
  AUMID (exact in this profile), macOS signing identifier (exact, not bundle ID),
  macOS `CFBundleIdentifier` (observation only), iOS bundle ID (case-insensitive
  identity comparison) and iOS App ID group (exact, not Team ID).
- 36 case IDs in `cases.md` match `fixtures.json.case_index`; every case is
  `NOT_RUN`; every fixture is referenced; every vector group is nonempty and
  referenced; all 24 fixtures are present.
- `manifest.json` counts and SHA-256 values for the 10 design files match.
  `manifest.sha256` records the manifest hash outside the manifest self-hash
  recursion. The manifest also records all nine preserved v2 file hashes,
  including the v2 manifest hash.
- The design files contain no private filesystem paths or obvious credentials.
  The only path-like literals are the validator's own negative-scan strings.

## Canonical legacy vectors

| Vector | Length | SHA-256 |
| --- | ---: | --- |
| `LEGACY-TARGET` | 168 | `9006cfba4a0087ee21354ac34513eec0e350aec10dcc945819ba7d16c3d78e39` |
| `LEGACY-BODY` | 1,043 | `3c13fe30402701a2db6482c98f0aec17ab58c499cbb3e618229658c1b6366c36` |
| `LEGACY-RECORD` | 1,116 | `e97af57210dcddf2b39603e9e102d810746c018934cfa5aabd8a00b8df5b2286` |
| `LEGACY-SIGN` | 1,190 | `59575f29c572e87fbf6a9d3d3b5d75c0611aaca41607fbb206ef73f1d9c8c85e` |
| `LEGACY-ENV` | 1,262 | `dcf2a737454e51999cd11f9c4df86fe0be2f4f13b0925236eb30b0baf7493ca1` |

## Canonical V2 targets, preparations and signing vectors

| Vector | Length | SHA-256 |
| --- | ---: | --- |
| `V2-TARGET-WIN-APP` | 179 | `ec79ff080f4ef02c9edb78c41cfac30b90dcce9076c20d3226af5f093163e644` |
| `V2-TARGET-WIN-SVC` | 173 | `93d5c2a27ea900f58fcd30007f52ac9bddc42cfc9ac05929a35bd5de077a7c1c` |
| `V2-TARGET-WIN-PKG-SVC` | 266 | `b8bbbd53b80f823e5a7dd101d34dc1abbaeb06f79e2b5ceb693ae69fcaaf29c3` |
| `V2-TARGET-MAC-SVC` | 210 | `c9a502f68f43a90ea8367499597877f89220969e29f0f7d004f3c82b802d9073` |
| `V2-TARGET-MAC-UI` | 197 | `4f3fd47b1b6bd6f0018b44d73a20ea8f670e4cfbfd79de785f01a493ba770cce` |
| `V2-TARGET-IOS` | 168 | `cdf889c7ff5d98df75b5637c6f90e4ac6a315c99864c9dd77c00132ba239a61d` |
| `V2-TARGET-WIN-APP-MIN` | 144 | `d253e99b557177fafbb33ae9dc2b554d877915a8c889701654589704794b9345` |
| `V2-TARGET-WIN-APP-MAX` | 300 | `34c8a0908514db189ab11e066ce0ea3854de0cbff07762dfda252eee5df9e668` |
| `V2-TARGET-WIN-APP-REL-MIN` | 145 | `08e38cf5f80988228188e5f63676c0d84b3ca592c7eba0820666fd84e2a85c6d` |
| `V2-TARGET-WIN-SVC-MIN` | 127 | `aec06f8f16723953bbedd9223999450d556fb49ffe6c56de372c7b8b07b122f1` |
| `V2-TARGET-WIN-SVC-MAX` | 349 | `508b17581adaf03fda2a62b7a49fbd07786342e2dec816efe57b02097372aea9` |
| `V2-TARGET-WIN-PKG-SVC-MIN` | 181 | `4f5883646117e87c701472d01815d7cd94e789e74b6874101d1d397d0288d997` |
| `V2-TARGET-WIN-PKG-SVC-MAX` | 559 | `6f215341d45068c1584f9396e2cb81a28cdb662ccafe20c523a5b5449f39aa46` |
| `V2-TARGET-MAC-SVC-MIN` | 179 | `701a85243a393360f9889e436526d9e6fbf63a9c88b8a49a7b900b258e86ce35` |
| `V2-TARGET-MAC-SVC-MAX` | 433 | `6247beb35ae66beeb0a0133f94491542b09f2b6c0a19b2ae9ac1c91d5afe88d9` |
| `V2-TARGET-MAC-UI-MIN` | 174 | `4c7af0bb7f894d2277b99fde1fb403a3ff7a7ef15b2b283659ff3266f3dd3199` |
| `V2-TARGET-MAC-UI-MAX` | 428 | `77b2c340a66f1f47b15947e0712b1183b1a88656d26d3905f60f2c5d893d6870` |
| `V2-TARGET-IOS-MIN` | 114 | `e60597ecccea855224aa0fabb2d6e257a30fc1760f6848373bde8a7c2f7fcf4a` |
| `V2-TARGET-IOS-MAX` | 622 | `8b9c7cdac555ea08c0a193b2a7edfd95ab2be961b0877076612d7c3ddc2fcfdb` |
| `V2-PREP-WIN-APP` | 1,140 | `09c38fe77f42757b7180477e296d768d10a80b1f369c24ee31a8c1e9efe9f8bc` |
| `V2-PREP-WIN-SVC` | 1,134 | `28ac8b2a300a709974834dd7d23b0f8d89916582d3b57fb8fbcf24d2cba19c6b` |
| `V2-PREP-WIN-PKG-SVC` | 1,227 | `b362f1f2d173fc0a88f9473003a96c92b34858acc95f3a33198e373e7532482c` |
| `V2-PREP-MAC-SVC` | 1,171 | `826b1e5c73ca7ad80cf974613652df55e88938b4efef9dc016182b7f0b9a50c5` |
| `V2-PREP-MAC-UI` | 1,158 | `9469f55a37e6a3efb5c453be6eb048dfb0059bbc0f8f9706cea064456bcc5cf7` |
| `V2-PREP-IOS` | 1,129 | `5afb63ab811cfdfdccae18d2c9119d561bd12cad731112af440dfb1ef3f56069` |
| `V2-BODY-WIN-APP` | 1,254 | `ae814bfaf05cf09c9a5c35ef1cd2074913df3037af12309be65f84e61d7ccf98` |
| `V2-ENV-WIN-APP` | 1,326 | `05312d554ccfec84e2088e4fe2f2161cc68f273bba5aaece9a531b4092316917` |
| `V2-BODY-WIN-SVC` | 1,248 | `5e9dc8194d46ace4816d4640939649cf56c8a7a11324b4b4261880410b5a3212` |
| `V2-ENV-WIN-SVC` | 1,320 | `355297473fd8576eaa166ca6fef5e386f8b0f62ec80d00d452b4702cd6fe611c` |
| `V2-BODY-WIN-PKG-SVC` | 1,341 | `99e9782e19c63230ed15e7d466acdd16ba1558f648d9aeade8045869780fc1bb` |
| `V2-ENV-WIN-PKG-SVC` | 1,413 | `e159aaea503f1642de0562c7cc164664cf118160a88d4e87166760e1488d4267` |
| `V2-BODY-MAC-SVC` | 1,285 | `9b5ca483295c880aa3dc37b7b871c7ce771551861accd425d88f535d739412af` |
| `V2-ENV-MAC-SVC` | 1,357 | `ca4316b5811316ef35bd7262911a579e0a73abdff47cd98b81217b0055139abf` |
| `V2-BODY-MAC-UI` | 1,272 | `969571ff6c46ae5449c925c5c445ac5ea2b44c99b958e49fbec5eba5436bc1db` |
| `V2-ENV-MAC-UI` | 1,344 | `a3818d6f006108475fc29ed95edb3e2b0a8c2033a0c0dd90f04e0a5732005528` |
| `V2-BODY-IOS` | 1,243 | `aca2382c30bc9db5f880f1f31268af27d076b4c6a42370f54543537c2c91c911` |
| `V2-ENV-IOS` | 1,315 | `7111cba83463f913adc6c6cdeecadfa7e5bcaf0d4cc78fcad37bdbbc252824f4` |

## Cap controls (malformed-DATA length guards)

| Control | Length | SHA-256 | Expected |
| --- | ---: | --- | --- |
| `CAP-TARGET-8192-TRAILING` | 8,192 | `17e24ca2da23dc30fc3adbb729083a0511bd965add268702b6fffa527e85c8c7` | `REFUSE_TRAILING` |
| `CAP-TARGET-8193-OVERSIZE` | 8,193 | `d274d115acaae7b17dbbfaf04ca2af67d92b71a30ac30e76fbaaf0a503addef4` | `REFUSE_OVERSIZE` |
| `CAP-PREP-65024-TRAILING` | 65,024 | `c73336f47442a0a0be8e31fa3dd5c2e8eb5aa0515d2268f60e48c40506020dd2` | `REFUSE_TRAILING` |
| `CAP-PREP-65025-OVERSIZE` | 65,025 | `d6b67ed5dcd2470e6b47b4c18a4d1d2941423353b16c65a5b4f9b17f10d0f910` | `REFUSE_OVERSIZE` |
| `CAP-BODY-65024-TRAILING` | 65,138 | `da965c71fc878b8a0e3cb93cc4471ff62588356541fc015f492b455a63787483` | `REFUSE_TRAILING` |
| `CAP-BODY-65025-OVERSIZE` | 65,139 | `c37153546f3e7da2ab92628c3ef6befc49a0e09dab6b31722de4e71e38e08a04` | `REFUSE_OVERSIZE` |
| `CAP-ENV-65536-TRAILING` | 65,536 | `834f19665be60980b54c4134108008e99e043f15234e33a7ae2b3eecc4688dad` | `REFUSE_TRAILING` |
| `CAP-ENV-65537-OVERSIZE` | 65,537 | `2982a99ee140df3c49d3f71829666e91b3353b05cd21b08062c6e3cd48736415` | `REFUSE_OVERSIZE` |

## Validator fallibility checks

The validator was exercised on a disposable copy of the packet. Each deliberate
tamper was rejected; the copy was then discarded and the design packet was not
modified by these checks.

| Tamper | Actual failure |
| --- | --- |
| Change the legacy target SHA-256 | `FAIL: legacy LEGACY-TARGET sha256` |
| Change `LEG-APPID-CHANGE` expected to `ACCEPT_IDENTITY` | `FAIL: LEG-APPID-CHANGE expected ACCEPT_IDENTITY got REFUSE_IDENTITY_MISMATCH` |
| Change case 001 status to `PASS` | `FAIL: E3-008-001 status` |
| Change the manifest README byte count | `FAIL: manifest bytes README.md` |
| Change P1 status to `YES` | `FAIL: P1 pending` |
| Replace `manifest.sha256` with a wrong hash | `FAIL: manifest.sha256 mismatch` |
| Change a cap control expected to `ACCEPT_IDENTITY` | `FAIL: cap CAP-TARGET-8192-TRAILING expected ACCEPT_IDENTITY got REFUSE_TRAILING` |

This shows the static checks are sensitive to the frozen data. It does not make
them a contract oracle or a native/trust result.

## Explicit limits (F-13)

The validator is substantive for frozen DATA, but it does **not**:

- validate case prose semantics or prove that every sentence in `cases.md`
  agrees with a vector. Cases are contract prose reviewed separately; the
  validator only checks IDs, order, status, fixture/vector references and group
  nonemptiness.
- execute or observe Windows package identity, service tokens, thread
  impersonation, macOS `SecCode`/anchor/launcher, iOS active-app/Keychain/marker,
  Secure Enclave key custody, installed packaging or restore/migration.
- verify any cryptographic signature or prove that a synthetic signature is
  authorized. The 64-byte synthetic values are DATA.
- prove signer trust, certificate trust, notarization, Gatekeeper, App Store,
  MDM or Windows install behavior.
- decide P1 or prove iOS exclusivity.
- prove storage/namespace, boot/session, employee/device authority, SDK peer
  identity or Master authority.
- prove that a native provider implements the contract; native cards remain
  NOT RUN.

The static pass is therefore L0 only. Runtime, native, installed, device,
signature/trust and owner-acceptance results are all **NOT RUN**.
