# All-case production binding/gap index — NOT_RUN

Exact unchanged text/IDs/dependencies/variants are in `CASE-BINDINGS.json`; this is only an index.
API IDs refer to `API-CATALOGUE.json`. A candidate is not an implemented full-case binding; “related” is explicitly insufficient.

| Case | Frozen title | API candidate / related | Partial source slices | Frozen open dependencies |
| --- | --- | --- | --- | --- |
| BF-INS-001 | Empty installation never invents a production administrator | P01, P03, P05, P08 | BFW-EMPTY-CONSUMER | BF-A01, BF-A02, BF-A05, BF-A07 |
| BF-INS-002 | Authenticate offline package, enroll named human and device separately | P01, P02, P03, P04, P08 | BFW-FIRST-RECEIPT | BF-A01, BF-A02, BF-A07, BF-A09 |
| BF-INS-003 | Reject untrusted, damaged or wrong-scope offline install artifact | P01, P08 | BFW-REJECTED-CONTEXT | BF-A01, BF-A05, BF-A07, BF-A14 |
| BF-INS-004 | Device admission grants no employee or service financial permissions | P03, P04 | none | BF-A02, BF-A07 |
| BF-INS-005 | Enrollment retry, concurrent admission and replay preserve one authority | P01, P02, P04 | BFW-RECEIPT-LOOKUP, BFW-CONCURRENT-RECEIPTS | BF-A01, BF-A02, BF-A07 |
| BF-INS-006 | Interrupted initial install resumes or safely fails without partial authority | P01, P02, P05 | none | BF-A01, BF-A02, BF-A05, BF-A07 |
| BF-INS-007 | Delegated local enrollment remains bounded offline | P03, P04 | none | BF-A02, BF-A07 |
| BF-INS-008 | Cold LAN pairing verifies fingerprint and transport trust | P03, P05 | none | BF-A02, BF-A05, BF-A07 |
| BF-INS-009 | Missing protected key is not a new empty branch | P02, P05, P08 | none | BF-A05, BF-A09 |
| BF-WIZ-001 | Resume every durable wizard checkpoint without replay | related: P02 | none | BF-A02, BF-A03, BF-A06, BF-A07 |
| BF-WIZ-002 | Apply authorized activity-specific catalog and exact identifiers locally | related: P02 | none | BF-A01, BF-A06, BF-A07 |
| BF-WIZ-003 | Invalid import preview and activation cannot corrupt good catalog | related: P02 | none | BF-A06, BF-A07, BF-A14 |
| BF-WIZ-004 | Counted opening inventory and valuation are exact, not sales | related: P02 | none | BF-A06, BF-A07 |
| BF-WIZ-005 | Counted drawer openings preserve exclusive custody and zero revenue | related: P02 | none | BF-A07, BF-A13 |
| BF-WIZ-006 | Opening supplier obligations are explicit migration records | related: P02 | none | BF-A06, BF-A07 |
| BF-WIZ-007 | Go-live checklist distinguishes required capability from optional standby | related: P02 | none | BF-A03, BF-A04, BF-A13 |
| BF-WIZ-008 | Role-aware setup and revocation apply beyond hidden controls | related: P02 | none | BF-A02, BF-A07 |
| BF-WIZ-009 | Auditable go-live acknowledgement is one durable transition | related: P02 | none | BF-A03, BF-A06, BF-A07 |
| BF-AUTH-001 | Offline login, expiry, refresh and re-login have no cloud lease | P03, P04, P07 | none | BF-A04, BF-A07 |
| BF-AUTH-002 | Same human has independent branch accounts and device mobility | P03, P04, P07 | none | BF-A02, BF-A04, BF-A07 |
| BF-AUTH-003 | Profile-only, credential reset and disabled account are distinct | P03, P04, P07 | none | BF-A02, BF-A04, BF-A07 |
| BF-AUTH-004 | Persistent guessing throttle survives restart and time rollback | P03, P04, P07 | none | BF-A04, BF-A07 |
| BF-AUTH-005 | Refresh rotation, replay, concurrent renewal and lost reply | P03, P04, P07 | none | BF-A04, BF-A07 |
| BF-AUTH-006 | Reachable and offline logout truthfully revoke without deleting work | P03, P04, P07 | none | BF-A04, BF-A07 |
| BF-AUTH-007 | Switching users blocks old private screen, cache and late results | P03 | none | BF-A07, BF-A10 |
| BF-AUTH-008 | Explicit device move preserves one session policy and cash | P03, P04, P07 | none | BF-A04, BF-A07 |
| BF-AUTH-009 | Activated local revocation applies to all protected surfaces | P03, P04, P07 | none | BF-A01, BF-A07 |
| BF-AUTH-010 | Forged roles, supplied actor and overbroad delegation fail closed | P03, P04, P07 | none | BF-A02, BF-A04, BF-A07 |
| BF-AUTH-011 | Inline manager approval stays bounded and never changes cashier | P03, P09 | none | BF-A04, BF-A07 |
| BF-AUTH-012 | Revoked actor cannot work but original payment can be resolved narrowly | P03, P04, P07 | none | BF-A04, BF-A07, BF-A09 |
| BF-MODE-001 | TRAIN executes real durable sale, return and counted close | unbound | none | BF-A07, BF-A10 |
| BF-MODE-002 | Training/live credentials, requests and identities cannot cross | unbound | none | BF-A07, BF-A10 |
| BF-MODE-003 | Training receipts, exports, synchronization and fiscal jobs cannot appear live | unbound | none | BF-A07, BF-A10, BF-A13 |
| BF-MODE-004 | Mode switching and process recreation cannot leak or replay pending work | unbound | none | BF-A07, BF-A10 |
| BF-MODE-005 | Synthetic LIVE uses production path and remains independent of training | unbound | none | BF-A02, BF-A03, BF-A07, BF-A10 |
| BF-MODE-006 | Backup and import cannot bridge training/live namespaces | unbound | none | BF-A01, BF-A07, BF-A09, BF-A10 |
| BF-RUN-001 | Single-device offline launch performs all four complete local flows | P03, P05 | none | BF-A05, BF-A07 |
| BF-RUN-002 | Cold real LAN RPC and core flow across 25 platform pairs | P03, P05 | none | BF-A05, BF-A07, BF-A13 |
| BF-RUN-003 | Desktop cashier logout and window close do not stop master | P05 | none | BF-A05, BF-A07 |
| BF-RUN-004 | Crash after durable commit recovers same epoch and original outcome | P05 | none | BF-A07, BF-A08 |
| BF-RUN-005 | Explicit stop drains safely and survives supervisor/reopen | P05 | none | BF-A07, BF-A08 |
| BF-RUN-006 | Exclusive writer rejects duplicate launch and wrong branch database | P05 | none | BF-A05, BF-A07, BF-A08 |
| BF-RUN-007 | Partition one client preserves drafts and evidence without promotion | P05 | none | BF-A07, BF-A08 |
| BF-RUN-008 | Android master notice, foreground service and permission lifecycle | unbound | none | BF-A05, BF-A08, BF-A13 |
| BF-RUN-009 | Physical iPhone and iPad active-app hosting and reopening | unbound | none | BF-A05, BF-A08, BF-A13 |
| BF-RUN-010 | Platform storage and service permission revocation fails safe | P05, P08 | none | BF-A05, BF-A08, BF-A09 |
| BF-RUN-011 | Upgrade and interrupted migration preserve pending work | P05 | none | BF-A05, BF-A07, BF-A08, BF-A09 |
| BF-RUN-012 | Clock and Cairo business-day boundaries cannot reset authority or evidence | P03, P07 | none | BF-A04, BF-A07, BF-A12 |
| BF-REC-001 | Produce real independent coherent encrypted backup at a controlled cut | unbound | none | BF-A07, BF-A09, BF-A14 |
| BF-REC-002 | Restore complete rich state offline into non-authoritative target | unbound | none | BF-A07, BF-A09 |
| BF-REC-003 | Rejected restore never damages existing usable target | unbound | none | BF-A05, BF-A09, BF-A14 |
| BF-REC-004 | Chunked backup/restore resumes, cancels and stays bounded | unbound | none | BF-A08, BF-A09, BF-A14 |
| BF-REC-005 | Recovery requires the named current delegation, not role or file | unbound | none | BF-A02, BF-A07, BF-A09 |
| BF-REC-006 | Planned handover interruption obeys seal and one-writer boundary | unbound | none | BF-A07, BF-A08, BF-A09 |
| BF-REC-007 | Returning retired or never-notified old master remains fenced | unbound | none | BF-A08, BF-A09 |
| BF-REC-008 | Emergency recovery discloses a missing asynchronous tail | unbound | none | BF-A07, BF-A09 |
| BF-REC-009 | No independent usable copy or safe retirement means no promised takeover | unbound | none | BF-A03, BF-A09 |
| BF-REC-010 | Replacement keeps named accounts but not old bearer/private identity | P03, P06 | none | BF-A02, BF-A04, BF-A09 |
| BF-REC-011 | Post-replacement retry recovers original IDs without physical replay | unbound | none | BF-A07, BF-A09 |
| BF-REC-012 | Actual restored clients complete subsequent sale, return and closing | unbound | none | BF-A05, BF-A07, BF-A09, BF-A13 |
| BF-REC-013 | Optional local standby catches up without gating sales | unbound | none | BF-A07, BF-A09, BF-A14 |
| BF-REC-014 | Disk/IO/power failures preserve command and physical-payment truth | P05, P08 | none | BF-A05, BF-A08, BF-A09, BF-A13 |
| BF-MAN-001 | Owner hands-on setup and complete localized activity rehearsal | unbound | none | BF-A03, BF-A05, BF-A07, BF-A13 |
| BF-MAN-002 | Installed platform packages, upgrade and data-retention policy | unbound | none | BF-A05, BF-A11, BF-A13 |
| BF-MAN-003 | Witnessed independent-copy recovery and controlled old-device return | unbound | none | BF-A05, BF-A09, BF-A13 |
| BF-MAN-004 | Offline soak, bounded import/catch-up and restart measurements | unbound | none | BF-A05, BF-A08, BF-A09, BF-A14 |
| BF-MIX-001 | Local recovery/sync/print status never pretends central completion | unbound | none | BF-A07, BF-A09, BF-A13 |
| BF-MIX-002 | Malformed public input and diagnostics cannot bypass local bootstrap/auth | P01, P03, P08 | none | BF-A01, BF-A04, BF-A07, BF-A14 |

**Every case/action/assertion is NOT_RUN. No complete case executable with present inputs; no full passes.**
