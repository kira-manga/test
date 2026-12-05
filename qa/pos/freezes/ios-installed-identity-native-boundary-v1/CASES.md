# Frozen cases — iOS installed identity native boundary v1

- Freeze version: `v1`
- Frozen at: 2026-11-09
- Status: FROZEN before source/test/review inspection
- Executor: independent test sub-agent (controlled common/JVM); root for actual Apple runner
- Normative vocabulary: `ET` = expected target `(teamId, bundleId)`; `NO` = native observation
  `(teamId, bundleId, context, currentness, origin)`.
- Refusal is semantic: no accepted binding/preparation artifact, no approved/current policy
  state, and no side effects. A public refusal result or typed refusal exception both satisfy
  the semantic unless a case states otherwise.
- All controlled observations are synthetic. A controlled PASS is policy evidence only, never
  native code-signing proof.

## Fixture values

| Name | Value |
| --- | --- |
| `ET-A` | `teamId=TEAM123456`, `bundleId=com.ukkera.pos` |
| `ET-B` | `teamId=TEAM999999`, `bundleId=com.ukkera.pos` |
| `ET-C` | `teamId=TEAM123456`, `bundleId=com.ukkera.pos.other` |
| `ET-D` | `teamId=TEAM123456`, `bundleId=com.ukkera.pos.widget` |
| `NO-A` | `TEAM123456`, `com.ukkera.pos`, `FULL_APP`, `CURRENT_ACTIVE`, `NATIVE_BRIDGE` |
| `NO-TEAM-MISMATCH` | `TEAM999999`, `com.ukkera.pos`, `FULL_APP`, `CURRENT_ACTIVE`, `NATIVE_BRIDGE` |
| `NO-BUNDLE-MISMATCH` | `TEAM123456`, `com.ukkera.pos.other`, `FULL_APP`, `CURRENT_ACTIVE`, `NATIVE_BRIDGE` |
| `NO-STALE` | `TEAM123456`, `com.ukkera.pos`, `FULL_APP`, `RETAINED_STALE`, `NATIVE_BRIDGE` |
| `NO-SIMULATOR` | `TEAM123456`, `com.ukkera.pos`, `SIMULATOR`, `CURRENT_ACTIVE`, `NATIVE_BRIDGE` |
| `NO-EXTENSION` | `TEAM123456`, `com.ukkera.pos`, `APP_EXTENSION`, `CURRENT_ACTIVE`, `NATIVE_BRIDGE` |
| `NO-UNKNOWN` | `TEAM123456`, `com.ukkera.pos`, `UNKNOWN`, `CURRENT_ACTIVE`, `NATIVE_BRIDGE` |

---

## IOSID-01 — Binding accepted with exact target and current active full-app observation

- References: owner directive; behavior contract 1; architecture 81/148/156; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: no accepted binding for `ET-A`.
- Inputs: expected target `ET-A`; `NO-A`; serialized binding data prepared from those values.
- Action: invoke the public binding-acceptance operation.
- Expected: **ACCEPTED**. An accepted binding exists and its readback target is exactly
  `TEAM123456` + `com.ukkera.pos`. The acceptance uses `NO-A` (`FULL_APP`,
  `CURRENT_ACTIVE`). No simulator/extension/unknown or serialized-only fallback is used.
- Side effects: one accepted binding/preparation artifact; no custody or security change.

## IOSID-02 — Preparation accepted only with exact target and current active full-app observation

- References: owner directive; behavior contract 1; architecture 560.
- Layer: controlled common/JVM.
- Preconditions: no prepared artifact for `ET-A`.
- Inputs: expected target `ET-A`; `NO-A`; serialized preparation data.
- Action: invoke the public preparation acceptance operation.
- Expected: **ACCEPTED as preparation**. The prepared artifact identifies `ET-A` and the
  current `FULL_APP` observation. It is not more permissive than the preparation contract and
  must not be reported as completed owner/device acceptance.
- Side effects: preparation artifact only; no custody or security change.

## IOSID-03 — Same-team/same-bundle update or replacement accepted only with current native observation

- References: owner directive; behavior contract 1; REL-08; Q-RES-13.
- Layer: controlled common/JVM.
- Preconditions: `IOSID-01` accepted for `ET-A`; installed identity is version A.
- Inputs: candidate update/replacement version B with the same `ET-A`; `NO-A` re-observed
  current on the native bridge.
