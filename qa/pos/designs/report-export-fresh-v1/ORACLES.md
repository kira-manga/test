# Independent expected-result rules

Authority: original requirements at the permitted mirror, owner directive, and
the explicitly assigned behavior-only public page/export contracts, including the
versioned v1.1 historical-recovery clarification. Exact source hashes
are in `SOURCE-READS.json`; individual case citations point to original scenario
IDs/sections/gates. No production calculation, codec output or implementer example
was used to create expected money or state results.

## Permission and identity

| Current branch grants | VIEW data | EXPORT data | NEW Begin / NEW same-owner Finish / dedicated export-ID READ |
|---|---|---|---|
| PERFORM + EXPORT | allowed | allowed | allowed, metadata only |
| PERFORM only | allowed | denied | denied |
| EXPORT only | denied | denied | allowed, metadata only |
| neither | denied | denied | denied |

Explicit deny wins. Device admission is not human authentication. Central company
administration is not a branch cashier session. Actors/tenants come from the
actual authenticated boundary, not body fields, manager approval or guessed IDs.
NEW Finish/dedicated export-ID READ have no delegated cross-actor approval route.
Current action grants are checked again; Begin is never authorization to read or
publish report rows. The historical operation-result route below is separate.

The original operation/actor/semantic body survives cancellation, lost response,
new transport request IDs, reauthentication and qualified authority replacement.
Exact retries return the **original stored result**, not a freshly computed latest
view. Same ID/different semantic body conflicts. No automatic failure recovery may
allocate a new export/receipt/operation. A new export requires a new explicit user
action. Public invocation/error and recovery-audit evidence mappings remain
dependencies; missing access never deletes or retags protected evidence.

**Versioned v1.1 distinction (original BLUEPRINT §5.2–5.3):** a CURRENT enabled
original actor without explicit recovery denial can obtain an already-recorded
immutable operation metadata acknowledgement after ordinary action grants change.
A different current actor requires explicit `OPERATION_RESULT_RECOVERY`, valid
scope and a durable recovery audit. Original attribution never changes. Disabled,
revoked/stale sessions, explicit recovery denial and invalid admission/scope still
fail closed. A generic manager or ordinary EXPORT grant does not imply recovery.

The exception applies to an exact recorded operation replay/operation-identity
lookup, **not** a NEW Begin/Finish, dedicated export-ID READ, fresh report rows or
native publication/republishing. No paths/URIs/prices/costs/credentials/usable native
capability in the recovered acknowledgement. If the original operation is
conclusively unrecorded, resubmitting its ID is NEW work requiring current ordinary
grants; it is not a manufactured historical result. Old draft interpretation is
retained in `versions/pre-public-v1.1/`; amendment rationale is explicit.

## Bounded audit transitions

| Before | Valid new operation | After |
|---|---|---|
| no export | Begin with current EXPORT | REQUESTED / revision0 |
| REQUESTED / 0 | Finish PUBLISHED with file | CLIENT_ATTESTED_PUBLISHED / 1 |
| REQUESTED / 0 | Finish genuine cancellation | CANCELLED_BEFORE_PUBLICATION / 1 |
| REQUESTED / 0 | Finish UNKNOWN, optional file | PUBLICATION_OUTCOME_UNKNOWN / 1 |
| UNKNOWN / 1 | independently recovered exact completed file; Finish PUBLISHED | CLIENT_ATTESTED_PUBLISHED / 2 |

PUBLISHED and CANCELLED are terminal. UNKNOWN cannot become cancellation merely
because the destination is absent. Repeat UNKNOWN/no-op/stale revision does not
rewrite or expand accepted history. If UNKNOWN named file metadata, every file
field is immutable on recovery. Maximum accepted source identities per aggregate:
Begin, initial Finish, one UNKNOWN-to-PUBLISHED continuation = **three**.
Exact retry is not a new transition. Redacted rejection/security records are not
additional accepted export history or business effects.

REQUESTED means **publication not reported**, not proof of no file. A PUBLISHED
audit is explicitly a **client attestation**, not master-certified source generation,
filesystem completion/destination, permission lease or proof that bytes were not
later copied. An audit-only attestation test cannot qualify native delivery.

## Source cut and native publication

Required actual order:

1. User explicitly selects a supported LOCAL native destination.
2. Original export/receipt/operation identities are durably staged before dispatch.
3. Begin commits durably; resolve its original outcome if response uncertain.
4. Fresh EXPORT read uses the current actor/session/master/connection, checking
   PERFORM+EXPORT together in the actual read transaction.
5. Validate exact selected query; encode the returned page with its **outer**
   `branchRevision` and `observedAt`, not displayed-page or audit coordinates.
6. Real protected native spool/receipt and same-instance current-original-owner
   check immediately before disclosure; no overwrite, automatic open/send/upload.
7. Finish reports genuine native observation with original identity. Already saved
   but unacknowledged is **saved locally; audit acknowledgement pending**.

