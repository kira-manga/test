# Original policy-activation audit comparison — 2 November 2026

Scope: [#51](https://github.com/ukkera/kmp-apps/issues/51), with security Epic
[#3](https://github.com/ukkera/kmp-apps/issues/3). This record applies to the
source/test cut committed with it, after `6442ab4`.
[Audit contract](../../contracts/LOCAL-POLICY-ACTIVATION-AUDIT.md) ·
[Unchanged frozen v2 cases](../../freezes/policy-audit-history-value-v2/cases.md) ·
[Fixed inputs](../../freezes/policy-audit-history-value-v2/fixtures.json).
The copied proposal wording is historical; v2 was frozen unchanged before wiring.

## Correction and review

`RuntimeEmployeePolicyActivationHistoryJoin` previously compared an ordinary
`LocalAuthEvent` instance with a newly constructed original by reference equality.
The targeted correction compares both the original plaintext and decoded event's
canonical encoding with the complete expected original encoding. Temporary
comparison buffers are cleared. Source/lineage, binding/digest and complete
history checks remain mandatory; the helper cannot select a native source or
provide authority. Persisted profiles and canonical formats are unchanged.

The focused source review found no blocking defect in this correction. The
separate frozen-wiring review accepted the two DATA methods without input or
assertion drift. Runtime
reproduction of the original policy-history failure is not claimed.

## Automated verification

One focused run passed **58 JVM methods**, with **zero failures, errors or
skips** according to the generated JUnit XML:

| Class | Methods | Scope |
|---|---:|---|
| `RuntimePolicyActivationAuditValueFrozenTest` | 2 | Separately restored/materialized exact audit values; all 13 field, seven literal and one non-event negative variants, with unchanged-input/readback controls. |
| `ProtectedLocalSecurityCodecTest` | 56 | Existing protected record codec/binding regressions. |

```sh
cd apps/pos
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.policyaudithistoryvaluev2.RuntimePolicyActivationAuditValueFrozenTest' \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  :core:database:compileAndroidMain --console=plain
```

JVM production/test compilation and affected Android production compilation
passed in that run. No full application build, APK assembly, emulator or device
run was performed for this correction. Native effect observations remain NOT RUN.

## Remaining scope

These cases cover audit DATA and canonical compatibility only. They do not
exercise actual approved policy truth, native history selection, protected
SQLite commit, session revocation, races or restart. Required genuine production
integration remains [#59](https://github.com/ukkera/kmp-apps/issues/59).
Deferred installed/emulator/device tests are in [#63](https://github.com/ukkera/kmp-apps/issues/63);
owner acceptance is [#61](https://github.com/ukkera/kmp-apps/issues/61).
This correction alone does not complete #51 or establish an owner-ready build.
Central implementation and verification remain held.