- Action: invoke update/replacement acceptance.
- Expected: **ACCEPTED**. The target remains exactly `ET-A`; the new current
  `FULL_APP` observation is recorded; pending business/custody data is preserved; existing
  custody/security checks still run and are not reset or bypassed.
- Side effects: identity version/observation updated; no unrelated custody/security change.

## IOSID-04 — Different Apple Team ID refused

- References: owner directive; behavior contract 1; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: no accepted binding for `ET-A`.
- Inputs: expected target `ET-A`; `NO-TEAM-MISMATCH`.
- Action: invoke binding acceptance.
- Expected: **REFUSED**. No accepted binding/preparation artifact is created and no approved
  state is set. A matching bundle ID does not compensate for the team mismatch.
- Side effects: none.

## IOSID-05 — Different Bundle ID refused

- References: owner directive; behavior contract 1; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: no accepted binding for `ET-A`.
- Inputs: expected target `ET-A`; `NO-BUNDLE-MISMATCH`.
- Action: invoke binding acceptance.
- Expected: **REFUSED**. No accepted binding/preparation artifact and no approved state. A
  matching team ID does not compensate for the bundle mismatch.
- Side effects: none.

## IOSID-06 — Missing expected target refused even with a matching observation

- References: behavior contract 1 and 2; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: serialized data that self-declares `TEAM123456` + `com.ukkera.pos` and an accepted
  status; no expected target supplied; `NO-A` supplied as observation.
- Action: invoke binding/preparation acceptance with no expected target.
- Expected: **REFUSED**. A self-declared target or matching observation alone is insufficient;
  acceptance requires an independently supplied exact expected target. No accepted artifact.
- Side effects: none.

## IOSID-07 — Missing native observation refused

- References: behavior contract 1 and 2; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: expected target `ET-A`; serialized data that self-declares `accepted` with matching
  values; no native observation (`ABSENT`).
- Action: invoke binding/preparation acceptance.
- Expected: **REFUSED**. Serialized bytes alone cannot create an accepted/approved binding.
- Side effects: none.

## IOSID-08 — Retained but non-current observation refused

- References: behavior contract 1 and 3; Q-RES-10.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: expected target `ET-A`; `NO-STALE` (previously retained, not currently active).
- Action: invoke binding/preparation acceptance.
- Expected: **REFUSED**. A previously valid observation is not current evidence and cannot
  create acceptance.
- Side effects: none.

## IOSID-09 — Arbitrary serialized approval bytes refused

- References: behavior contract 2; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: a self-consistent serialized payload declaring an approved/accepted binding for
  `ET-A`, including serialized observation fields or an observation reference, with origin
  `SERIALIZED_BYTES` and no native-bridge observation.
- Action: decode and submit for acceptance.
- Expected: **REFUSED**. The payload must not be promoted to an accepted/approved binding.
  If decoding rejects the payload, the same semantic refusal applies and no artifact remains.
- Side effects: none.

## IOSID-10 — Retained acceptance cannot survive lost native currentness

- References: behavior contract 3; owner directive "native code-signature verification";
  Q-RES-13.
- Layer: controlled common/JVM.
- Preconditions: `IOSID-01` accepted for `ET-A` with `NO-A`.
- Inputs/action: native currentness is then lost (`NO` becomes `RETAINED_STALE` or `ABSENT`);
  request policy acceptance using the retained accepted binding/evidence without a new
  current observation.
- Expected: **REFUSED** for the current policy acceptance. The previously accepted binding
  may remain as historical/audit evidence, but it must not be reported as currently accepted
  or re-approved. Previously committed business and custody results remain preserved and are
  not deleted or rewritten.
- Side effects: no new approval event; no current-acceptance flip; history retained.

## IOSID-11 — Public callback claim does not replace native re-observation

- References: behavior contract 3 and 6; Q-SEC-01.
- Layer: controlled common/JVM.
- Preconditions: `IOSID-01` accepted for `ET-A`.
- Inputs/action: a public callback/notification acknowledgement claims the identity is
  current/refreshed; the native observation provider reports `NO-STALE` or `ABSENT`; request
  policy acceptance.
- Expected: **REFUSED**. Policy acceptance re-observes the native marker and does not treat
  the callback acknowledgement as currentness or authority.
