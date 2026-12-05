# Device admission and withdrawal cold replay — 19 November 2026

The shared native/process qualification in [#278](https://github.com/ukkera/kmp-apps/issues/278)
passes on production source **`13103918bb4ea62d76137c762e289c7ff9879cfc`**, using official
P2pKit `0.8.0-rc13`. This increment adds only an opt-in test actor, its portable
launcher, frozen supporting mappings and documentation. Production code, original
identities, formats, deadlines and the existing financial oracle are unchanged.

## Observed results

All stages reopen the **same original** completed RUI supplier-payment/readmission
fixture. The original fixture and software keys were preserved before opening.
Each network actor runs in a separate fresh JVM and one-interface network namespace.

| Case | Actual observation |
|---|---|
| RHC01: readmitted cold start | Full existing-only native Master and physical catalogue open OPERATIONAL; exact current native trust is A revision 2/B revision 0. Fresh SDK/common-UI connections and employee sessions become Current on both Clients. A recovers the exact paid resolution-application operation, with its original ID. An actual authorized A withdrawal to revision 3 replays with the same event ID; all A sessions are revoked, while the same B session stays Current. All three processes confirm native close. |
| RHC02: withdrawn cold start | Another three fresh JVMs reopen existing data. Trust and associations contain only B. B connects and signs in; A's old SDK, certificate and credentials cannot publish an authenticated Client. All three processes confirm native close. |
| RHC03: wrong SDK store | The original Master refuses the actual different Client SDK identity before serving. Its owned SDK role and native service close. All original SDK-store bytes and complete contents of all 30 database tables remain unchanged. |
| RHC04: missing original SDK | A separate empty real SDK store cannot supply or replace the original Master identity. Acquisition is refused before serving; its SDK role and native service close. Separate negative SDK material is retained. Original SDK stores and all 30 database tables remain unchanged. |

The unchanged final read-only native ledger verifier passes after **every** stage:
cash **77,200 minor units**, exactly **one payout of 22,800**, and the exact original
operation results, journals, audits and outbox entries without duplicate effects.
Wrong AppId and mixed peer-ID/fingerprint association selectors are refused; DATA
selection never grants employee or physical-session authority.

## Reproduction

Use the completed original RUI fixture from `LanGenuineProcessExecutor`, with
[`lan-device-readmission-supporting-v1.json`](../../../qa/pos/lan-device-readmission-supporting-v1.json).
Preserve that root **and its software keys** first. These supporting stages are
stateful: run `readmitted` once on A revision 2/B revision 0; it performs the real
synthetic withdrawal. Then run `withdrawn`, `wrong-sdk` and `missing-sdk` on the same
root. Never reset the original history or rerun the revision-2 stage on a withdrawn
root. Supply a new evidence directory for each invocation.

From `apps/pos`, with the normal JDK/SDK setup and Linux network-namespace tools:

```sh
./gradlew :core:database:deviceTrustColdSupporting \
  -PposDeviceTrustColdStage=readmitted \
  -PposDeviceTrustColdRoot="$RUI_ROOT" \
  -PposDeviceTrustColdEvidence="$NEW_EVIDENCE_DIRECTORY"
```

Select the subsequent stage with the same property. The task depends on JVM test
classes and runs the tracked Python launcher; it is never part of normal tests or
application builds. Actual actor logs, exit statuses and confirmed-close markers
are retained outside the source tree.

Inputs: [`device-trust-cold-supporting-v1.0.1.json`](../../../qa/pos/device-trust-cold-supporting-v1.0.1.json).
Actor: `LanDeviceTrustColdSupporting`; launcher:
[`run_device_trust_cold_supporting.py`](../../../scripts/pos/run_device_trust_cold_supporting.py).
Primary source review checked existing-only acquisition, exact native membership,
unchanged financial-result verification, refusal selection and cleanup. The earlier
production checkpoint passed 2,126 methods with zero failures/errors and 39 classified
skips, plus Android/desktop compilation; this test-only increment does not represent
a new execution of that broad suite.

## Preserved failures and limits

The original v1.0.0 supporting mapping remains unchanged. Its same-IP fixture failed
before employee authentication: the official SDK correctly refused a self/hairpin
LAN path. Version 1.0.1 was frozen before correcting actor topology; amounts,
identities, admission revisions, assertions and production deadlines stayed the same.
An earlier network-tool setup failure and a new Gradle launcher import failure also
remain recorded; neither reached a passing application run.

These are **Self-authored, NOT independent** supporting cases using actual native
storage, Room, official SDK/TCP and common UI on Linux SOFTWARE key/OS stand-ins.
They close the named shared mixed-ledger cold qualification, not the whole frozen
admission campaigns, Mac/Windows hardware-key qualification, installed nine-pair UI
campaign or owner acceptance. Those retain [#63](https://github.com/ukkera/kmp-apps/issues/63)
and [#61](https://github.com/ukkera/kmp-apps/issues/61). Approvals and growth remain
[#279](https://github.com/ukkera/kmp-apps/issues/279) and
[#280](https://github.com/ukkera/kmp-apps/issues/280).
The historical intermittent post-partition `NotConnected` cause remains unproven;
the new fixture's explicit self/hairpin refusal does not explain it. Previously
delivered installers predate this source and remain unchanged.