Capture global cuts R0 before Begin, R_BEGIN after Begin, R_SOURCE at the fresh
read after the scheduled source finalization, and R_FINISH after Finish. Their
ordered advancement and exact binding to R_SOURCE/T2 are the relational oracle:
`R0 < R_BEGIN < R_SOURCE < R_FINISH`. File metadata never changes to R_FINISH.
Audit revisions0/1 and authority epoch/journal sequence are different coordinates.
The public contract says global revision advances but does not select its numeric
step; no +1 rule is inferred from a different coordinate. The worked 1000/1001/
1002/1003 example is illustrative only, not mandatory raw-DB seeding or a
production-derived financial oracle.

Remote permission change and client file IO are not atomically fenced by this
audit protocol. Test exact activation/observation/disclosure schedules and current
interactive boundary; do not invent a transferable long-lived permit. Once bytes
are delivered, role revocation cannot recall them.

Recovery requires original protected native receipt binding export/receipt/original
commands/actor/branch/source cut/time/exact SHA-256+byte count AND independently
established completion of the actual original selected destination. Equal private
spool bytes, arbitrary same-content file, missing path or audit metadata alone are
insufficient. No regenerated page or automatic republishing on restart/reconnect.

## Independent arithmetic (EGP minor units)

Each fixture resets independently. Do **not** sum unrelated fixture worlds.

- Cash: `100000 + 500000 - 40000 - 20000 + 10000 - 15000 - 300000 = 235000`.
  Count236000 gives variance1000. Retained50000 gives actual safe delivery186000.
  External400000 does not enter drawer cash. Opening/safe custody is not revenue.
- Paid mixed-tax example: inclusive11400 has net10000/tax1400; exclusive10000 at
  illustrative14% adds1400. Combined net20000/tax2800/payable22800, not24200.
- Discount/charges: before14820, advertised reduction1140, posted13680. Components
  ITEM_NET9000 + ITEM_TAX1260 + CHARGE_NET3000 + CHARGE_TAX420 =13680. Do not
  subtract explanatory discount again to12540. Fixed synthetic charges are explicit.
- Collection: locked30000, actual10000, remaining20000; unknown attempt20000 is not
  another collection. Later actual20000 gives COVERED30000 but no paid document
  until actual explicit finalization, and no second sale/stock issue.
- Return: accepted11400, cash refund2000 + external3000 = applied5000; remaining6400.
  Before refunds, liability11400 and actual refund0. Original net10000/tax1400,
  not today's price15000. Quarantine does not restore sellable availability.
- Safe transfer300000: pending acknowledgement1 then0; amount unchanged, no second
  cash departure or new sale/operating expense on acknowledgement.
- Supplier: `100000 - 20000 - 50000 = 30000`; credit10000 leaves20000 due. Today's
  cash pay-out50000 only. Freight3000 allocates1500 to each of two equal goods,
  none to unrelated service; not another payable.
- Valuation:10@2000 +10@3000 =20/value50000/average2500. Sell10 leaves10/value25000;
  return those10 removes carrying25000 while separate supplier claim30000 has
  explicit5000 variance. Never negative inventory value or rewritten prior sale cost.
- Exchange10000→13000: offset10000, actual collection3000. Exchange10000→8000:
  offset8000, actual refund2000. Neither creates customer/store balance.

Rates/category policies here are synthetic arithmetic fixtures, **not** legal tax,
statutory account mapping, refund-rights or launch-company classification decisions.
Those missing facts remain explicit dependencies.

## Page, bytes and absence of side effects

Ascending durable UUID keyset pagination uses limit1..5, exact selected section
and cursor. Seven fixture IDs created in shuffled order must return sorted pages
`[1,2]`, `[3,4]`, `[5,6]`, `[7]`, then `[]` with specified next cursors. Changed
branch revision during pagination requires explicit restart, not accumulated totals.
An empty page retains source/cursor metadata; it is not a zero-valued fake document.

Rows use the closed allowed projection, never names/private reasons/payer reference/
contact/cost/margin/raw sources/credentials. Inspect serialized allowlists as well
as forbidden synthetic sentinels. A high-granted actor does not expand this bounded
profile's fields. Quantity permission never grants costs or export implicitly.

Command max4096 bytes; metadata read max1024; audit/read/result max16384; actual CSV
file1..65536 bytes. Exact canonical reachable wire-boundary shapes need public
encoding clarification; do not manufacture a schema-invalid positive maximum.
UTF-8 **byte count**, not character count, and independently computed exact SHA-256
bind receipts. `F-NATIVE-BYTES` contains exact native-adapter inputs, not invented
golden production-encoder output. Production CSV dialect remains D-CSV.

Every audit/query/export has zero attributable stock, value, sales, collection,
cash, refund, entitlement, pricing or permission mutation. Posted source records
are not rewritten. Rejections produce no delivered file/business effect; permitted
redacted security rejection evidence is not prohibited. No central/bank/provider
call, hidden overwrite, auto-open, automatic send/upload or regenerated recovery.

## Evidence and wider scope

Assertions require actual production persistence/transport/native paths and fresh
independent observations, not only return values/mocked calls. Freeze IDs and
expected values before execution; record actual revision/environment/device/driver,
fault order, results and evidence afterward. All are currently NOT_RUN.

Original141 linkage retains every full local obligation and applicable engineering
gate, even where this bounded suite only observes its report or does not cover its
upstream command. Wider required source profiles, all five platform roles/native
workflows, owner hands-on acceptance and held central/provider work are not passes
or scope waivers. No complete-readiness claim is possible from this design alone.