- Side effects: no current acceptance; no approval event; existing history preserved.

## IOSID-12 — Historical P1-pending API remains refused

- References: behavior contract 5; original pre-P1 pending behavior boundary.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: expected target `ET-A`; `NO-A`; invoke the historical pre-P1 pending iOS identity
  acceptance/preparation entry point(s).
- Action: call the historical pending API(s) that the approved P1 path replaced.
- Expected: **REFUSED/unsupported**. No accepted binding, no approved state, and no promotion
  from pending to accepted. The historical API does not act as a compatibility fallback.
- Side effects: none.

## IOSID-13 — Simulator context refused

- References: behavior contract 4; platform test plan 302/315.
- Layer: controlled common/JVM; optional iOS simulator native negative.
- Preconditions: none.
- Inputs: expected target `ET-A`; `NO-SIMULATOR`.
- Action: invoke binding/preparation acceptance.
- Expected: **REFUSED**. A simulator observation is never accepted even with an exact target
  and `CURRENT_ACTIVE` state.
- Side effects: none.

## IOSID-14 — App-extension context refused

- References: behavior contract 4.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: expected target `ET-A`; `NO-EXTENSION`.
- Action: invoke binding/preparation acceptance.
- Expected: **REFUSED**. An app-extension observation is never accepted, even with an exact
  target and current state.
- Side effects: none.

## IOSID-15 — Unknown context refused

- References: behavior contract 4.
- Layer: controlled common/JVM.
- Preconditions: none.
- Inputs: expected target `ET-A`; `NO-UNKNOWN`.
- Action: invoke binding/preparation acceptance.
- Expected: **REFUSED**. Unknown or unclassified contexts are never accepted.
- Side effects: none.

## IOSID-16 — Valid identity does not bypass existing custody/security refusal

- References: owner directive "all existing custody/security enforced"; Q-SEC-01;
  branch/session/authority separation.
- Layer: controlled common/JVM.
- Preconditions: one existing custody/security precondition is unsatisfied in a supported
  public fixture (selected during wiring from existing custody/security state).
- Inputs: expected target `ET-A`; `NO-A`.
- Action: invoke binding/preparation acceptance and policy acceptance.
- Expected: **REFUSED** because the existing custody/security condition remains unsatisfied.
  A valid full-app native observation is necessary but not sufficient. No accepted/approved
  current state and no custody mutation.
- Side effects: none.

## IOSID-17 — Rejected attempts preserve prior accepted binding and committed results

- References: behavior contract 2 and 3; REL-08; owner directive.
- Layer: controlled common/JVM.
- Preconditions: `IOSID-01` accepted; a documented custody/security readback and committed
  result baseline exist.
- Inputs/action: attempt `IOSID-04`, `IOSID-05`, `IOSID-08`, `IOSID-09`, `IOSID-13`,
  `IOSID-14` and `IOSID-15` in sequence against the existing binding.
- Expected: every attempt **REFUSED**; after all attempts the accepted binding target,
  custody/security readback and committed-result readback are unchanged; no approval event or
  partial write is created.
- Side effects: none.

---

## Traceability summary

| Case | Contract clause | Requirement anchor |
| --- | --- | --- |
| IOSID-01 | 1 | owner directive; architecture 81/148/156; Q-SEC-01 |
| IOSID-02 | 1 | owner directive; architecture 560 |
| IOSID-03 | 1 | owner directive; REL-08; Q-RES-13 |
| IOSID-04 | 1 | owner directive; Q-SEC-01 |
| IOSID-05 | 1 | owner directive; Q-SEC-01 |
| IOSID-06 | 1, 2 | Q-SEC-01 |
| IOSID-07 | 1, 2 | Q-SEC-01 |
| IOSID-08 | 1, 3 | Q-RES-10 |
| IOSID-09 | 2 | Q-SEC-01 |
| IOSID-10 | 3 | owner directive; Q-RES-13 |
| IOSID-11 | 3, 6 | Q-SEC-01 |
| IOSID-12 | 5 | historical P1-pending boundary |
| IOSID-13 | 4 | Q-PLATFORM 302/315 |
| IOSID-14 | 4 | contract only |
| IOSID-15 | 4 | contract only |
| IOSID-16 | owner custody clause | owner directive; Q-SEC-01 |
| IOSID-17 | 2, 3 | REL-08; owner directive |
