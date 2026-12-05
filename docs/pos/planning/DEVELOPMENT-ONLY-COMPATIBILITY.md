# Development-only baseline and compatibility scope — 18 November 2026

The owner confirmed that this POS has **never been deployed to production**.
There are no real users, live payment transactions or important historical
production payment records to migrate or recover. Do not search for deployments,
old production builds or customer datasets that never existed.

This is a scope/fact decision, not a new runtime test result or permission to
discard preserved development work.

## What remains required

| Area | Disposition |
|---|---|
| Recovery/import of nonexistent old production payment data | **Not applicable.** It is not a launch or installer blocker. |
| Retired positive V1/V2 physical payment reservations | Not part of current fresh payment creation or a required production migration. No positive native compatibility claim is made without genuine original evidence. Unsupported histories continue to be refused. |
| Existing V1/V2 wire/storage codecs and authentic development fixtures | Preserve their formats, original identities, existing checks and evidence. Development-only status does not authorize rewriting bytes or treating a newer certificate as an older one. |
| Supported older business writers used by current transactions | Their whole source/history joins remain required. The implemented order, collection Begin/Finalize, receipt/rights, return/intake/CASE and exchange programs are retained. |
| Current native V3 payments and unresolved operations | Recovery across interruption, retries and restart remains mandatory. Preserve exact original results, actors, stock/cash effects and native evidence; never create a replacement payment to recover an uncertain reply. |
| Software upgrades and schema migration | Original **REL-08** and supported schema/identity/migration contracts remain required. This decision does not mark any unexecuted upgrade case as passing or exempt Room/identity V1/V2 compatibility. |
| Current supported flow fails its source/history proof | A real implementation defect; it must not be classified as nonexistent production-data recovery. Track and fix it in its owning task. |
| Existing source, synthetic fixtures, native keys, logs and failures | Preserve them. This clarification does not authorize resets, cleanup or deletion. |

## Technical audit and #107 disposition

The original acceptance scenarios require compatible upgrades with pending work
([REL-08](../original-handoff/POS_ACCEPTANCE_SCENARIOS.md)); they do not identify a
deployed V1/V2 payment dataset or mandate importing every retired prototype format.
The [format contract](DECISIONS.md#4-frozen-contracts-and-compatibility) still applies.

Current source explicitly retires fresh legacy payment creation:

- [LocalCollectionHandler](../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalCollectionHandler.kt):
  V1/V2 Start/Reserve takes the existing journal-required refusal path. Original
  operation/body identity is retained; no new old-style allocation is issued.
- [LocalReturnHandler](../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalReturnHandler.kt):
  fresh V1/V2 refund Start/Reserve is similarly refused; an old UNKNOWN is not
  given a replacement allocation.
- [LocalBranchCommerceRegistry](../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalBranchCommerceRegistry.kt):
  current physical retail collection/refund uses the separately installed V3
  journal handlers with actual native participants.

The required supported cash/work ancestor implementation in
[#107](https://github.com/ukkera/kmp-apps/issues/107) was already integrated and
verified in the [legacy-history checkpoint](../checkpoints/2026-11-17-legacy-original-ancestors.md).
The final [combined checks](../checkpoints/2026-11-17-combined-runtime-verification.md)
also pass on the reviewed production implementation. This includes actual supported
synthetic history; none of that work or its negative controls is removed.

The remaining search for authentic *production* originals behind retired positive
V1/V2 reservations is now **not applicable**, rather than a failed or passing
migration test. #107 can close for its completed, supported implementation scope.
No adapter, fake backing, accepting history default or V3-to-V1/V2 conversion is
introduced to manufacture compatibility. Historical failed runs and source limits
remain preserved as historical evidence.

## Continuing verification

No application code, schema, frozen expectation, signer or package byte changes
for this decision. The delivered packages still contain reviewed `46b89828`, with
production code unchanged since `70c87400`; no rebuild is needed for a factual
documentation update. The [installation guide](../INSTALL-AND-TEST.md) identifies
those exact files.

Current recovery, permissions, duplicate prevention and supported-format checks
retain their existing results and requirements. Installed-platform, peripheral,
iOS and owner campaigns remain separate tasks. The historical intermittent
post-partition `NotConnected` cause is still unproven; current reconnect success
does not establish its cause. Removing the nonexistent-data blocker does not
declare whole POS Development Complete or Owner Acceptance Complete.
