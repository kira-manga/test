# Independent amendment 1 — public operation-recovery clarification

**NOT_RUN; HOLD for lead freeze.** Designer `/root/qa_export_fresh`; component
implementer `NOT_EXPOSED`; executor `UNASSIGNED`.

Active version: `report-export-fresh-v1.1-amendment-1`.

## Preserved input, before reading the clarification

The exact preceding requirements-only draft is retained unchanged at
`versions/pre-public-v1.1/`. It was copied before reading the newly assigned public
contract; no old expected result or history was deleted.

| Old artifact | SHA-256 |
|---|---|
| Snapshot `manifest.json` | `7bbd25d5532c6ff104af1868ebb0674acc4b564d6b4c85e16cbd1ac45955547a` |
| `cases.json` | `dd7189d22c2612c22e292f2db29c0b26325239dc47c7f1fbe68e7540adac05a3` |
| `fixtures.json` | `9944a4aa213e306e40e65127c351b77dfe39fb393582e78cc9569fc045e1a8c1` |
| `bindings.json` | `b354f90fb50c629aef74147531cc718d502007c8719eea1f27bcafdacb3792a3` |

New assigned source:
`contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.1.md`, SHA-256
`c6de620917cc5b509a8996286d550faaf3381e0fc2d510f4874defb0b07c6dee`.
Original v1 and all original-authority requirements remain preserved/read-only.

## Independent authority interpretation

Original BLUEPRINT §5.2(2) returns stored matching operation results without repeated
effects; §5.3 explicitly provides caller-authorized result projection and separately
permissioned, audited supervisor recovery without actor/custody changes. Policy §2
still requires current grants for generating/opening/exporting protected reports.

The v1 phrase “Finish/lookup” was insufficiently route-specific. v1.1 explicitly
distinguishes **NEW mutation/dedicated export-ID READ** from **historical immutable
operation-identity recovery**. This is consistent with the original recovery
requirement only because the recovered result excludes report rows, prices/costs,
paths, credentials and usable native capabilities, and cannot authorize fresh data
or publication. The designer has not observed implementation behavior and did not
choose an outcome to fit code.

## Explicit changes, not silent weakening

| Stable ID / artifact | Amendment and rationale |
|---|---|
| `RXF-006.E02`, case title | Dedicated export-ID READ/NEW Finish remain denied after EXPORT removal. The already-recorded exact Finish replay now explicitly returns its original CANCELLED/revision1 metadata to the current enabled original actor without recovery denial. Previously this was an OPEN recovery interpretation. No fresh permission or native exception added. |
| `RXF-019.E02` | Mutating actor/body adoption still denied/conflicted; clarify this does not forbid separate explicitly permissioned/audited historical result lookup. Original actors never change. |
| `RXF-091` | New exact already-recorded original-actor replay/lookup after ordinary grant removal, contrasted against separately denied NEW actions, dedicated READ and fresh rows. |
| `RXF-092` | New explicit scoped supervisor recovery permission plus mandatory durable recovery audit; no fresh cross-actor audit/data/native privilege. |
| `RXF-093` | New denial matrix: disabled/stale/revoked session, explicit recovery deny, ungranted ordinary manager, wrong branch/company/org or admission. |
| `RXF-094` | New recovered-acknowledgement-as-publication-lease attack: fresh data/NEW Finish/private-spool publication remain denied. |
| `RXF-095` | New conclusively unrecorded Begin/Finish cannot use recovery exception to execute NEW work under revoked grants; saved file/audit-pending truth retained. |
| `F-IDENT` | Adds deterministic supervisor identity/session and explicit REC-SELF/REC-SUPERVISOR/REC-DENY states. Other actor roles explicitly lack recovery permission unless selected. Original monetary/native-byte expected values unchanged. |
| `D-RECOVERY-AUTH`, bindings, oracles | Route-specific access semantics resolved by public v1.1; exact public invocation/error/audit evidence map remains unresolved, not implementation-derived. Existing action/substep IDs retained; boundary attempt targets made explicit. |

Two additional **designer-owned precision corrections** were identified before this
amendment and included transparently in the same new version:

- `RXF-023.E01`: “committed Begin result” explicitly means a **successful COMMITTED**
  result; allowed redacted rejection/security evidence is not incorrectly banned.
  Partial accepted export/result/outbox effects still forbidden.
- `RXF-027.E01`: with only a native-uncertainty fault and healthy authorized master,
  UNKNOWN Finish **must commit**. REQUESTED/pending is permitted only under an
  explicitly additional Finish fault. This strengthens, rather than relaxes, the
  expected actual sequence.

The missing `NATIVE_RECOVERY_VARIANT` binding classification was also made explicit;
its original native recovery safety expectations are unchanged.

All original 90 case IDs remain; five new cases extend the design to95. New public
source citations, active version metadata, original141/gate links and artifact
hashes are regenerated. The old snapshot is immutable. No existing or new case
has run; no result is migrated or promoted to PASS.

## Still unresolved / unchanged

Exact CSV byte profile, native receipt public shape/capability/OS durability,
canonical wire/typed errors, executable production bindings, full wider report
profiles, required physical platform evidence, legal/accounting facts and owner
hands-on approval remain dependencies. All money/source-cut/current-fresh-access/
no-overwrite/no-auto-publish/original-actor safeguards remain unchanged.

Both central implementation and verification stay HELD. No source, app tests,
builds, central services, Git, network, other designs or implementation findings
were inspected or executed during this amendment.
