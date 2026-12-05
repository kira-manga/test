# Container-deposit native history — 18 November 2026

Implementation: [`a8cbc732`](https://github.com/ukkera/kmp-apps/commit/a8cbc7320aa37ed8203e288aa6063c2a6a011f18),
`implement/ukkera-pos-local`. This completes the bounded producer task
[#217](https://github.com/ukkera/kmp-apps/issues/217).

## Behavior and source review

The genuine sale/catalog/cash control already reopened successfully. Deposit collection
and both refunds then produced the correct cash, but reopening their history returned
`UNRESOLVED`: no deposit producer was installed.

The registered producer now derives Collect/Refund outcomes from the actual native
BEFORE cut and whole earlier originals. The original signed SKU publication, original
installer, streamed sale/quote/finalize lineage, deposit/refund claims, cash and exact
result/literal effects/resources must all join. Current catalog values never replace
the sold publication. The existing catalog validator supplies an explicit historical
DATA port; no historical `CommandReadView`, `SalesCommand` or authority is reconstructed.

Shared domain arithmetic returns inert values and preserves live revision,
authorization and transition order. A distinct finite rejection selector preserves
all original configuration enum variants and matcher bodies. No command format,
schema, operation identity, permission guard or deadline changed.

## Verification

The tested candidate source hashes match the integrated source. One final run passed:

```sh
./gradlew :core:database:jvmTest :adapters:sales-store:jvmTest \
  :adapters:catalog-store:jvmTest :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --continue
```

| Scope | Passed | Skipped | Failed/errors |
|---|---:|---:|---:|
| Database | 1,222 | 15 | 0 |
| Sales store | 629 | 0 | 0 |
| Catalog store | 401 | 0 | 0 |
| Total | **2,252** | **15** | **0** |

Android LocalTesting and desktop compilation passed. The 15 existing opt-in skips
are `RoomAuthenticationTcpFrozenSlicesTest` and `Dra09TcpNamespaceSupportingTest`;
they do not establish TCP behavior. The unchanged domain source also passed all
161 sales-domain methods during focused verification.

Eight new supporting methods are included in the database total. Actual native
provisioning, head-approved signed SKU terms, a genuine normalized zero-priced sale,
protected commands and same-OS existing-only reopening verify:

- Collection/refunds: cash 1,000 → 1,200 → 1,100 → 1,000 EGP minor units; pay-ins
  and pay-outs both 200, two containers returned and exact original results/replays
  without additional rows or money effects.
- Exact stale/duplicate/excess-container refusals and their cold originals; missing
  targets are denied before recording with no result row or cash effect.
- Signed absence of deposit terms creates no liability. A later signed publication
  at 999 per container cannot replace the original sale's terms at 100.
- Four separate fixtures damage amount, returned count, claim destination or original
  publication after confirmed native close. All refuse operational admission; genuine
  native history/head/intent bytes remain unchanged. These are native integrity
  controls, not isolated business-only proof tests.

The self-authored [v1.0.0 inputs](../../../qa/pos/deposit-history-supporting-v1.json)
incorrectly expected a recorded refusal for missing targets without an amount. The
diagnostic preserved that failure and identified `AUTHORIZATION_DENIED`: existing
`CASH_MOVE`/`REFUND_RECORD` authorization requires an amount before evaluation.
[v1.0.1](../../../qa/pos/deposit-history-supporting-v1.0.1.json) was frozen before
correcting this adapter expectation to denial/no result/no effects. Successful,
signed-absence, original-term, money and cold-result assertions are retained.
Production authorization was preserved; no-amount capture candidates are rejected.

## Limits

All new cases are **Self-authored, NOT independent**, with Linux SOFTWARE training
custody. Zero-priced goods supply a genuine finalized sale, not physical-payment
qualification. Reopening uses the same OS/key owner; retained files alone do not
preserve the fixture's in-memory keys for a new process. Additional-device, genuine
TCP, installed OS-key/device and owner acceptance remain unqualified here. Exchange
#216 and combined cold-original campaign #218 remain separately tracked. Previously
delivered installers retain their exact earlier source revisions.
