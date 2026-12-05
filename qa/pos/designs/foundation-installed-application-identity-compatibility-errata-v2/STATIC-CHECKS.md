# Compatibility erratum v2 — static checks

All runtime, native, trust, Keychain, signature, device, emulator/simulator and
owner-acceptance results are **NOT RUN**. This file records only L0 static DATA
reconstruction and validation.

## Command

From this directory, in Python 3.10 or newer:

```text
python3 validate.py --negative-controls --parent-erratum-dir <preserved-compatibility-v1>
```

The optional predecessor check is:

```text
python3 validate.py --predecessor-root <directory-containing-the-preserved-v3-proposal> --parent-erratum-dir <preserved-compatibility-v1>
```

## Actual result

```text
PASS: E3-008 compatibility erratum static validation
  unicode database: 15.0.0
  canonical42: 42
  legacy label vectors: 76
  V2 branch vectors: 16
  macOS signing vectors: 19
  UTF-8 vectors: 24
  role-tag vectors: 8
  legacy cap vectors: 2
  factory cells: 36 (+ special/unsupported)
  cross-version oracles: 12
  iOS oracles: 15
  native observation bindings: 5 (all NOT_RUN)
  cases: 14 (all NOT_RUN)
  signature/native/trust verification: NOT RUN
NEGATIVE_CONTROLS: 12/12 rejected
```

The `unicode database` line records the Python `unicodedata` version used for
the `Cc`/`Cf` test categories. The trim set itself is frozen as twenty-eight
literal code points in `validate.py` and `vectors.json`; it is not derived from
that database.

## Predecessor pin check

With the preserved v3 proposal available, the optional check was run as:

```text
python3 validate.py --predecessor-root <directory-containing-the-preserved-v3-proposal> --parent-erratum-dir <preserved-compatibility-v1>
```

Result: all twelve v3 file lengths and SHA-256 values matched; the v3
`manifest.json` hash matched
`d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`, and the
v1/v2 manifest hashes matched. The twelve v3 files were not modified.

## What the check reconstructs

- The five legacy canonical vectors (target 168, body 1,043, framed record
  1,116, signing message 1,190, envelope 1,262 bytes) from the public
  declaration.
- All nineteen V2 target vectors, six V2 preparations and six signed-body/six
  signed-envelope vectors from the stated target grammar and the preserved
  canonical hashes (42 total).
- Seventy-six legacy label vectors, including the full twenty-eight-code-point
  trim probe, C1/`Cf` positives, 160/161 UTF-16 unit caps, 640/641-byte caps,
  213-unit/639-byte counterexample, blank/trim and control refusals.
- Sixteen V2 label vectors, nineteen macOS signing-identifier vectors,
  twenty-four UTF-8 vectors, eight role-tag vectors and two legacy preparation
  cap controls.
- The complete six-kind × six-factory matrix plus special and unsupported cells.
- The twelve layer-exact cross-version outcomes.
- Fifteen iOS decision oracles (all pending/refusal; no positive acceptance).
- The manifest content hashes, the manifest hash record and all predecessor
  pins present in `manifest.json`.

## Negative controls

The validator is intentionally sensitive to the frozen data. `--negative-controls`
mutates an in-memory copy and requires rejection of:

1. a changed canonical SHA-256;
2. a changed legacy expected code;
3. a changed V2 branch expected code;
4. a changed macOS signing expected code;
5. a changed role-tag expected code;
6. a changed legacy cap expected code;
7. a changed factory cell;
8. a changed cross-version cell;
9. a changed P1 status;
10. a changed runtime status;
11. a changed trim set;
12. an added no-authority grant.

All twelve controls were rejected. This is a sensitivity check, not an
independent oracle.

## Explicit limits

The validator does **not**:

- execute or validate case prose semantics, native observations, Keychain
  behaviour, `SecCode` trust, Windows token/SID contents, installed packaging,
  Secure Enclave custody, signatures, devices or owner acceptance;
- verify a signature, signer trust, Apple anchor, Team ID, designated
  requirement, AppContainer, service token or installed package;
- prove that a native factory exists or that any platform implements the
  profile;
- prove that an omitted-group Keychain read behaves as documented on a device;
- decide P1 or claim any iOS positive acceptance;
- replace fresh independent contract review.

The factory matrix is a static expectation map. It checks discrimination
(platform/role/kind/policy gate), not byte-level native factory code. The
macOS/iOS/Windows observation bindings in `vectors.json` are `NOT_RUN`.

## Preservation

The twelve accepted v3 files are pinned by byte length and SHA-256 in
`manifest.json`; the v3 manifest hash is
`d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`.
The v1/v2 predecessor manifest hashes are also pinned. The canonical forty-two
vectors, corrected legacy signed framing, V2 full-framed signing boundary, P1
and native profiles are unchanged.


## V2 final correction verification

Command: `python3 validate.py --negative-controls --predecessor-root <preserved-v3>
--parent-erratum-dir <preserved-compatibility-v1>`

```text
PASS: E3-008 compatibility erratum static validation
  unicode database: 15.0.0
  canonical42: 42
  legacy label vectors: 76
  V2 branch vectors: 16
  macOS signing vectors: 19
  UTF-8 vectors: 24
  role-tag vectors: 8
  legacy cap vectors: 2
  factory cells: 36 (+ special/unsupported)
  cross-version oracles: 12
  iOS oracles: 15
  native observation bindings: 5 (all NOT_RUN)
  cases: 14 (all NOT_RUN)
  signature/native/trust verification: NOT RUN
NEGATIVE_CONTROLS: 12/12 rejected
```

The complete eight-file v1 packet and all vector content are pinned unchanged.
Metadata byte/unit checks are now enforced. Counts are unchanged. The v3 context
conflict adjudication is explicit in ERRATUM §8, CE-011 and README.
All runtime/native/signature/trust/owner layers NOT_RUN; P1 pending.
