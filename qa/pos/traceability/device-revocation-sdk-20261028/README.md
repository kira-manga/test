# Device-revocation history and SDK compiler/cache correction

28 October 2026, 12:40 UTC. **INCOMPLETE / NOT OWNER-READY.**

Source `391925e65d56a006297e805ca18c5edbf936b70bf976afc2bce8973e0ffdaf14` (966 inputs; base `eea74c02a7f27c0f4d48c18c777b72bbc622828c`): ten reviewed device targets, nine reviewed SDK tool/recipe targets and the lead's SDK README. [Exact files](REVIEWED-SOURCE.json); [ownership, commands and evidence](SOURCE-AND-OWNERSHIP.json).

## Integrated code

- Genuine C1 cohost's first revocation retains actual command, original operator and native-final authority. Complete account census includes every ACTIVE target-device session. The original reducer/terminal lockdown is unchanged: one admission update, each affected account once, one immutable audit (N+2). Unaffected accounts and exact prior receipts stay zero-effect.
- Distinct persisted `ukkera.runtime-original-cohost-device-revocation-evidence/v1` closes chronology/native/event/lineage/predecessor/current/count/read-close joins. Revoked-cohost startup is explicitly held. No bearer restoration, pairing, re-admission or positive multi-device restart. Schema7, native tags, old codecs and full 2 MiB capacity checks remain; worst-case 4096-account capacity is unqualified.
- SDK core explicitly enables expect/actual classes, preserving Werror/pins. Recipe 45139a7f binds 2,482 source inputs and bounded before/after private-cache observations. Cache-format MD5 is not trust. All eight actual input roots/seven provider gates remain required.

| Actual local execution | Result |
| --- | --- |
| Gateway JVM, Desktop and Android Kotlin | PASS 360.595s |
| First selected regression attempt | STOPPED 73.902s at actual 6 GiB RAM reserve; not accepted |
| Unchanged regression retry after actual headroom recovered | 526 PASS 58.955s; zero failures/errors/skips |
| Android local-testing assembly/signing | PASS 85.552s; package/signature checks passed |

All before/after source pairs match. Interrupted evidence is preserved. Security's two earlier table expectations and database's removed raw-throttle fixture callback remain unresolved, not rerun or passed here. No tests/assertions/expected results changed.

APK `apps/pos/.workspace/delivery/android-local-testing/20261028T124035.315111Z/ukkera-pos-testing.apk`; SHA256 `b752b9119ca04894555c12e218ce8760cf81a9be6598d24ee2cce0b2cdead47d`; 27,568,633 bytes. Non-debuggable `com.ukkera.pos.local.testing`, existing key reused. **Packaged only, not installed/run; no complete native setup/login/checkout, LAN or recovery acceptance.**

## Actual SDK failure retained

The reviewed fresh source copy completed, then producer 376fe855 failed at strict observer artifact access during `:p2p-core:dokkaGeneratePublicationHtml`/`appleMainCInterop`. Earlier core feature/cache failures did not recur. Pinned KGP uses a lenient view here; this does not establish an Apple-host blocker. Preserve consumed source/logs/observers; never rerun the old materializer or treat the source as fresh. A tools-only correction is isolated for separate review. No receipts, SDK dependency wiring or operational LAN/RPC.

## Remaining scope

[Full register](REQUIREMENT-STATUS.csv): 105 features,141 original scenarios,79 gates; 318 local/mixed NOT_RUN,7 central-only DEFERRED_NOT_PASS, zero complete passes.22 opening cases lack compliant native fixtures; new lifecycle/device independent design/execution remains required. Positive pairing, full local activities, native/Room/LAN/restart/backup/restore and platform checks remain incomplete. Physical checks UNVERIFIED. Central implementation **and verification HELD** pending owner local testing/approval.4 GiB free disk/6 GiB available RAM; one owned heavy operation.
