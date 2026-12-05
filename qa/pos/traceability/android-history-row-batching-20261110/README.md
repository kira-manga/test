# Android bounded native history row DATA batching — 10 November 2026

STOP/resume run `42817587411` completed no method and ended with OS signal 9
while the pre-start history scan was reading individual metadata/cell batches.
Its exact failure is retained in the [lifecycle record](../android-lifecycle-supporting-20261110/README.md).
Sampled native task custody stages took over a second each. This increment
reduces repeated proofs around finite snapshot DATA; it does not infer the exact
cause of that incomplete run or extend its budget.

The additive `readRowBatch` source operation groups at most **16 ordered row
entries, 128 chunks and 1 MiB of chunk bytes**. Metadata, row/chunk wire values,
SQLite snapshot, no-CREATE reads and traversal order are unchanged. Each native
batch is one synchronous authored task with complete original app/namespace/
journal/key/pin custody before and after. The original watchdog is checked
between rows and chunks. No caller callback or cached custody proof is added.
Only the last entry may have unread chunks; existing cell operations finish it
before another metadata operation. Older controllers return one original
metadata entry and retain their existing cell operations.

The DAO validates batch limits and independently decodes each row using all
existing column/type/size/offset/integer/terminal/row-codec/scanner checks. Surplus
chunks cannot silently become another row. Native ownership retains delivered
chunk storage until the next batch or actual close, including an abandoned
wrapper; failed native delivery/DAO validation clears the affected data. No
persisted bytes, schema, protocol identity, native-close proof, authority default
or original **shared 30,000-ms** allowance is changed.

No new test cases or expected outcomes were authored. Existing unchanged
security/database regressions and Android compilation are the first checks.
Their recorded JVM results cannot qualify the Android
native override, cancellation/abandonment behavior, complete original traversal
or whole lifecycle. Independent review and native successor execution remain
required; no platform, financial or owner acceptance is claimed.

## Final corrected-source regression

Final database regression and both Android compilation tasks passed. Database:
**96 suites, 1,068 reported methods, 1,067 passed, one skipped, zero failures or
errors**. Common/JVM security source is unchanged from its initial 423-pass /
24-skip result. [Exact final source and report hashes](final-regression-results.json)
include the earlier-row continuation refusal, cancellation clearing and sampled
native phase label. No expectations, assertions or watchdog values changed.
Native override execution and independent source review remain unverified.


## Separate publication-settlement diagnostic

Fixed phase observations now bracket completion currentness, record construction,
retention, recovery and final delivery currentness after the root endorsement
observed in incomplete cold run `42816992704`. The same operations and refusals
run in the same order. Only fixed labels and elapsed durations are logged; no
credentials, identifiers, content or key material. This adds no work allowance
or authority and establishes no successful publication result or failure cause.
Clean-source Android packaging must compile this later diagnostic separately.
One bounded changed-diagnostic successor may locate the remaining failure.


## Clean signed package and changed-input native dispatch

Clean-source packaging and fatal lint passed at `c5b080d4` (372 Gradle tasks;
61 executed). The nondebuggable APK is **34,218,670 bytes**, SHA-256
`2b8772b9260d17c3fa6edcb85711024ff26471abbeb236c2929cf16d1191cfbf`.
[Packaging metadata](package-metadata.json) identifies source and signature-report
hashes. The unchanged executor is `5c25107e`, SHA-256
`13713651f03e9058d02282f7215d07410edd46b15bcfc7f60144471391004957`.
Both signers agree with the retained testing signer. Earlier APKs remain retained.

Auxiliary snapshot `e25a97f6` contains this exact pair and source snapshot.
[STOP/resume 42824104645](https://github.com/kira-manga/test/actions/runs/42824104645)
uses API35 x86_64 without AOT. [Cold diagnostic 42824111400](https://github.com/kira-manga/test/actions/runs/42824111400)
uses the same API/ABI with AOT and the later completion-phase markers. Both
were dispatched once. Their completed outcomes are recorded below. Each retains the original
executor assertions, inputs/timeouts and shared native work budget. The public
auxiliary repository contains no private signing material or owner data.


Both security and database `compileKotlinIosSimulatorArm64` and
`compileKotlinIosArm64` tasks subsequently passed against the same shared source.
[Exact source and output-tree hashes](ios-klib-results.json). This is klib
compilation only; no new Xcode/Swift link, simulator/device execution, signing,
native custody or installed-role acceptance is established.


## Exact native outcomes

[STOP/resume result](stop-resume-native-results.json): **one started, one completed,
zero passed, one failed**, 116.509 seconds. Unauthorized RESUME returned
`ORIGINAL_UNRESOLVED/CLOSE_UNCONFIRMED`; the generic assertion message does not
establish that a writer opened. History traversal and actual read close returned.
The scanner refused at the lifecycle lineage-image intent decode. Source inspection
shows the capsule is deliberately cleared at the earlier lineage-event end, before
that decode. Existing event and image checks must remain enforced when correcting
this lifetime defect. Sampled native custody stages were about 22–23 ms in this
run; that observation does not qualify other timings.

[Cold AOT result](cold-aot-native-results.json): **one started, zero completed,
zero passed**, OS signal 9. All five completion phases returned: currentness
108 ms, record 0 ms, retention 477 ms, recovery 217 ms and delivery currentness
121 ms. No genuine SKU-publication event or financial command returned. The exact
later failure remains unresolved; the returned signing/settlement operations are
not established as its cause. No unchanged rerun or budget extension is authorized
by these records. Both retained artifact APK pairs match their exact sizes/hashes.
