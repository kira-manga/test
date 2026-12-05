# Android offline signature verification — frozen cases v1

Frozen: 3 November 2026. **Production execution: NOT RUN.** Every case and
enumerated variant below starts at `NOT RUN`; no tested revision or observed
production outcome exists.

This corpus specifies the bounded public signature primitive and its exact
document-role framing. It supports Android compatibility verification without
qualifying native authority, key custody, hardware, enrollment, installation,
writer admission, permissions, persistence or restart. Those callers must still
perform their separate current-state checks.

## Requirement and source mapping

| Reference | Frozen behavioral input | Cases |
| --- | --- | --- |
| C-VERIFY | [Public verification contract](../../contracts/ANDROID-OFFLINE-SIGNATURE-VERIFICATION.md), “Observable verification contract”: ordinary RFC8032 Ed25519 over exact bytes, 32-byte public key, 64-byte signature, nonempty message up to 65,536 bytes, full-order key, canonical signature and unchanged caller inputs | AOSV-001–039, AOSV-120–130; input retention applies to every case |
| C-ROLE | Same contract: three big-endian length-prefixed fields, fixed v1 domain and six document roles; changed role/body/domain cannot reuse a signature | AOSV-100–117, AOSV-120–122 |
| C-SCOPE | Same contract, “Verification scope”: actual shared/native-proof signature callers use the production path; Android-host verification has narrower meaning than installed/native qualification | Execution requirements and scope below |
| R-ANDROID | [Android owner directive](../../requirements/OWNER-ANDROID-COMPATIBILITY.md), API24 support, preservation of native protection/current authority and final common/platform boundary requirement | AOSV-130 and scope limits; no native guarantee is inferred |
| R-INDEPENDENT | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), “Test-design separation”; [original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§1, 3, 4.2 and 9 | Independent values, frozen expectations, actual-path wiring, separate run records |
| Q-SEC-01/02 | Original quality plan §9: wrong key/identity refusal and offline operation without hidden WAN prerequisites | Primitive supporting checks AOSV-001–012, AOSV-015–039, AOSV-100–130 |
| Q-SEC-07/09/10 | Original quality plan §9: malformed/oversized input, replay/scope refusal and qualified cryptographic primitives | AOSV-013–039, AOSV-110–122 |
| REL-01/07/08 | [Original scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), “Runtime, synchronization and recovery” | Supporting primitive coverage only; no scenario rollup becomes PASS from this corpus |
| R-IDENTITY | [Original contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 “Authorities, identities and modes in one application” and §5.2 | Signature acceptance remains separate from authoritative admission and business effects |
| RFC-ORDINARY | [RFC 8032 §7.1](https://www.rfc-editor.org/rfc/rfc8032#section-7.1), TEST 2, TEST 3, TEST 1024 and TEST SHA(abc); TEST 1 supplies the valid empty-message rejection fixture | AOSV-001–005; published bytes retained below |
| RFC-PARAMETERS | [RFC 8032 §5.1](https://www.rfc-editor.org/rfc/rfc8032#section-5.1), public numeric parameters (p) and (L) | Independently calculated malformed-key and noncanonical-signature fixtures |

Frozen public contract SHA-256:
`9cc58be5f71e1bac32cf93a5f8d99a56edff35a719d4c13f22eaa6fdb8ab813e`.
A changed contract requires a preserved, separately versioned specification
correction before changing these inputs or expected outcomes.

## Execution requirements and observables

Test layer: deterministic primitive/contract checks (L1), including the listed
malformed-input and security boundary variants (L5).

Use the actual production signature verification path. A separate executor may
translate the fixture definitions into the harness, without replacing the
verifier, re-signing expected fixtures from application code, weakening refusal,
or changing the signing domain. The reference-fixture preparation used to
calculate the frozen signatures is not production execution.

`ACCEPT` means the declared verification outcome is successful. `REFUSE`
means explicit unsuccessful verification; a crash, missing observation, skipped
case or later successful fallback is not evidence of refusal. This specification
does not invent an API-specific exception or result type.

For **every** invocation, independently snapshot the supplied key, message and
signature before the call and compare each complete byte array after the call.
Expected mutation of each input is **zero bytes**, for both ACCEPT and REFUSE.
Construct negative mutations in fresh fixture copies before taking those
snapshots. Rejected invocations must never become a verified result through a
fallback or a previously accepted call. No installation or business mutation is
part of any action here.

| Variant | Required precondition and evidence | Initial state |
| --- | --- | --- |
| ANDROID-HOST | Invoke the real Android signature path in non-device automation, with exact input/result observation and full input-retention checks | NOT RUN |
| OFFLINE | No WAN, central service, signaling, relay or other network assistance; all fixtures are synthetic/public bytes | NOT RUN |
| NO-OS-ED25519 | An isolated execution environment actually lacks an OS-provided Ed25519 registration; apply AOSV-130 without treating a provider-enabled host as proof of absence | NOT RUN |
| INSTALLED-API24 / INSTALLED-API31+ | This same primitive corpus may be replayed on installed supported runtimes, with the actual runtime identified separately in the device campaign | NOT RUN; outside the host result |

Installed-runtime, native storage/key and complete installation acceptance remain
separate observations in the campaigns referenced by the public contract.
Missing runtime evidence is an unverified variant, never a substituted pass.
Central work remains held. There is no unresolved owner decision for the
primitive's bytes, bounds or expected accept/refuse outcomes.

## Fixture notation and independently calculated limits

`H(hex)` decodes hexadecimal pairs into bytes; presentation line breaks are
ignored. These are raw bytes, not UTF-8 encodings of the hex characters.
`||` means byte concatenation. Indices start at zero. `U32(n)` is exactly
four bytes, unsigned big-endian. `UTF8(s)` has no BOM, trailing NUL or added
whitespace. All lengths below count bytes.

| Input | Below supported boundary | Supported boundary | Above supported boundary |
| --- | --- | --- | --- |
| Public key | 31 | Exactly 32 | 33 |
| Signature | 63 | Exactly 64 | 65 |
| Message minimum | 0 | 1 | — |
| Message maximum | 65,535 | 65,536 = `2^16` = 64 × 1,024 | 65,537 |

Define `P(n)[i] = i mod 256` for `0 <= i < n`.
Thus `P(65,535)` is 255 complete 256-byte cycles followed by bytes 00–fe;
`P(65,536)` is 256 complete cycles ending ff; `P(65,537)` adds one
final 00. Each boundary signature below matches its entire specified message,
including the unsupported 65,537-byte message.

The independent fixture signing key is the **published synthetic RFC 8032
§7.1 TEST 2 key**. The public key is `F-RFC-2.publicKey`; its published
test seed is not an application credential. Generated fixtures use ordinary
Ed25519 over the specified bytes. The frozen values below are the execution
oracles.

## Published RFC 8032 fixture bytes

### F-RFC-2 — RFC 8032 §7.1 TEST 2

Message length: **1 byte**.

Public key:

```text
3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c
```

Message:

```text
72
```

Signature:

```text
92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da
085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00
```

Message SHA-256: `454349e422f05297191ead13e21d3db520e5abef52055e4964b82fb213f593a1`.

### F-RFC-3 — RFC 8032 §7.1 TEST 3

Message length: **2 bytes**. 

Public key:

```text
fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025
```

Message:

```text
af82
```

Signature:

```text
6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac
18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a
```

Message SHA-256: `0598c67e908a9766b29fe74fd2d7035524a17616ce6a5d1bf3bf9db9b3a6ace7`.

### F-RFC-1023 — RFC 8032 §7.1 TEST 1024

Message length: **1023 bytes**. The RFC label TEST 1024 contains **1,023** message bytes.

Public key:

```text
278117fc144c72340f67d0f2316e8386ceffbf2b2428c9c51fef7c597f1d426e
```

Message:

```text
08b8b2b733424243760fe426a4b54908632110a66c2f6591eabd3345e3e4eb98
fa6e264bf09efe12ee50f8f54e9f77b1e355f6c50544e23fb1433ddf73be84d8
79de7c0046dc4996d9e773f4bc9efe5738829adb26c81b37c93a1b270b20329d
658675fc6ea534e0810a4432826bf58c941efb65d57a338bbd2e26640f89ffbc
1a858efcb8550ee3a5e1998bd177e93a7363c344fe6b199ee5d02e82d522c4fe
ba15452f80288a821a579116ec6dad2b3b310da903401aa62100ab5d1a36553e
06203b33890cc9b832f79ef80560ccb9a39ce767967ed628c6ad573cb116dbef
efd75499da96bd68a8a97b928a8bbc103b6621fcde2beca1231d206be6cd9ec7
aff6f6c94fcd7204ed3455c68c83f4a41da4af2b74ef5c53f1d8ac70bdcb7ed1
85ce81bd84359d44254d95629e9855a94a7c1958d1f8ada5d0532ed8a5aa3fb2
d17ba70eb6248e594e1a2297acbbb39d502f1a8c6eb6f1ce22b3de1a1f40cc24
554119a831a9aad6079cad88425de6bde1a9187ebb6092cf67bf2b13fd65f270
88d78b7e883c8759d2c4f5c65adb7553878ad575f9fad878e80a0c9ba63bcbcc
2732e69485bbc9c90bfbd62481d9089beccf80cfe2df16a2cf65bd92dd597b07
07e0917af48bbb75fed413d238f5555a7a569d80c3414a8d0859dc65a46128ba
b27af87a71314f318c782b23ebfe808b82b0ce26401d2e22f04d83d1255dc51a
ddd3b75a2b1ae0784504df543af8969be3ea7082ff7fc9888c144da2af58429e
c96031dbcad3dad9af0dcbaaaf268cb8fcffead94f3c7ca495e056a9b47acdb7
51fb73e666c6c655ade8297297d07ad1ba5e43f1bca32301651339e22904cc8c
42f58c30c04aafdb038dda0847dd988dcda6f3bfd15c4b4c4525004aa06eeff8
ca61783aacec57fb3d1f92b0fe2fd1a85f6724517b65e614ad6808d6f6ee34df
f7310fdc82aebfd904b01e1dc54b2927094b2db68d6f903b68401adebf5a7e08
d78ff4ef5d63653a65040cf9bfd4aca7984a74d37145986780fc0b16ac451649
de6188a7dbdf191f64b5fc5e2ab47b57f7f7276cd419c17a3ca8e1b939ae49e4
88acba6b965610b5480109c8b17b80e1b7b750dfc7598d5d5011fd2dcc5600a3
2ef5b52a1ecc820e308aa342721aac0943bf6686b64b2579376504ccc493d97e
6aed3fb0f9cd71a43dd497f01f17c0e2cb3797aa2a2f256656168e6c496afc5f
b93246f6b1116398a346f1a641f3b041e989f7914f90cc2c7fff357876e506b5
0d334ba77c225bc307ba537152f3f1610e4eafe595f6d9d90d11faa933a15ef1
369546868a7f3a45a96768d40fd9d03412c091c6315cf4fde7cb68606937380d
b2eaaa707b4c4185c32eddcdd306705e4dc1ffc872eeee475a64dfac86aba41c
0618983f8741c5ef68d3a101e8a3b8cac60c905c15fc910840b94c00a0b9d0
```

Signature:

```text
0aab4c900501b3e24d7cdf4663326a3a87df5e4843b2cbdb67cbf6e460fec350
aa5371b1508f9f4528ecea23c436d94b5e8fcd4f681e30a6ac00a9704a188a03
```

Message SHA-256: `358c67baee6b3e0265787951d1840a8468b9e9044852f1c67229a892b2cc0d22`.

### F-RFC-SHA — RFC 8032 §7.1 TEST SHA(abc)

Message length: **64 bytes**. The 64 published bytes are the ordinary Ed25519 message; do not replace them with `abc` or apply another prehash.

Public key:

```text
ec172b93ad5e563bf4932c70e1245034c35467ef2efd4d64ebf819683467e2bf
```

Message:

```text
ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a
2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f
```

Signature:

```text
dc2a4459e7369633a52b1bf277839a00201009a3efbf3ecb69bea2186c26b589
09351fc9ac90b3ecfdfbc7c66431e0303dca179c138ac17ad9bef1177331a704
```

Message SHA-256: `2b8e2baefea41ddf88d7ccd66550cb9493970ea7854d2e74eb33e57cd3c73d9c`.

### F-RFC-EMPTY — RFC 8032 §7.1 TEST 1

Message length: **0 bytes**. This is cryptographically valid RFC Ed25519 input, but the installation-specific nonempty bound requires REFUSE.

Public key:

```text
d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a
```

Message:

`H("")` — empty byte array.

Signature:

```text
e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155
5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b
```

Message SHA-256: `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`.

## Signed raw message boundary fixtures

Use `F-RFC-2.publicKey` for every row. The SHA-256 values are byte-corpus
fingerprints; they are never substituted for the message passed to verification.

| Fixture | Exact message | Message SHA-256 | Frozen signature (64 bytes) |
| --- | --- | --- | --- |
| F-RAW-65535 | `P(65535)`, 65,535 bytes | `5f1bf999bcba5e05d4c34a13710d2e4bff005877874dcce49ac87af61076231e` | `589af4ac0ceaf16c00b6c57221219d1949d54061efca7bdb93f78d0543e3387e1ca5762b75134056ec531ff7311f9a9122f39e54afe381afba110220d456a80d` |
| F-RAW-65536 | `P(65536)`, 65,536 bytes | `7daca2095d0438260fa849183dfc67faa459fdf4936e1bc91eec6b281b27e4c2` | `13c24ab1b097efd18785d561d700e392619a9fd9da8c298bd7d4c943a57e170da5b489157b0d9332a87c88b010f811b7625bdf76062447b369bbc7cfe45b870b` |
| F-RAW-65537 | `P(65537)`, 65,537 bytes | `2deb0bd2129a9d3aed91e3cff58b3993752be549642890a3e853ec1065f9b617` | `b44cc3ad9a3cad1cdb4cde97ec586a52025273de6eddf0fe8696fcfb1c3fc0f2d4732cb7175e603303c0604a51c11dd7bcd10bd7d8985babedc0bd038dbba406` |

## Exact document-role fixtures

The domain is the following **49** UTF-8 bytes:

`ukkera.offline-installation/document-signature/v1`

```text
756b6b6572612e6f66666c696e652d696e7374616c6c6174696f6e2f646f6375
6d656e742d7369676e61747572652f7631
```

The canonical body `B1` is exactly **47** ASCII/UTF-8 bytes, without a
newline:

`{"fixture":"offline-signature-v1","sequence":1}`

```text
7b2266697874757265223a226f66666c696e652d7369676e61747572652d7631
222c2273657175656e6365223a317d
```

Define:

```text
F(domain, role, body) =
    U32(3)
 || U32(length(UTF8(domain))) || UTF8(domain)
 || U32(length(UTF8(role)))   || UTF8(role)
 || U32(length(body))        || body
```

The fixed framing overhead before role/body bytes is independently calculated
as `4 + 3 × 4 + 49 = 65`. Each full frame length is therefore
`65 + roleBytes + bodyBytes`. The inclusive 65,536-byte limit applies to the
**whole verification message**, including count, lengths, domain and role.

| Role | UTF-8 role bytes | Length field | Overhead including role | B1 frame bytes | Maximum body bytes |
| --- | --- | --- | --- | --- | --- |
| TRUST_STATE | 11 | `0000000b` | 76 | 123 | 65,460 |
| SOURCE | 6 | `00000006` | 71 | 118 | 65,465 |
| HUMAN_DELEGATION | 16 | `00000010` | 81 | 128 | 65,455 |
| EXACT_REQUEST_APPROVAL | 22 | `00000016` | 87 | 134 | 65,449 |
| CUSTODY_BINDING | 15 | `0000000f` | 80 | 127 | 65,456 |
| CUSTODY_LEASE | 13 | `0000000d` | 78 | 125 | 65,458 |

Every following frame uses `F-RFC-2.publicKey`, the fixed domain and `B1`.
The literal frame bytes and signatures are frozen independently of caller code.

### F-ROLE-TRUST_STATE

Frame (123 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f76310000000b545255
53545f53544154450000002f7b2266697874757265223a226f66666c696e652d
7369676e61747572652d7631222c2273657175656e6365223a317d
```

Signature:

```text
8780ed92f931d03ac81044e5350341808bf911f9e254372ce1eae7f6a4ff026e
423f83eafaca34d32493c343d2d9db6d809fa860e26e6a45b15611b90a123a0a
```

Frame SHA-256: `3f5ec9b03f43b2e1c6b68c7e979ed5b4d3fd29c6fa8045bf6e49d305aa750ade`.

### F-ROLE-SOURCE

Frame (118 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f763100000006534f55
5243450000002f7b2266697874757265223a226f66666c696e652d7369676e61
747572652d7631222c2273657175656e6365223a317d
```

Signature:

```text
02a62b46aa02b17a1290b836d2cbbbac5cb4596729c7d831be0cbc33a0131af6
865cd05ed1916e04d5de579d1ac656704d0a701e632cf00e0bc05c50e2a92b0f
```

Frame SHA-256: `e7cf08c127dae9a34e0f4a2328236bbdd802fb30811b9d7160b680fc0399dcb1`.

### F-ROLE-HUMAN_DELEGATION

Frame (128 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f76310000001048554d
414e5f44454c45474154494f4e0000002f7b2266697874757265223a226f6666
6c696e652d7369676e61747572652d7631222c2273657175656e6365223a317d
```

Signature:

```text
7f61be90a1ec8f4fa4ea4c37362dbaa4178cee79d692dca0828906c6f9da5b92
8303e7bdf782857695dafe73c95b2fd04377a47156e205ad1c089f9313693f01
```

Frame SHA-256: `6d051e17413df68052bad742a4d50f761bc5146d8300ea566334907f239bfc0f`.

### F-ROLE-EXACT_REQUEST_APPROVAL

Frame (134 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f763100000016455841
43545f524551554553545f415050524f56414c0000002f7b2266697874757265
223a226f66666c696e652d7369676e61747572652d7631222c2273657175656e
6365223a317d
```

Signature:

```text
a806b393499c24c58c5ea93f3f52e9cb73d0ed39edaeac2a94f34c6a109863c2
bb35ea98cccbb1e8a1efe0a4d717ea62d91179818d79f4a87c9dd7aa78abe50f
```

Frame SHA-256: `9b1cd44743f38888d44c4358e285f61f45d8ad2fd8af03681b8ca2585b5ae1b3`.

### F-ROLE-CUSTODY_BINDING

Frame (127 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f76310000000f435553
544f44595f42494e44494e470000002f7b2266697874757265223a226f66666c
696e652d7369676e61747572652d7631222c2273657175656e6365223a317d
```

Signature:

```text
121339638bd77da77ab49b991a932f81558f0e02fd3e4e625a6704e17c1087b5
6dd42e07dec43cad5cf35b0a84fc485dedfad5536a8d26ba6e3729d04fd8850b
```

Frame SHA-256: `8fb634d93375be65d6e9802bba941fa03a9aae3c48679768e4728c89438ea56b`.

### F-ROLE-CUSTODY_LEASE

Frame (125 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f76310000000d435553
544f44595f4c454153450000002f7b2266697874757265223a226f66666c696e
652d7369676e61747572652d7631222c2273657175656e6365223a317d
```

Signature:

```text
63ba1ff228eb6454abbd51c5a0f720117d9100bb7c3f2b8122bdec32d8a04fab
84ccc5216cd2799063b748a8f27c8a52d9a5fac375e67d0168da1adaa8dfc308
```

Frame SHA-256: `9fd45109bae90788b009f625cc19c15875588384c93ffee9d4b06bd72a850f3d`.

### F-ROLE-TRUST_STATE-B2

Changed canonical body `B2` is the same 47-byte body with sequence 2:
`{"fixture":"offline-signature-v1","sequence":2}`.
It changes exactly one body byte (31 to 32 in hexadecimal).

Changed frame (123 bytes):

```text
0000000300000031756b6b6572612e6f66666c696e652d696e7374616c6c6174
696f6e2f646f63756d656e742d7369676e61747572652f76310000000b545255
53545f53544154450000002f7b2266697874757265223a226f66666c696e652d
7369676e61747572652d7631222c2273657175656e6365223a327d
```

Independently matching signature:

```text
760ffc2417802c0f7ed8ee467a44e7da4f9368a9adb3f4d810d6e65624e24ffd
6c308062a5cc757b10691c863fe8096ee7cf2675328adcf4ed2a1bfa3722ef05
```

Frame SHA-256: `51a114aaa06c445655b48248fae779298e28c76d6809494ea27026f8074ff060`.

### F-ROLE-MAX boundary family

Use role `EXACT_REQUEST_APPROVAL` (22 bytes), whose overhead is
`65 + 22 = 87` bytes. Define the valid compact canonical JSON body:

```text
J(n) = ASCII('{"fixture":"') || ASCII('a') repeated (n - 14) times || ASCII('"}')
```

The prefix is 12 bytes and suffix 2 bytes, so `length(J(n)) = n`.
Each message is `F(fixedDomain, EXACT_REQUEST_APPROVAL, J(bodyBytes))`.
Use `F-RFC-2.publicKey` and the matching frozen signature in each row.

| Fixture | Whole frame bytes | Body bytes | Repeated a bytes | Body length field | Frame SHA-256 | Frozen signature (64 bytes) |
| --- | --- | --- | --- | --- | --- | --- |
| F-ROLE-MAX-65535 | 65,535 | 65,448 | 65,434 | `0000ffa8` | `b1f033cab874028467bef44d95102a6785bb7b7bc4936b1d9b216c14ed4ea6d5` | `573d420e7ce676513b4a6f4b07954454aabd51f32064351275b89df4b419fb5d48a1508c3eabd91c0192b9d19478ea200d54e5e1ca3e531b9c1aad2e71c79106` |
| F-ROLE-MAX-65536 | 65,536 | 65,449 | 65,435 | `0000ffa9` | `f4a9ce7fc01ac9f3b295fe1fd6818e23c03fb3327fcfd8befe3156f23f9dcd7b` | `c90d86559cebe788c62b9a8a1d7345fac2c83c178964c1323cebd14f9b9ab74083838304b27e24f2d5f0ace2ed85f33578f5e7640a83318ae8f4d9de5dff9006` |
| F-ROLE-MAX-65537 | 65,537 | 65,450 | 65,436 | `0000ffaa` | `fe703e618af1235e0dfd996c35fa13aab85ce3be2e28d88ec6a46fc3631d2f6e` | `0b2336e635831fda78b725824ac6806936cac9f83bc5fe408a04c20dc6e9a178491366d086d3333adb5e291b790fe5069e082ef943f7cc1be8c5a9a843132a0d` |

## Invalid key and noncanonical signature fixtures

The following values derive from the public RFC mathematical parameters and
explicit contract refusals, independently of any application's validation.
`p = 2^255 - 19 = 57896044618658097711785492504343953926634992332820282019728792003956564819949`.
`L = 2^252 + 27742317777372353535851937790883648493
= 7237005577332262213973186563042994240857116359379907606001950938285454250989`.

| Fixture | Exact 32-byte encoding | Required classification for this corpus |
| --- | --- | --- |
| K-IDENTITY | `0100000000000000000000000000000000000000000000000000000000000000` | Identity/low-order public key; refuse |
| K-ORDER2 | `ecffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f` | Order-two public key; refuse |
| K-ORDER4 | `0000000000000000000000000000000000000000000000000000000000000000` | Zero y encoding/low-order public key; refuse |
| K-Y-MAX | `ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f` | y = 2^255 − 1, outside canonical field range; refuse |
| K-Y-P | `edffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f` | y = p, noncanonical encoding; refuse |
| K-Y-P1 | `eeffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff7f` | y = p + 1, noncanonical encoding; refuse |
| S-L | `edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010` | Little-endian scalar L; noncanonical |
| S-L1 | `eed3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010` | Little-endian scalar L + 1; noncanonical |

The deliberately forged low-order probe `SIG-IDENTITY-ZERO` is exactly
64 bytes: identity R followed by an all-zero scalar S. It must remain refused
for every low-order or invalid public-key fixture below, even though a lax
verification rule could accept an identity-key forgery.

```text
0100000000000000000000000000000000000000000000000000000000000000
0000000000000000000000000000000000000000000000000000000000000000
```

The complete `SIG-RFC2-S-PLUS-L` fixture retains F-RFC-2's first 32 signature
bytes and adds L to its little-endian final 32 bytes. Its length remains 64;
this cannot become accepted by reducing a noncanonical input modulo L.

```text
92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da
f52db7415978abc61b2c2eb6aeebfca0387b2eaeb4302aeeb00d291612bb0c10
```

The independently signed ordinary Ed25519 `abc` companion uses
`F-RFC-SHA.publicKey`, message `616263` (3 bytes) and this signature:

```text
c9446c82f4235087613364b1e2c31aed0ae9f11a6982859914bdd8565e119d26
cd47423c26c2a49d5f60d847f75120f4bada1a01063aafef8fecb9a07e32e707
```

## Primitive verification cases

Unless replaced explicitly, the input triplet is the named fixture's public
key/message/signature. Every row requires the exact outcome and all three
input-retention assertions. All rows and subcases are **NOT RUN**.

| ID | Fixture / exact action | Expected verification | Requirement |
| --- | --- | --- | --- |
| AOSV-001 | F-RFC-2, unchanged 1-byte message | ACCEPT | C-VERIFY, RFC-ORDINARY |
| AOSV-002 | F-RFC-3, unchanged 2-byte message | ACCEPT | C-VERIFY, RFC-ORDINARY |
| AOSV-003 | F-RFC-1023, unchanged 1,023-byte message | ACCEPT | C-VERIFY, RFC-ORDINARY |
| AOSV-004 | F-RFC-SHA, unchanged 64-byte published message | ACCEPT | C-VERIFY, RFC-ORDINARY |
| AOSV-005 | F-RFC-EMPTY, including its matching published key/signature | REFUSE | C-VERIFY: message length 0 |
| AOSV-006 | F-RFC-2; replace only public key with F-RFC-3.publicKey | REFUSE | C-VERIFY, Q-SEC-01 |
| AOSV-007 | F-RFC-2; replace message 72 with 73 | REFUSE | C-VERIFY: changed message |
| AOSV-008 | F-RFC-2; replace message 72 with 7200 | REFUSE | C-VERIFY: exact bytes/length |
| AOSV-009 | F-RFC-3; replace message af82 with af | REFUSE | C-VERIFY: changed message |
| AOSV-010 | F-RFC-2; XOR bit 0 of signature byte 0 (92 becomes 93), retaining 64 bytes | REFUSE | C-VERIFY: damaged signature |
| AOSV-011 | F-RFC-2; XOR bit 0 of signature byte 32 (08 becomes 09), retaining 64 bytes | REFUSE | C-VERIFY: damaged signature |
| AOSV-012 | F-RFC-2; replace only signature with F-RFC-3.signature | REFUSE | C-VERIFY: mismatched signature |
| AOSV-013 | F-RFC-SHA; replace its 64-byte message with 616263, retaining its published ordinary Ed25519 signature | REFUSE | C-VERIFY: no digest substituted for supplied bytes |
| AOSV-014 | F-RFC-SHA.publicKey; message 616263 and the independently signed ordinary abc companion | ACCEPT | C-VERIFY: exact nonempty supplied message |
| AOSV-015 | F-RAW-65535 | ACCEPT | C-VERIFY: maximum minus one |
| AOSV-016 | F-RAW-65536 | ACCEPT | C-VERIFY: inclusive maximum |
| AOSV-017 | F-RAW-65537; key and signature genuinely match all 65,537 bytes | REFUSE | C-VERIFY: maximum plus one, Q-SEC-07 |
| AOSV-018 | F-RAW-65536; truncate only message to P(65535), retaining original 65,536-byte-message signature | REFUSE | C-VERIFY: exact byte sequence |
| AOSV-019 | F-RAW-65536; XOR bit 0 of final message byte (ff becomes fe), retaining message length and signature | REFUSE | C-VERIFY: changed message at maximum |
| AOSV-020 | F-RFC-2; remove last public-key byte to give 31 bytes | REFUSE | C-VERIFY: exact key size |
| AOSV-021 | F-RFC-2; append 00 to public key to give 33 bytes | REFUSE | C-VERIFY: exact key size |
| AOSV-022 | F-RFC-2; replace public key with empty byte array | REFUSE | C-VERIFY: exact key size |
| AOSV-023 | F-RFC-2; replace public key with one byte 00 | REFUSE | C-VERIFY: exact key size |
| AOSV-024 | F-RFC-2; remove last signature byte to give 63 bytes | REFUSE | C-VERIFY: exact signature size |
| AOSV-025 | F-RFC-2; append 00 to signature to give 65 bytes | REFUSE | C-VERIFY: exact signature size |
| AOSV-026 | F-RFC-2; replace signature with empty byte array | REFUSE | C-VERIFY: exact signature size |
| AOSV-027 | Message 72, K-IDENTITY and SIG-IDENTITY-ZERO | REFUSE | C-VERIFY: low-order key |
| AOSV-028 | Message 72, K-ORDER2 and SIG-IDENTITY-ZERO | REFUSE | C-VERIFY: low-order key |
| AOSV-029 | Message 72, K-ORDER4 and SIG-IDENTITY-ZERO | REFUSE | C-VERIFY: low-order key |
| AOSV-030 | Message 72, K-Y-MAX and SIG-IDENTITY-ZERO | REFUSE | C-VERIFY: invalid full-size key |
| AOSV-031 | Message 72, K-Y-P and SIG-IDENTITY-ZERO | REFUSE | C-VERIFY: noncanonical public key |
| AOSV-032 | Message 72, K-Y-P1 and SIG-IDENTITY-ZERO | REFUSE | C-VERIFY: noncanonical public key |
| AOSV-033 | F-RFC-2; replace signature bytes 0–31 with K-Y-MAX, retaining original bytes 32–63 | REFUSE | C-VERIFY: invalid/noncanonical signature R |
| AOSV-034 | F-RFC-2; replace signature bytes 32–63 with S-L, retaining original R | REFUSE | C-VERIFY: noncanonical signature S |
| AOSV-035 | F-RFC-2; replace signature bytes 32–63 with S-L1, retaining original R | REFUSE | C-VERIFY: noncanonical signature S |
| AOSV-036 | F-RFC-2; replace signature bytes 32–63 with 32 bytes ff, retaining original R | REFUSE | C-VERIFY: noncanonical signature S |
| AOSV-037 | F-RFC-2; replace signature with SIG-RFC2-S-PLUS-L | REFUSE | C-VERIFY: no accepting canonicalization |
| AOSV-038 | F-RFC-2; replace signature with 64 all-zero bytes, retaining the valid full-order key | REFUSE | C-VERIFY: malformed signature |
| AOSV-039 | Sequentially reuse one verifier for 001, 007, 002, 027, 017, 016, 101, 110.SOURCE.TRUST_STATE and 004; preserve per-call original array snapshots | ACCEPT, REFUSE, ACCEPT, REFUSE, REFUSE, ACCEPT, ACCEPT, REFUSE, ACCEPT | C-VERIFY: no cached success/fallback; all caller inputs unchanged |

## Document-role, domain and frame cases

All six positive rows use F-RFC-2.publicKey and their literal full frame/signature.
Every role/frame case also requires all three input-retention assertions.
All rows and enumerated variants are **NOT RUN**.

| ID | Fixture / exact action | Expected verification | Requirement |
| --- | --- | --- | --- |
| AOSV-100 | F-ROLE-TRUST_STATE | ACCEPT | C-ROLE, C-VERIFY |
| AOSV-101 | F-ROLE-SOURCE | ACCEPT | C-ROLE, C-VERIFY |
| AOSV-102 | F-ROLE-HUMAN_DELEGATION | ACCEPT | C-ROLE, C-VERIFY |
| AOSV-103 | F-ROLE-EXACT_REQUEST_APPROVAL | ACCEPT | C-ROLE, C-VERIFY |
| AOSV-104 | F-ROLE-CUSTODY_BINDING | ACCEPT | C-ROLE, C-VERIFY |
| AOSV-105 | F-ROLE-CUSTODY_LEASE | ACCEPT | C-ROLE, C-VERIFY |
| AOSV-110.signedRole.presentedRole | For every ordered pair of distinct roles, retain the signature for signedRole and present the complete frame for presentedRole with the same domain, key and B1; the six diagonal matches are 100–105 | REFUSE for all 6 × 5 = 30 substitutions | C-ROLE: role substitution, Q-SEC-09 |
| AOSV-111.role | For each of the six roles, retain its B1 signature and frame the 47-byte B2 body instead | REFUSE for all 6 variants | C-ROLE: changed canonical body |
| AOSV-112 | F-ROLE-TRUST_STATE-B2 with its independently matching signature | ACCEPT | C-ROLE: exact body binding |
| AOSV-113.role | For each of the six roles, retain the original signature/body/role but frame domain ukkera.offline-installation/document-signature/v2 (49 bytes, last domain byte 31 becomes 32) | REFUSE for all 6 variants | C-ROLE: domain substitution |
| AOSV-114.role | For each of the six roles, retain its full-frame signature but pass only B1 (47 bytes) as verification message | REFUSE for all 6 variants | C-ROLE: complete domain/role framing required |
| AOSV-115 | F-ROLE-SOURCE; replace the initial count 00000003 with 00000002, retaining all other bytes and signature | REFUSE | C-ROLE: exact count bytes |
| AOSV-116 | F-ROLE-SOURCE; reorder the first two length-prefixed fields as role, domain, body; retain count 3 and original signature | REFUSE | C-ROLE: ordered framing |
| AOSV-117 | F-ROLE-TRUST_STATE; frame role trust_state (11 UTF-8 bytes) instead of TRUST_STATE, retaining original key/body/signature | REFUSE | C-ROLE: exact role spelling |
| AOSV-120 | F-ROLE-MAX-65535 | ACCEPT | C-ROLE, C-VERIFY: total frame maximum minus one |
| AOSV-121 | F-ROLE-MAX-65536 | ACCEPT | C-ROLE, C-VERIFY: total frame inclusive maximum |
| AOSV-122 | F-ROLE-MAX-65537; its correctly signed canonical body is only 65,450 bytes, but the whole frame is 65,537 | REFUSE | C-ROLE, C-VERIFY: bound includes all framing overhead |
| AOSV-130 | Under the genuinely observed NO-OS-ED25519 precondition, run 001–004, 016 and 100–105 through the real Android path; use the same frozen bytes/signatures | ACCEPT for all 11 positive invocations; zero changed bytes in every caller input | C-VERIFY, R-ANDROID: OS Ed25519 registration is not a prerequisite |

The exact AOSV-110 substitution matrix is below. Rows select the signature's
original role; columns select the role encoded in the presented message. The
key, fixed domain and B1 remain identical across all 36 cells.

| Signature role / presented role | TRUST_STATE | SOURCE | HUMAN_DELEGATION | EXACT_REQUEST_APPROVAL | CUSTODY_BINDING | CUSTODY_LEASE |
| --- | --- | --- | --- | --- | --- | --- |
| TRUST_STATE | ACCEPT | REFUSE | REFUSE | REFUSE | REFUSE | REFUSE |
| SOURCE | REFUSE | ACCEPT | REFUSE | REFUSE | REFUSE | REFUSE |
| HUMAN_DELEGATION | REFUSE | REFUSE | ACCEPT | REFUSE | REFUSE | REFUSE |
| EXACT_REQUEST_APPROVAL | REFUSE | REFUSE | REFUSE | ACCEPT | REFUSE | REFUSE |
| CUSTODY_BINDING | REFUSE | REFUSE | REFUSE | REFUSE | ACCEPT | REFUSE |
| CUSTODY_LEASE | REFUSE | REFUSE | REFUSE | REFUSE | REFUSE | ACCEPT |

## Frozen result record requirements

Record case ID and enumerated variant, tested revision, actual production entry
point, actual environment/provider-absence and offline observations, exact
accept/refuse outcome, and the three complete before/after input comparisons.
Retain any failing input and observed outcome under its original ID. A missing
assertion, substituted verifier, unsupported absence claim or changed fixture
is a verification gap, not a passing variant.

This freeze contains no production test execution. No native-authority,
installation, business-scenario or Android runtime completion claim follows from
creating these cases or from any future host-only result.
