# V2 correction to the frozen stock-transfer cases

Version `stock-transfer-rpc-workflow-v2`; freeze state FROZEN at `2026-11-04T08:54:22Z`.
Every case and required variant remains NOT RUN.

The normative case text, source mappings, layers, network/platform variants,
inputs/actions, assertions and expected results are inherited from
[V1 cases.md](../stock-transfer-rpc-workflow/cases.md), subject only to the explicit
[reason-code fixture correction](README.md).

For every inherited use of F-ST-RPC-BASE and its original intent, the supplied
reason is exactly `rebalance-display-stock`. Review, saved original body and
recovery must preserve that exact code under the existing identity contract.
No automatic transformation of invalid prose is permitted.

The complete registry is unchanged: ST-RPC-S01–ST-RPC-S06 and
ST-RPC-P01–ST-RPC-P04, seven groups and all 67 original variant IDs. The
[fixture registry](fixtures.json) and [initial result ledger](results.json) retain
those IDs and all other expectations. This supplement creates no new reason
policy, refusal audit rule, permission, accepting default or execution evidence.

Use an independent synthetic reset for V2. A changed reason cannot be replayed
under any already retained V1 operation/body, even though the independent fixture
uses the same synthetic identifiers. All production and native requirements
remain mandatory; a corrected fixture or support pass is not their qualification.
